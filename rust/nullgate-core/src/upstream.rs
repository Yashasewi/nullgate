//! Upstream DNS transports (Plain UDP rotating socket pool, TCP/53 fallback,
//! DoT RFC 7858 over `rustls` + `ring`, DoH RFC 8484 over HTTP/1.1 keep-alive + `rustls` + `ring`).
//!
//! Every outbound socket calls `SocketProtector::protect_fd(fd)` strictly BEFORE `connect()`
//! so Android `VpnService` never routes upstream DNS packets back into the TUN interface.

use rustls::pki_types::ServerName;
use rustls::{ClientConfig, ClientConnection, RootCertStore, StreamOwned};
use serde::{Deserialize, Serialize};
use std::io::{self, Read, Write};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, TcpStream, UdpSocket};
use std::os::fd::{AsRawFd, FromRawFd, RawFd};
use std::sync::{Arc, OnceLock};
use std::time::Duration;

pub const DEFAULT_UDP_POOL_SIZE: usize = 8;
pub const DEFAULT_SOCKET_ROTATE_QUERIES: u64 = 4096;
pub const DEFAULT_SOCKET_ROTATE_NS: u64 = 60_000_000_000; // 60s

/// Android `VpnService.protect(fd)` callback abstraction.
pub trait SocketProtector: Send + Sync {
    fn protect_fd(&self, fd: i32) -> bool;
}

/// No-op socket protector for desktop benchmarks and unit tests.
pub struct NoopProtector;

impl SocketProtector for NoopProtector {
    #[inline]
    fn protect_fd(&self, _fd: i32) -> bool {
        true
    }
}

/// Upstream DNS transport protocol.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum UpstreamProtocol {
    Udp,
    Dot,
    Doh,
}

impl Default for UpstreamProtocol {
    fn default() -> Self {
        Self::Doh
    }
}

/// Upstream transport configuration.
#[derive(Debug, Clone)]
pub struct UpstreamConfig {
    pub protocol: UpstreamProtocol,
    pub address: String,
    pub sni: String,
    pub doh_url: String,
    pub bootstrap_ips: Vec<String>,
    pub timeout_ms: u64,
}

impl Default for UpstreamConfig {
    fn default() -> Self {
        Self {
            protocol: UpstreamProtocol::Doh,
            address: "1.1.1.1:443".to_string(),
            sni: "cloudflare-dns.com".to_string(),
            doh_url: "https://cloudflare-dns.com/dns-query".to_string(),
            bootstrap_ips: vec!["1.1.1.1".to_string(), "1.0.0.1".to_string()],
            timeout_ms: 3000,
        }
    }
}

impl UpstreamConfig {
    /// Resolve ordered candidate upstream `SocketAddr`s without issuing recursive DNS lookups.
    pub fn resolve_targets(&self) -> Vec<SocketAddr> {
        let default_port = match self.protocol {
            UpstreamProtocol::Udp => 53,
            UpstreamProtocol::Dot => 853,
            UpstreamProtocol::Doh => 443,
        };
        let mut out = Vec::new();
        if let Ok(sa) = self.address.parse::<SocketAddr>() {
            out.push(sa);
        } else if let Ok(ip) = self.address.parse::<IpAddr>() {
            out.push(SocketAddr::new(ip, default_port));
        }

        let port = out.first().map(|s| s.port()).unwrap_or(default_port);
        for b in &self.bootstrap_ips {
            if let Ok(sa) = b.parse::<SocketAddr>() {
                if !out.contains(&sa) {
                    out.push(sa);
                }
            } else if let Ok(ip) = b.parse::<IpAddr>() {
                let sa = SocketAddr::new(ip, port);
                if !out.contains(&sa) {
                    out.push(sa);
                }
            }
        }
        if out.is_empty() {
            out.push(SocketAddr::new(
                IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1)),
                default_port,
            ));
        }
        out
    }
}

/// Build a raw `sockaddr_storage` + `socklen_t` from `SocketAddr`.
fn socket_addr_to_raw(addr: SocketAddr) -> (libc::sockaddr_storage, libc::socklen_t) {
    let mut storage: libc::sockaddr_storage = unsafe { std::mem::zeroed() };
    match addr {
        SocketAddr::V4(v4) => {
            let sin = libc::sockaddr_in {
                sin_family: libc::AF_INET as libc::sa_family_t,
                sin_port: v4.port().to_be(),
                sin_addr: libc::in_addr {
                    s_addr: u32::from_ne_bytes(v4.ip().octets()),
                },
                sin_zero: [0; 8],
            };
            unsafe {
                std::ptr::write(&mut storage as *mut _ as *mut libc::sockaddr_in, sin);
            }
            (storage, std::mem::size_of::<libc::sockaddr_in>() as libc::socklen_t)
        }
        SocketAddr::V6(v6) => {
            let sin6 = libc::sockaddr_in6 {
                sin6_family: libc::AF_INET6 as libc::sa_family_t,
                sin6_port: v6.port().to_be(),
                sin6_flowinfo: v6.flowinfo(),
                sin6_addr: libc::in6_addr {
                    s6_addr: v6.ip().octets(),
                },
                sin6_scope_id: v6.scope_id(),
            };
            unsafe {
                std::ptr::write(&mut storage as *mut _ as *mut libc::sockaddr_in6, sin6);
            }
            (storage, std::mem::size_of::<libc::sockaddr_in6>() as libc::socklen_t)
        }
    }
}

/// Open a connected non-blocking UDP socket, calling `protector.protect_fd(fd)` strictly
/// BEFORE `connect()`.
pub fn open_protected_udp_socket(
    peer: SocketAddr,
    protector: &dyn SocketProtector,
) -> io::Result<UdpSocket> {
    let domain = match peer {
        SocketAddr::V4(_) => libc::AF_INET,
        SocketAddr::V6(_) => libc::AF_INET6,
    };
    let fd = unsafe {
        libc::socket(
            domain,
            libc::SOCK_DGRAM | libc::SOCK_NONBLOCK | libc::SOCK_CLOEXEC,
            0,
        )
    };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }

    if !protector.protect_fd(fd) {
        unsafe { libc::close(fd) };
        return Err(io::Error::new(
            io::ErrorKind::PermissionDenied,
            "protect_fd failed for UDP socket",
        ));
    }

    let bind_addr = match peer {
        SocketAddr::V4(_) => SocketAddr::new(IpAddr::V4(Ipv4Addr::UNSPECIFIED), 0),
        SocketAddr::V6(_) => SocketAddr::new(IpAddr::V6(Ipv6Addr::UNSPECIFIED), 0),
    };
    let (bind_raw, bind_len) = socket_addr_to_raw(bind_addr);
    let brc = unsafe { libc::bind(fd, &bind_raw as *const _ as *const libc::sockaddr, bind_len) };
    if brc < 0 {
        let err = io::Error::last_os_error();
        unsafe { libc::close(fd) };
        return Err(err);
    }

    let (peer_raw, peer_len) = socket_addr_to_raw(peer);
    let crc = unsafe { libc::connect(fd, &peer_raw as *const _ as *const libc::sockaddr, peer_len) };
    if crc < 0 {
        let err = io::Error::last_os_error();
        unsafe { libc::close(fd) };
        return Err(err);
    }

    // SAFETY: `fd` is a valid, exclusively owned UDP socket descriptor.
    Ok(unsafe { UdpSocket::from_raw_fd(fd) })
}

/// Open a connected TCP stream with bounded connect/read/write timeout, calling
/// `protector.protect_fd(fd)` strictly BEFORE `connect()`.
pub fn connect_protected_tcp(
    peer: SocketAddr,
    timeout: Duration,
    protector: &dyn SocketProtector,
) -> io::Result<TcpStream> {
    let domain = match peer {
        SocketAddr::V4(_) => libc::AF_INET,
        SocketAddr::V6(_) => libc::AF_INET6,
    };
    let fd = unsafe {
        libc::socket(
            domain,
            libc::SOCK_STREAM | libc::SOCK_NONBLOCK | libc::SOCK_CLOEXEC,
            0,
        )
    };
    if fd < 0 {
        return Err(io::Error::last_os_error());
    }

    if !protector.protect_fd(fd) {
        unsafe { libc::close(fd) };
        return Err(io::Error::new(
            io::ErrorKind::PermissionDenied,
            "protect_fd failed for TCP socket",
        ));
    }

    let one: libc::c_int = 1;
    unsafe {
        libc::setsockopt(
            fd,
            libc::IPPROTO_TCP,
            libc::TCP_NODELAY,
            &one as *const _ as *const libc::c_void,
            std::mem::size_of::<libc::c_int>() as libc::socklen_t,
        );
    }

    let (peer_raw, peer_len) = socket_addr_to_raw(peer);
    let rc = unsafe { libc::connect(fd, &peer_raw as *const _ as *const libc::sockaddr, peer_len) };
    if rc < 0 {
        let err = io::Error::last_os_error();
        if err.raw_os_error() != Some(libc::EINPROGRESS) {
            unsafe { libc::close(fd) };
            return Err(err);
        }
        let mut pfd = libc::pollfd {
            fd,
            events: libc::POLLOUT,
            revents: 0,
        };
        let timeout_ms = timeout.as_millis().min(i32::MAX as u128) as libc::c_int;
        let prc = unsafe { libc::poll(&mut pfd, 1, timeout_ms) };
        if prc <= 0 {
            let e = if prc == 0 {
                io::Error::new(io::ErrorKind::TimedOut, "TCP connect timed out")
            } else {
                io::Error::last_os_error()
            };
            unsafe { libc::close(fd) };
            return Err(e);
        }
        let mut so_err: libc::c_int = 0;
        let mut slen = std::mem::size_of::<libc::c_int>() as libc::socklen_t;
        let grc = unsafe {
            libc::getsockopt(
                fd,
                libc::SOL_SOCKET,
                libc::SO_ERROR,
                &mut so_err as *mut _ as *mut libc::c_void,
                &mut slen,
            )
        };
        if grc < 0 || so_err != 0 {
            unsafe { libc::close(fd) };
            return Err(if so_err != 0 {
                io::Error::from_raw_os_error(so_err)
            } else {
                io::Error::last_os_error()
            });
        }
    }

    // Switch back to blocking mode with explicit read/write timeouts for TLS/HTTP I/O.
    let flags = unsafe { libc::fcntl(fd, libc::F_GETFL) };
    if flags >= 0 {
        unsafe { libc::fcntl(fd, libc::F_SETFL, flags & !libc::O_NONBLOCK) };
    }

    // SAFETY: `fd` is a valid, exclusively owned connected TCP socket descriptor.
    let stream = unsafe { TcpStream::from_raw_fd(fd) };
    let _ = stream.set_read_timeout(Some(timeout));
    let _ = stream.set_write_timeout(Some(timeout));
    Ok(stream)
}

/// One pooled connected UDP socket slot.
pub struct PooledUdpSocket {
    pub socket: UdpSocket,
    pub peer: SocketAddr,
    pub gen: u64,
    pub created_ns: u64,
    pub queries_sent: u64,
}

impl PooledUdpSocket {
    #[inline]
    pub fn raw_fd(&self) -> RawFd {
        self.socket.as_raw_fd()
    }
}

/// Anti-spoofing rotating connected UDP socket pool.
pub struct UdpUpstreamPool {
    sockets: Vec<PooledUdpSocket>,
    peer: SocketAddr,
    next_idx: usize,
    next_gen: u64,
    rotate_queries: u64,
    rotate_ns: u64,
}

impl UdpUpstreamPool {
    pub fn new(
        peer: SocketAddr,
        pool_size: usize,
        now_ns: u64,
        protector: &dyn SocketProtector,
    ) -> io::Result<Self> {
        let count = pool_size.max(1);
        let mut sockets = Vec::with_capacity(count);
        let mut gen = 1u64;
        for _ in 0..count {
            let sock = open_protected_udp_socket(peer, protector)?;
            sockets.push(PooledUdpSocket {
                socket: sock,
                peer,
                gen,
                created_ns: now_ns,
                queries_sent: 0,
            });
            gen += 1;
        }
        Ok(Self {
            sockets,
            peer,
            next_idx: 0,
            next_gen: gen,
            rotate_queries: DEFAULT_SOCKET_ROTATE_QUERIES,
            rotate_ns: DEFAULT_SOCKET_ROTATE_NS,
        })
    }

    #[inline]
    pub fn peer(&self) -> SocketAddr {
        self.peer
    }

    #[inline]
    pub fn sockets(&self) -> &[PooledUdpSocket] {
        &self.sockets
    }

    #[inline]
    pub fn get(&self, idx: usize) -> Option<&PooledUdpSocket> {
        self.sockets.get(idx)
    }

    /// Pick the next socket in round-robin order and send `wire_query`.
    /// Returns `(socket_idx, socket_gen, peer)`.
    pub fn send_query(&mut self, wire_query: &[u8]) -> io::Result<(usize, u64, SocketAddr)> {
        let idx = self.next_idx % self.sockets.len();
        self.next_idx = (idx + 1) % self.sockets.len();
        let slot = &mut self.sockets[idx];
        slot.socket.send(wire_query)?;
        slot.queries_sent += 1;
        Ok((idx, slot.gen, slot.peer))
    }

    /// Rotate one socket if it exceeded its age or query budget AND has no active in-flight queries.
    /// Returns `Some((old_fd, new_fd, idx))` if rotated so caller can update `epoll`.
    pub fn maybe_rotate<F>(
        &mut self,
        now_ns: u64,
        protector: &dyn SocketProtector,
        has_in_flight: F,
    ) -> Option<(RawFd, RawFd, usize)>
    where
        F: Fn(usize, u64) -> bool,
    {
        for idx in 0..self.sockets.len() {
            let s = &self.sockets[idx];
            let expired = s.queries_sent >= self.rotate_queries
                || now_ns.saturating_sub(s.created_ns) >= self.rotate_ns;
            if !expired || has_in_flight(idx, s.gen) {
                continue;
            }
            if let Ok(new_sock) = open_protected_udp_socket(self.peer, protector) {
                let old_fd = self.sockets[idx].raw_fd();
                let new_fd = new_sock.as_raw_fd();
                let gen = self.next_gen;
                self.next_gen += 1;
                self.sockets[idx] = PooledUdpSocket {
                    socket: new_sock,
                    peer: self.peer,
                    gen,
                    created_ns: now_ns,
                    queries_sent: 0,
                };
                return Some((old_fd, new_fd, idx));
            }
        }
        None
    }

    /// Rebuild all sockets (e.g. on Wi-Fi <-> cellular handoff or upstream change).
    pub fn rebuild(
        &mut self,
        new_peer: SocketAddr,
        now_ns: u64,
        protector: &dyn SocketProtector,
    ) -> io::Result<()> {
        let count = self.sockets.len().max(1);
        let mut fresh = Vec::with_capacity(count);
        for _ in 0..count {
            let sock = open_protected_udp_socket(new_peer, protector)?;
            let gen = self.next_gen;
            self.next_gen += 1;
            fresh.push(PooledUdpSocket {
                socket: sock,
                peer: new_peer,
                gen,
                created_ns: now_ns,
                queries_sent: 0,
            });
        }
        self.peer = new_peer;
        self.sockets = fresh;
        self.next_idx = 0;
        Ok(())
    }
}

/// TCP/53 DNS exchange (RFC 1035 §4.2.2) used for TC=1 truncated UDP response fallback.
pub fn exchange_tcp_dns(
    peer: SocketAddr,
    wire_query: &[u8],
    timeout: Duration,
    protector: &dyn SocketProtector,
) -> io::Result<Vec<u8>> {
    if wire_query.len() > u16::MAX as usize {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "DNS query exceeds 65535 bytes",
        ));
    }
    let mut stream = connect_protected_tcp(peer, timeout, protector)?;
    write_dns_tcp_frame(&mut stream, wire_query)?;
    read_dns_tcp_frame(&mut stream)
}

fn write_dns_tcp_frame<W: Write>(w: &mut W, msg: &[u8]) -> io::Result<()> {
    let len_be = (msg.len() as u16).to_be_bytes();
    w.write_all(&len_be)?;
    w.write_all(msg)?;
    w.flush()
}

fn read_dns_tcp_frame<R: Read>(r: &mut R) -> io::Result<Vec<u8>> {
    let mut len_buf = [0u8; 2];
    r.read_exact(&mut len_buf)?;
    let len = u16::from_be_bytes(len_buf) as usize;
    if len < 12 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "DNS TCP frame smaller than 12 bytes",
        ));
    }
    let mut resp = vec![0u8; len];
    r.read_exact(&mut resp)?;
    Ok(resp)
}

/// Shared `rustls` client configurations using `ring` + `webpki-roots` (pure Rust + ring,
/// clean Android NDK cross-compile with zero CMake/BoringSSL dependencies).
#[allow(deprecated)]
fn tls_config_dot() -> Arc<ClientConfig> {
    static CFG: OnceLock<Arc<ClientConfig>> = OnceLock::new();
    CFG.get_or_init(|| {
        let provider = Arc::new(rustls::crypto::ring::default_provider());
        let mut roots = RootCertStore::empty();
        roots.extend(webpki_roots::TLS_SERVER_ROOTS.iter().cloned());
        let cfg = ClientConfig::builder_with_provider(provider)
            .with_safe_default_protocol_versions()
            .expect("valid TLS protocol versions")
            .with_root_certificates(roots)
            .with_no_client_auth();
        Arc::new(cfg)
    })
    .clone()
}

#[allow(deprecated)]
fn tls_config_doh() -> Arc<ClientConfig> {
    static CFG: OnceLock<Arc<ClientConfig>> = OnceLock::new();
    CFG.get_or_init(|| {
        let provider = Arc::new(rustls::crypto::ring::default_provider());
        let mut roots = RootCertStore::empty();
        roots.extend(webpki_roots::TLS_SERVER_ROOTS.iter().cloned());
        let mut cfg = ClientConfig::builder_with_provider(provider)
            .with_safe_default_protocol_versions()
            .expect("valid TLS protocol versions")
            .with_root_certificates(roots)
            .with_no_client_auth();
        cfg.alpn_protocols = vec![b"http/1.1".to_vec()];
        Arc::new(cfg)
    })
    .clone()
}

/// Persistent DNS-over-TLS (RFC 7858) client with automatic connection reuse & reconnect.
pub struct DotClient {
    targets: Vec<SocketAddr>,
    sni: String,
    timeout: Duration,
    tls_cfg: Arc<ClientConfig>,
    conn: Option<StreamOwned<ClientConnection, TcpStream>>,
    target_idx: usize,
}

impl DotClient {
    pub fn new(targets: Vec<SocketAddr>, sni: String, timeout: Duration) -> Self {
        Self {
            targets,
            sni,
            timeout,
            tls_cfg: tls_config_dot(),
            conn: None,
            target_idx: 0,
        }
    }

    pub fn reset(&mut self) {
        self.conn = None;
    }

    fn ensure_connected(&mut self, protector: &dyn SocketProtector) -> io::Result<()> {
        if self.conn.is_some() {
            return Ok(());
        }
        let server_name = ServerName::try_from(self.sni.clone())
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "invalid DoT SNI"))?;

        let mut last_err = io::Error::new(io::ErrorKind::NotConnected, "no DoT targets");
        for attempt in 0..self.targets.len() {
            let idx = (self.target_idx + attempt) % self.targets.len();
            let target = self.targets[idx];
            match connect_protected_tcp(target, self.timeout, protector) {
                Ok(tcp) => {
                    let client = ClientConnection::new(self.tls_cfg.clone(), server_name.clone())
                        .map_err(|e| io::Error::other(format!("rustls init failed: {e}")))?;
                    let mut stream = StreamOwned::new(client, tcp);
                    // Complete handshake eagerly so connection errors surface cleanly.
                    while stream.conn.is_handshaking() {
                        stream.conn.complete_io(&mut stream.sock)?;
                    }
                    self.target_idx = idx;
                    self.conn = Some(stream);
                    return Ok(());
                }
                Err(e) => last_err = e,
            }
        }
        Err(last_err)
    }

    /// Send a DNS wire query over persistent TLS, automatically reconnecting once on stale socket.
    pub fn exchange(
        &mut self,
        wire_query: &[u8],
        protector: &dyn SocketProtector,
    ) -> io::Result<Vec<u8>> {
        for attempt in 0..2 {
            self.ensure_connected(protector)?;
            let stream = self.conn.as_mut().unwrap();
            match write_dns_tcp_frame(stream, wire_query).and_then(|_| read_dns_tcp_frame(stream)) {
                Ok(resp) => return Ok(resp),
                Err(e) => {
                    self.conn = None;
                    if attempt == 1 {
                        return Err(e);
                    }
                }
            }
        }
        Err(io::Error::other("DoT exchange failed"))
    }
}

/// Parsed components of a DoH HTTPS URL.
#[derive(Debug, Clone)]
pub struct ParsedDohUrl {
    pub host: String,
    pub path: String,
    pub port: u16,
}

impl ParsedDohUrl {
    pub fn parse(url: &str, fallback_sni: &str) -> Self {
        let rest = url
            .strip_prefix("https://")
            .or_else(|| url.strip_prefix("http://"))
            .unwrap_or(url);
        let (authority, path) = match rest.find('/') {
            Some(pos) => (&rest[..pos], &rest[pos..]),
            None => (rest, "/dns-query"),
        };
        let (host, port) = if let Some(colon) = authority.rfind(':') {
            if let Ok(p) = authority[colon + 1..].parse::<u16>() {
                (&authority[..colon], p)
            } else {
                (authority, 443)
            }
        } else {
            (authority, 443)
        };
        let host = if host.is_empty() {
            fallback_sni.to_string()
        } else {
            host.to_string()
        };
        let path = if path.is_empty() {
            "/dns-query".to_string()
        } else {
            path.to_string()
        };
        Self { host, path, port }
    }
}

/// Persistent DNS-over-HTTPS (RFC 8484 POST `application/dns-message`) client over
/// HTTP/1.1 keep-alive + `rustls`/`ring` on a `protect_fd`-protected TCP socket.
pub struct DohClient {
    targets: Vec<SocketAddr>,
    sni: String,
    host_header: String,
    path: String,
    timeout: Duration,
    tls_cfg: Arc<ClientConfig>,
    conn: Option<StreamOwned<ClientConnection, TcpStream>>,
    target_idx: usize,
}

impl DohClient {
    pub fn new(
        targets: Vec<SocketAddr>,
        sni: String,
        doh_url: &str,
        timeout: Duration,
    ) -> Self {
        let parsed = ParsedDohUrl::parse(doh_url, &sni);
        let effective_sni = if sni.is_empty() {
            parsed.host.clone()
        } else {
            sni
        };
        Self {
            targets,
            sni: effective_sni,
            host_header: parsed.host,
            path: parsed.path,
            timeout,
            tls_cfg: tls_config_doh(),
            conn: None,
            target_idx: 0,
        }
    }

    pub fn reset(&mut self) {
        self.conn = None;
    }

    fn ensure_connected(&mut self, protector: &dyn SocketProtector) -> io::Result<()> {
        if self.conn.is_some() {
            return Ok(());
        }
        let server_name = ServerName::try_from(self.sni.clone())
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "invalid DoH SNI"))?;

        let mut last_err = io::Error::new(io::ErrorKind::NotConnected, "no DoH targets");
        for attempt in 0..self.targets.len() {
            let idx = (self.target_idx + attempt) % self.targets.len();
            let target = self.targets[idx];
            match connect_protected_tcp(target, self.timeout, protector) {
                Ok(tcp) => {
                    let client = ClientConnection::new(self.tls_cfg.clone(), server_name.clone())
                        .map_err(|e| io::Error::other(format!("rustls init failed: {e}")))?;
                    let mut stream = StreamOwned::new(client, tcp);
                    while stream.conn.is_handshaking() {
                        stream.conn.complete_io(&mut stream.sock)?;
                    }
                    self.target_idx = idx;
                    self.conn = Some(stream);
                    return Ok(());
                }
                Err(e) => last_err = e,
            }
        }
        Err(last_err)
    }

    pub fn exchange(
        &mut self,
        wire_query: &[u8],
        protector: &dyn SocketProtector,
    ) -> io::Result<Vec<u8>> {
        for attempt in 0..2 {
            self.ensure_connected(protector)?;
            let req_header = format!(
                "POST {} HTTP/1.1\r\nHost: {}\r\nContent-Type: application/dns-message\r\nAccept: application/dns-message\r\nContent-Length: {}\r\nConnection: keep-alive\r\n\r\n",
                self.path,
                self.host_header,
                wire_query.len()
            );
            let stream = self.conn.as_mut().unwrap();
            let res = stream
                .write_all(req_header.as_bytes())
                .and_then(|_| stream.write_all(wire_query))
                .and_then(|_| stream.flush())
                .and_then(|_| read_http1_dns_response(stream));

            match res {
                Ok((body, keep_alive)) => {
                    if !keep_alive {
                        self.conn = None;
                    }
                    return Ok(body);
                }
                Err(e) => {
                    self.conn = None;
                    if attempt == 1 {
                        return Err(e);
                    }
                }
            }
        }
        Err(io::Error::other("DoH exchange failed"))
    }
}

/// Parse an HTTP/1.1 DoH response supporting both `Content-Length` and `Transfer-Encoding: chunked`.
fn read_http1_dns_response<R: Read>(r: &mut R) -> io::Result<(Vec<u8>, bool)> {
    let mut header_buf = Vec::with_capacity(512);
    let mut byte = [0u8; 1];
    let mut header_end = None;

    while header_buf.len() < 16_384 {
        let n = r.read(&mut byte)?;
        if n == 0 {
            return Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "EOF reading DoH headers",
            ));
        }
        header_buf.push(byte[0]);
        let len = header_buf.len();
        if len >= 4 && &header_buf[len - 4..len] == b"\r\n\r\n" {
            header_end = Some(len);
            break;
        }
    }

    let Some(hdr_len) = header_end else {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "DoH HTTP header exceeded 16 KiB",
        ));
    };

    let hdr_str = std::str::from_utf8(&header_buf[..hdr_len - 4])
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "non-UTF8 DoH headers"))?;

    let mut lines = hdr_str.split("\r\n");
    let status_line = lines
        .next()
        .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "missing HTTP status line"))?;
    let status_code = status_line
        .split_whitespace()
        .nth(1)
        .and_then(|s| s.parse::<u16>().ok())
        .unwrap_or(0);
    if status_code != 200 {
        return Err(io::Error::other(format!("DoH HTTP status {status_code}")));
    }

    let mut content_length: Option<usize> = None;
    let mut chunked = false;
    let mut keep_alive = true;

    for line in lines {
        if let Some((k, v)) = line.split_once(':') {
            let key = k.trim();
            let val = v.trim();
            if key.eq_ignore_ascii_case("content-length") {
                content_length = val.parse::<usize>().ok();
            } else if key.eq_ignore_ascii_case("transfer-encoding")
                && val.to_ascii_lowercase().contains("chunked")
            {
                chunked = true;
            } else if key.eq_ignore_ascii_case("connection")
                && val.to_ascii_lowercase().contains("close")
            {
                keep_alive = false;
            }
        }
    }

    let body = if chunked {
        read_chunked_body(r)?
    } else if let Some(cl) = content_length {
        if cl < 12 || cl > 65_535 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                format!("invalid DoH Content-Length: {cl}"),
            ));
        }
        let mut buf = vec![0u8; cl];
        r.read_exact(&mut buf)?;
        buf
    } else {
        keep_alive = false;
        let mut buf = Vec::new();
        r.take(65_536).read_to_end(&mut buf)?;
        buf
    };

    if body.len() < 12 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "DoH DNS body shorter than 12 bytes",
        ));
    }

    Ok((body, keep_alive))
}

fn read_chunked_body<R: Read>(r: &mut R) -> io::Result<Vec<u8>> {
    let mut out = Vec::new();
    let mut line = Vec::with_capacity(32);
    let mut b = [0u8; 1];

    loop {
        line.clear();
        while line.len() < 64 {
            r.read_exact(&mut b)?;
            line.push(b[0]);
            if line.len() >= 2 && &line[line.len() - 2..] == b"\r\n" {
                break;
            }
        }
        let size_str = std::str::from_utf8(&line[..line.len().saturating_sub(2)])
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "invalid chunk size"))?
            .split(';')
            .next()
            .unwrap_or("")
            .trim();
        let chunk_size = usize::from_str_radix(size_str, 16)
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "bad hex chunk size"))?;
        if chunk_size == 0 {
            // Drain trailing CRLF.
            let mut crlf = [0u8; 2];
            let _ = r.read_exact(&mut crlf);
            break;
        }
        if out.len() + chunk_size > 65_535 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "DoH chunked response exceeds 64 KiB",
            ));
        }
        let start = out.len();
        out.resize(start + chunk_size, 0);
        r.read_exact(&mut out[start..])?;
        let mut crlf = [0u8; 2];
        r.read_exact(&mut crlf)?;
    }

    Ok(out)
}

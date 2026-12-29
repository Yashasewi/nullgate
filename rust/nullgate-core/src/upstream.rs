//! Upstream DNS transports (Plain UDP rotating socket pool, TCP/53 fallback,
//! DoT RFC 7858 over `rustls` + `ring`, DoH RFC 8484 over HTTP/1.1 keep-alive + `rustls` + `ring`).
//!
//! Every outbound socket calls `SocketProtector::protect_fd(fd)` strictly BEFORE `connect()`
//! so Android `VpnService` never routes upstream DNS packets back into the TUN interface.

use crate::cache::boottime_ns;
use rustls::pki_types::ServerName;
use rustls::{ClientConfig, ClientConnection, RootCertStore, StreamOwned};
use serde::{Deserialize, Serialize};
use std::io::{self, BufReader, Cursor, Read, Write};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, TcpStream, UdpSocket};
use std::os::fd::{AsRawFd, FromRawFd, RawFd};
use std::sync::{Arc, OnceLock};
use std::time::Duration;

pub const DEFAULT_UDP_POOL_SIZE: usize = 8;
pub const DEFAULT_SOCKET_ROTATE_QUERIES: u64 = 4096;
pub const DEFAULT_SOCKET_ROTATE_NS: u64 = 60_000_000_000; // 60s
/// Proactively retire idle TLS keep-alive sockets before cellular NAT / server idle timeouts
/// (typically 60–120s) to avoid 2.5s blackholed-write stalls. Reconnects reuse TLS 1.3 tickets.
pub const MAX_IDLE_TLS_CONN_NS: u64 = 45_000_000_000; // 45s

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
    connect_protected_tcp_cancellable(peer, timeout, protector, None)
}

#[inline]
fn is_cancel_fd_signaled(cancel_fd: Option<RawFd>) -> bool {
    let Some(cfd) = cancel_fd else {
        return false;
    };
    if cfd < 0 {
        return false;
    }
    let mut pfd = libc::pollfd {
        fd: cfd,
        events: libc::POLLIN,
        revents: 0,
    };
    let rc = unsafe { libc::poll(&mut pfd, 1, 0) };
    rc > 0 && (pfd.revents & (libc::POLLIN | libc::POLLHUP | libc::POLLERR)) != 0
}

/// Open a connected TCP stream with bounded timeout and instant `< 1 ms` `eventfd` cancellation.
pub fn connect_protected_tcp_cancellable(
    peer: SocketAddr,
    timeout: Duration,
    protector: &dyn SocketProtector,
    cancel_fd: Option<RawFd>,
) -> io::Result<TcpStream> {
    if is_cancel_fd_signaled(cancel_fd) {
        return Err(io::Error::new(
            io::ErrorKind::Interrupted,
            "TCP connect cancelled",
        ));
    }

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
        let timeout_ms = timeout.as_millis().min(i32::MAX as u128) as libc::c_int;
        let prc = if let Some(cfd) = cancel_fd.filter(|&c| c >= 0) {
            let mut pfds = [
                libc::pollfd {
                    fd,
                    events: libc::POLLOUT,
                    revents: 0,
                },
                libc::pollfd {
                    fd: cfd,
                    events: libc::POLLIN,
                    revents: 0,
                },
            ];
            let r = unsafe { libc::poll(pfds.as_mut_ptr(), 2, timeout_ms) };
            if r > 0 && (pfds[1].revents & (libc::POLLIN | libc::POLLHUP | libc::POLLERR)) != 0 {
                unsafe { libc::close(fd) };
                return Err(io::Error::new(
                    io::ErrorKind::Interrupted,
                    "TCP connect cancelled",
                ));
            }
            r
        } else {
            let mut pfd = libc::pollfd {
                fd,
                events: libc::POLLOUT,
                revents: 0,
            };
            unsafe { libc::poll(&mut pfd, 1, timeout_ms) }
        };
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
/// clean Android NDK cross-compile with zero CMake/BoringSSL dependencies) and a shared
/// 256-entry TLS 1.3 session ticket cache across all worker connections.
#[allow(deprecated)]
fn tls_config_dot() -> Arc<ClientConfig> {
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
        cfg.resumption = rustls::client::Resumption::in_memory_sessions(256);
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
        cfg.resumption = rustls::client::Resumption::in_memory_sessions(256);
        Arc::new(cfg)
    })
    .clone()
}

#[inline]
fn wait_fd_cancellable(
    fd: RawFd,
    events: i16,
    timeout: Duration,
    cancel_fd: Option<RawFd>,
) -> io::Result<()> {
    let timeout_ms = timeout.as_millis().min(i32::MAX as u128) as libc::c_int;
    let prc = if let Some(cfd) = cancel_fd.filter(|&c| c >= 0) {
        let mut pfds = [
            libc::pollfd {
                fd,
                events,
                revents: 0,
            },
            libc::pollfd {
                fd: cfd,
                events: libc::POLLIN,
                revents: 0,
            },
        ];
        let r = unsafe { libc::poll(pfds.as_mut_ptr(), 2, timeout_ms) };
        if r > 0 && (pfds[1].revents & (libc::POLLIN | libc::POLLHUP | libc::POLLERR)) != 0 {
            return Err(io::Error::new(
                io::ErrorKind::Interrupted,
                "TLS I/O cancelled",
            ));
        }
        r
    } else {
        let mut pfd = libc::pollfd {
            fd,
            events,
            revents: 0,
        };
        unsafe { libc::poll(&mut pfd, 1, timeout_ms) }
    };
    if prc == 0 {
        Err(io::Error::new(io::ErrorKind::TimedOut, "TLS I/O timed out"))
    } else if prc < 0 {
        Err(io::Error::last_os_error())
    } else {
        Ok(())
    }
}

fn complete_tls_handshake_cancellable(
    stream: &mut StreamOwned<ClientConnection, TcpStream>,
    timeout: Duration,
    cancel_fd: Option<RawFd>,
) -> io::Result<()> {
    while stream.conn.is_handshaking() {
        let mut ev: i16 = 0;
        if stream.conn.wants_read() {
            ev |= libc::POLLIN;
        }
        if stream.conn.wants_write() {
            ev |= libc::POLLOUT;
        }
        if ev != 0 {
            wait_fd_cancellable(stream.sock.as_raw_fd(), ev, timeout, cancel_fd)?;
        }
        stream.conn.complete_io(&mut stream.sock)?;
    }
    Ok(())
}
/// Zero-blocking health check on an idle keep-alive TLS socket before reusing it:
/// 1. Retires sockets older than `MAX_IDLE_TLS_CONN_NS` (avoids cellular NAT blackholes).
/// 2. Detects peer TCP FIN/RST or TLS `close_notify` in `< 5 µs` before writing.
/// 3. Drains post-handshake TLS 1.3 `NewSessionTicket` messages into the shared resumption cache.
fn is_tls_stream_reusable(
    stream: &mut StreamOwned<ClientConnection, TcpStream>,
    last_used_ns: u64,
    now_ns: u64,
) -> bool {
    if now_ns.saturating_sub(last_used_ns) >= MAX_IDLE_TLS_CONN_NS {
        return false;
    }
    let fd = stream.sock.as_raw_fd();
    for _ in 0..4 {
        let mut pfd = libc::pollfd {
            fd,
            events: libc::POLLIN | libc::POLLHUP | libc::POLLERR | libc::POLLRDHUP,
            revents: 0,
        };
        let rc = unsafe { libc::poll(&mut pfd, 1, 0) };
        if rc < 0 {
            return false;
        }
        if rc == 0 {
            return true;
        }
        if (pfd.revents & (libc::POLLHUP | libc::POLLERR | libc::POLLRDHUP)) != 0 {
            return false;
        }
        if (pfd.revents & libc::POLLIN) != 0 {
            let mut peek = [0u8; 1];
            let n = unsafe {
                libc::recv(
                    fd,
                    peek.as_mut_ptr() as *mut libc::c_void,
                    1,
                    libc::MSG_PEEK | libc::MSG_DONTWAIT,
                )
            };
            if n == 0 {
                // Clean peer TCP FIN
                return false;
            }
            if n < 0 {
                let err = io::Error::last_os_error();
                if err.kind() == io::ErrorKind::WouldBlock {
                    return true;
                }
                return false;
            }
            // Kernel recv buffer has TLS record bytes ready (e.g., TLS 1.3 NewSessionTicket or close_notify).
            match stream.conn.read_tls(&mut stream.sock) {
                Ok(0) | Err(_) => return false,
                Ok(_) => match stream.conn.process_new_packets() {
                    Ok(io_state) => {
                        if io_state.peer_has_closed() || io_state.plaintext_bytes_to_read() > 0 {
                            return false;
                        }
                    }
                    Err(_) => return false,
                },
            }
        }
    }
    true
}

/// Persistent DNS-over-TLS (RFC 7858) client with automatic connection reuse, eager warm-up,
/// single-record writes, and instant stale-socket detection.
pub struct DotClient {
    targets: Vec<SocketAddr>,
    sni: String,
    timeout: Duration,
    tls_cfg: Arc<ClientConfig>,
    conn: Option<StreamOwned<ClientConnection, TcpStream>>,
    last_used_ns: u64,
    tx_buf: Vec<u8>,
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
            last_used_ns: 0,
            tx_buf: Vec::with_capacity(512),
            target_idx: 0,
        }
    }

    pub fn reset(&mut self) {
        self.conn = None;
        self.last_used_ns = 0;
    }

    /// Eagerly establish the TCP + TLS 1.3 session in the background so the first cold lookup
    /// pays only 1 RTT instead of TCP SYN + TLS handshake + DNS query.
    pub fn warm(&mut self, protector: &dyn SocketProtector, cancel_fd: Option<RawFd>) -> bool {
        let warm_timeout = self.timeout.min(Duration::from_millis(1800));
        self.ensure_connected(protector, cancel_fd, warm_timeout)
            .is_ok()
    }

    fn ensure_connected(
        &mut self,
        protector: &dyn SocketProtector,
        cancel_fd: Option<RawFd>,
        connect_timeout: Duration,
    ) -> io::Result<()> {
        if let Some(stream) = self.conn.as_mut() {
            if is_tls_stream_reusable(stream, self.last_used_ns, boottime_ns()) {
                return Ok(());
            }
            self.conn = None;
        }
        let server_name = ServerName::try_from(self.sni.clone())
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "invalid DoT SNI"))?;

        let mut last_err = io::Error::new(io::ErrorKind::NotConnected, "no DoT targets");
        for attempt in 0..self.targets.len() {
            if is_cancel_fd_signaled(cancel_fd) {
                return Err(io::Error::new(
                    io::ErrorKind::Interrupted,
                    "DoT connect cancelled",
                ));
            }
            let idx = (self.target_idx + attempt) % self.targets.len();
            let target = self.targets[idx];
            match connect_protected_tcp_cancellable(target, connect_timeout, protector, cancel_fd) {
                Ok(tcp) => {
                    let _ = tcp.set_read_timeout(Some(self.timeout));
                    let _ = tcp.set_write_timeout(Some(self.timeout));
                    let client = ClientConnection::new(self.tls_cfg.clone(), server_name.clone())
                        .map_err(|e| io::Error::other(format!("rustls init failed: {e}")))?;
                    let mut stream = StreamOwned::new(client, tcp);
                    complete_tls_handshake_cancellable(&mut stream, connect_timeout, cancel_fd)?;
                    self.target_idx = idx;
                    self.last_used_ns = boottime_ns();
                    self.conn = Some(stream);
                    return Ok(());
                }
                Err(e) => {
                    if e.kind() == io::ErrorKind::Interrupted {
                        return Err(e);
                    }
                    last_err = e;
                }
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
        self.exchange_cancellable(wire_query, protector, None)
    }

    pub fn exchange_cancellable(
        &mut self,
        wire_query: &[u8],
        protector: &dyn SocketProtector,
        cancel_fd: Option<RawFd>,
    ) -> io::Result<Vec<u8>> {
        if wire_query.len() > u16::MAX as usize {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "DNS query exceeds 65535 bytes",
            ));
        }
        self.tx_buf.clear();
        self.tx_buf
            .extend_from_slice(&(wire_query.len() as u16).to_be_bytes());
        self.tx_buf.extend_from_slice(wire_query);

        for attempt in 0..2 {
            self.ensure_connected(protector, cancel_fd, self.timeout)?;
            let stream = self.conn.as_mut().unwrap();
            let res = stream
                .write_all(&self.tx_buf)
                .and_then(|_| stream.flush())
                .and_then(|_| read_dns_tcp_frame(stream));
            match res {
                Ok(resp) => {
                    self.last_used_ns = boottime_ns();
                    return Ok(resp);
                }
                Err(e) => {
                    self.conn = None;
                    if attempt == 1 || e.kind() == io::ErrorKind::Interrupted {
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

/// Build an HTTP/1.1 RFC 8484 POST request (`headers + wire_query`) into a single contiguous
/// buffer so TLS encrypts and transmits the entire query in ONE record and ONE TCP segment.
fn build_doh_http1_request(buf: &mut Vec<u8>, path: &str, host: &str, wire_query: &[u8]) {
    buf.clear();
    let _ = write!(
        buf,
        "POST {} HTTP/1.1\r\nHost: {}\r\nContent-Type: application/dns-message\r\nAccept: application/dns-message\r\nContent-Length: {}\r\nConnection: keep-alive\r\n\r\n",
        path,
        host,
        wire_query.len()
    );
    buf.extend_from_slice(wire_query);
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
    last_used_ns: u64,
    tx_buf: Vec<u8>,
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
            last_used_ns: 0,
            tx_buf: Vec::with_capacity(512),
            target_idx: 0,
        }
    }

    pub fn reset(&mut self) {
        self.conn = None;
        self.last_used_ns = 0;
    }

    /// Eagerly pre-warm the TCP + TLS 1.3 connection so the first cold lookup pays 1 RTT
    /// instead of TCP SYN + TLS handshake + HTTP POST.
    pub fn warm(&mut self, protector: &dyn SocketProtector, cancel_fd: Option<RawFd>) -> bool {
        let warm_timeout = self.timeout.min(Duration::from_millis(1800));
        self.ensure_connected(protector, cancel_fd, warm_timeout)
            .is_ok()
    }

    fn ensure_connected(
        &mut self,
        protector: &dyn SocketProtector,
        cancel_fd: Option<RawFd>,
        connect_timeout: Duration,
    ) -> io::Result<()> {
        if let Some(stream) = self.conn.as_mut() {
            if is_tls_stream_reusable(stream, self.last_used_ns, boottime_ns()) {
                return Ok(());
            }
            self.conn = None;
        }
        let server_name = ServerName::try_from(self.sni.clone())
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "invalid DoH SNI"))?;

        let mut last_err = io::Error::new(io::ErrorKind::NotConnected, "no DoH targets");
        for attempt in 0..self.targets.len() {
            if is_cancel_fd_signaled(cancel_fd) {
                return Err(io::Error::new(
                    io::ErrorKind::Interrupted,
                    "DoH connect cancelled",
                ));
            }
            let idx = (self.target_idx + attempt) % self.targets.len();
            let target = self.targets[idx];
            match connect_protected_tcp_cancellable(target, connect_timeout, protector, cancel_fd) {
                Ok(tcp) => {
                    let _ = tcp.set_read_timeout(Some(self.timeout));
                    let _ = tcp.set_write_timeout(Some(self.timeout));
                    let client = ClientConnection::new(self.tls_cfg.clone(), server_name.clone())
                        .map_err(|e| io::Error::other(format!("rustls init failed: {e}")))?;
                    let mut stream = StreamOwned::new(client, tcp);
                    complete_tls_handshake_cancellable(&mut stream, connect_timeout, cancel_fd)?;
                    self.target_idx = idx;
                    self.last_used_ns = boottime_ns();
                    self.conn = Some(stream);
                    return Ok(());
                }
                Err(e) => {
                    if e.kind() == io::ErrorKind::Interrupted {
                        return Err(e);
                    }
                    last_err = e;
                }
            }
        }
        Err(last_err)
    }

    pub fn exchange(
        &mut self,
        wire_query: &[u8],
        protector: &dyn SocketProtector,
    ) -> io::Result<Vec<u8>> {
        self.exchange_cancellable(wire_query, protector, None)
    }

    pub fn exchange_cancellable(
        &mut self,
        wire_query: &[u8],
        protector: &dyn SocketProtector,
        cancel_fd: Option<RawFd>,
    ) -> io::Result<Vec<u8>> {
        build_doh_http1_request(&mut self.tx_buf, &self.path, &self.host_header, wire_query);

        for attempt in 0..2 {
            self.ensure_connected(protector, cancel_fd, self.timeout)?;
            let stream = self.conn.as_mut().unwrap();
            let res = stream
                .write_all(&self.tx_buf)
                .and_then(|_| stream.flush())
                .and_then(|_| read_http1_dns_response(stream));

            match res {
                Ok((body, keep_alive)) => {
                    if keep_alive {
                        self.last_used_ns = boottime_ns();
                    } else {
                        self.conn = None;
                        self.last_used_ns = 0;
                    }
                    return Ok(body);
                }
                Err(e) => {
                    self.conn = None;
                    self.last_used_ns = 0;
                    if attempt == 1 || e.kind() == io::ErrorKind::Interrupted {
                        return Err(e);
                    }
                }
            }
        }
        Err(io::Error::other("DoH exchange failed"))
    }
}

/// Find the end index (exclusive) of `\r\n\r\n` inside `buf`.
fn find_header_end(buf: &[u8]) -> Option<usize> {
    buf.windows(4).position(|w| w == b"\r\n\r\n").map(|p| p + 4)
}

/// Parse an HTTP/1.1 DoH response using chunked 2 KiB reads (typically 1 single `read()` for
/// both headers and DNS reply body) supporting `Content-Length` and `Transfer-Encoding: chunked`.
fn read_http1_dns_response<R: Read>(r: &mut R) -> io::Result<(Vec<u8>, bool)> {
    let mut raw = Vec::with_capacity(2048);
    let mut chunk = [0u8; 2048];
    let mut header_end = None;

    while raw.len() < 16_384 {
        let n = r.read(&mut chunk)?;
        if n == 0 {
            return Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "EOF reading DoH headers",
            ));
        }
        let search_from = raw.len().saturating_sub(3);
        raw.extend_from_slice(&chunk[..n]);
        if let Some(rel_end) = find_header_end(&raw[search_from..]) {
            header_end = Some(search_from + rel_end);
            break;
        }
    }

    let Some(hdr_len) = header_end else {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "DoH HTTP header exceeded 16 KiB",
        ));
    };

    let hdr_str = std::str::from_utf8(&raw[..hdr_len - 4])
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

    let body_prefix = &raw[hdr_len..];

    let body = if chunked {
        let mut combined = BufReader::with_capacity(2048, Cursor::new(body_prefix).chain(r));
        read_chunked_body(&mut combined)?
    } else if let Some(cl) = content_length {
        if cl < 12 || cl > 65_535 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                format!("invalid DoH Content-Length: {cl}"),
            ));
        }
        if body_prefix.len() >= cl {
            if body_prefix.len() > cl {
                keep_alive = false;
            }
            body_prefix[..cl].to_vec()
        } else {
            let mut buf = vec![0u8; cl];
            buf[..body_prefix.len()].copy_from_slice(body_prefix);
            r.read_exact(&mut buf[body_prefix.len()..])?;
            buf
        }
    } else {
        keep_alive = false;
        let mut buf = Vec::with_capacity(body_prefix.len() + 256);
        buf.extend_from_slice(body_prefix);
        let max_remaining = 65_536u64.saturating_sub(buf.len() as u64);
        r.take(max_remaining).read_to_end(&mut buf)?;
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

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;
    use std::time::Instant;

    #[test]
    fn test_doh_http1_single_buffer_request() {
        let mut buf = Vec::new();
        let dns_query = [0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0];
        build_doh_http1_request(&mut buf, "/dns-query", "cloudflare-dns.com", &dns_query);
        let text = String::from_utf8_lossy(&buf[..buf.len() - dns_query.len()]);
        assert!(text.starts_with("POST /dns-query HTTP/1.1\r\n"));
        assert!(text.contains("Host: cloudflare-dns.com\r\n"));
        assert!(text.contains("Content-Length: 12\r\n"));
        assert!(text.contains("Connection: keep-alive\r\n"));
        assert!(text.ends_with("\r\n\r\n"));
        assert_eq!(&buf[buf.len() - dns_query.len()..], &dns_query);
    }

    #[test]
    fn test_buffered_http1_response_content_length_and_chunked() {
        let body = [0xab, 0xcd, 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0, 0x01, 0x02];
        let mut raw = format!(
            "HTTP/1.1 200 OK\r\nContent-Type: application/dns-message\r\nContent-Length: {}\r\nConnection: keep-alive\r\n\r\n",
            body.len()
        )
        .into_bytes();
        raw.extend_from_slice(&body);

        // Single-chunk read (headers + body together)
        let (parsed, keep_alive) = read_http1_dns_response(&mut Cursor::new(&raw)).unwrap();
        assert!(keep_alive);
        assert_eq!(parsed, body);

        // Chunked transfer-encoding + Connection: close
        let mut chunked_raw = b"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n".to_vec();
        chunked_raw.extend_from_slice(format!("{:x}\r\n", 6).as_bytes());
        chunked_raw.extend_from_slice(&body[..6]);
        chunked_raw.extend_from_slice(b"\r\n");
        chunked_raw.extend_from_slice(format!("{:x}\r\n", body.len() - 6).as_bytes());
        chunked_raw.extend_from_slice(&body[6..]);
        chunked_raw.extend_from_slice(b"\r\n0\r\n\r\n");

        let (parsed_chunked, keep_alive_c) =
            read_http1_dns_response(&mut Cursor::new(&chunked_raw)).unwrap();
        assert!(!keep_alive_c);
        assert_eq!(parsed_chunked, body);
    }

    #[test]
    fn test_connect_aborts_immediately_when_cancel_fd_signaled() {
        let efd = unsafe { libc::eventfd(1, libc::EFD_NONBLOCK | libc::EFD_CLOEXEC) };
        assert!(efd >= 0);
        let start = Instant::now();
        let peer: SocketAddr = "192.0.2.1:443".parse().unwrap(); // TEST-NET-1
        let err = connect_protected_tcp_cancellable(
            peer,
            Duration::from_secs(5),
            &NoopProtector,
            Some(efd),
        )
        .unwrap_err();
        unsafe { libc::close(efd) };
        assert_eq!(err.kind(), io::ErrorKind::Interrupted);
        assert!(start.elapsed() < Duration::from_millis(100));
    }
}

//! `NullgateEngine` and full Linux/Android TUN `epoll` event loop with lock-free
//! `ArcSwap<RuleDb>` live reload, instant `eventfd` wakeup/stop, rotating protected
//! UDP pool, TCP/53 fallback, async DoT/DoH workers, and TCP/853 fast RST.

use crate::analytics::{AnalyticsStore, QueryOutcome};
use crate::cache::{boottime_ns, CacheConfig, CacheHit, CacheKey, DnsCache};
use crate::mmap_db::RuleDb;
use crate::packet::{
    build_blocked_ip_packet, build_servfail_dns_response, build_tcp_rst_response,
    build_udp_ip_response, is_dns_truncated, parse_dns_query, parse_ip_packet, validate_dns_reply,
    BlockMode, ParsedIpPacket,
};
use crate::proxy::{
    InFlightEntry, InFlightTable, ReplyMatch, DEFAULT_MAX_IN_FLIGHT, DEFAULT_QUERY_TIMEOUT_NS,
};
use crate::rules::LookupResult;
use crate::upstream::{
    exchange_tcp_dns, DohClient, DotClient, SocketProtector, UdpUpstreamPool, UpstreamConfig,
    UpstreamProtocol, DEFAULT_UDP_POOL_SIZE,
};
use arc_swap::ArcSwap;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::io;
use std::net::SocketAddr;
use std::os::fd::RawFd;
use std::path::Path;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU64, Ordering};
use std::sync::{mpsc, Arc, Mutex};
use std::time::Duration;

const ASYNC_WORKER_COUNT: usize = 4;
const PREWARM_WORKER_COUNT: usize = 2;
const MAX_PENDING_ASYNC_KEYS: usize = 512;
const MAX_WAITERS_PER_KEY: usize = 16;

fn default_block_ttl_sec() -> u32 {
    120
}
fn default_true() -> bool {
    true
}
fn default_cache_capacity() -> usize {
    4096
}
fn default_cache_min_ttl() -> u32 {
    30
}
fn default_cache_max_ttl() -> u32 {
    86_400
}
fn default_cache_neg_ttl() -> u32 {
    60
}
fn default_cache_stale_sec() -> u32 {
    30
}
fn default_upstream_address() -> String {
    "1.1.1.1:443".to_string()
}
fn default_upstream_sni() -> String {
    "cloudflare-dns.com".to_string()
}
fn default_upstream_doh_url() -> String {
    "https://cloudflare-dns.com/dns-query".to_string()
}
fn default_bootstrap_ips() -> Vec<String> {
    vec!["1.1.1.1".to_string(), "1.0.0.1".to_string()]
}
fn default_analytics_ring_cap() -> usize {
    4096
}

/// Engine runtime configuration matching `docs/JNI_CONTRACT.md` `configJson`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineConfig {
    #[serde(default)]
    pub block_mode: BlockMode,
    #[serde(default = "default_block_ttl_sec")]
    pub block_ttl_sec: u32,
    #[serde(default = "default_true")]
    pub cache_enabled: bool,
    #[serde(default = "default_cache_capacity")]
    pub cache_capacity: usize,
    #[serde(default = "default_cache_min_ttl")]
    pub cache_min_ttl_sec: u32,
    #[serde(default = "default_cache_max_ttl")]
    pub cache_max_ttl_sec: u32,
    #[serde(default = "default_cache_neg_ttl")]
    pub cache_negative_ttl_sec: u32,
    #[serde(default = "default_cache_stale_sec")]
    pub cache_serve_stale_sec: u32,
    #[serde(default)]
    pub upstream_protocol: UpstreamProtocol,
    #[serde(default = "default_upstream_address")]
    pub upstream_address: String,
    #[serde(default = "default_upstream_sni")]
    pub upstream_sni: String,
    #[serde(default = "default_upstream_doh_url")]
    pub upstream_doh_url: String,
    #[serde(default = "default_bootstrap_ips")]
    pub upstream_bootstrap_ips: Vec<String>,
    #[serde(default = "default_true")]
    pub fast_reject_dot_853: bool,
    #[serde(default = "default_analytics_ring_cap")]
    pub analytics_ring_cap: usize,
}

impl Default for EngineConfig {
    fn default() -> Self {
        Self {
            block_mode: BlockMode::NullIp,
            block_ttl_sec: default_block_ttl_sec(),
            cache_enabled: true,
            cache_capacity: default_cache_capacity(),
            cache_min_ttl_sec: default_cache_min_ttl(),
            cache_max_ttl_sec: default_cache_max_ttl(),
            cache_negative_ttl_sec: default_cache_neg_ttl(),
            cache_serve_stale_sec: default_cache_stale_sec(),
            upstream_protocol: UpstreamProtocol::Doh,
            upstream_address: default_upstream_address(),
            upstream_sni: default_upstream_sni(),
            upstream_doh_url: default_upstream_doh_url(),
            upstream_bootstrap_ips: default_bootstrap_ips(),
            fast_reject_dot_853: true,
            analytics_ring_cap: default_analytics_ring_cap(),
        }
    }
}

impl EngineConfig {
    pub fn cache_config(&self) -> CacheConfig {
        CacheConfig {
            enabled: self.cache_enabled,
            capacity: self.cache_capacity,
            min_ttl_sec: self.cache_min_ttl_sec,
            max_ttl_sec: self.cache_max_ttl_sec,
            negative_ttl_sec: self.cache_negative_ttl_sec,
            serve_stale_sec: self.cache_serve_stale_sec,
        }
    }

    pub fn upstream_config(&self) -> UpstreamConfig {
        UpstreamConfig {
            protocol: self.upstream_protocol,
            address: self.upstream_address.clone(),
            sni: self.upstream_sni.clone(),
            doh_url: self.upstream_doh_url.clone(),
            bootstrap_ips: self.upstream_bootstrap_ips.clone(),
            timeout_ms: 2500,
        }
    }
}

/// Core Nullgate engine instance exposed to Android JNI and Rust callers.
pub struct NullgateEngine {
    db: Arc<ArcSwap<RuleDb>>,
    config: Arc<ArcSwap<EngineConfig>>,
    cache: Arc<Mutex<DnsCache>>,
    analytics: Arc<Mutex<AnalyticsStore>>,
    stop_efd: AtomicI32,
    cmd_efd: AtomicI32,
    running: AtomicBool,
    loop_gen: AtomicU64,
    network_gen: AtomicU64,
    network_changed: AtomicBool,
    config_changed: AtomicBool,
}

impl NullgateEngine {
    pub fn new(db: RuleDb, config: EngineConfig) -> io::Result<Self> {
        let stop_efd = create_eventfd()?;
        let cmd_efd = match create_eventfd() {
            Ok(fd) => fd,
            Err(e) => {
                unsafe { libc::close(stop_efd) };
                return Err(e);
            }
        };
        let cache = DnsCache::new(config.cache_config());
        let analytics = AnalyticsStore::new(config.analytics_ring_cap);

        Ok(Self {
            db: Arc::new(ArcSwap::from_pointee(db)),
            config: Arc::new(ArcSwap::from_pointee(config)),
            cache: Arc::new(Mutex::new(cache)),
            analytics: Arc::new(Mutex::new(analytics)),
            stop_efd: AtomicI32::new(stop_efd),
            cmd_efd: AtomicI32::new(cmd_efd),
            running: AtomicBool::new(false),
            loop_gen: AtomicU64::new(0),
            network_gen: AtomicU64::new(1),
            network_changed: AtomicBool::new(false),
            config_changed: AtomicBool::new(false),
        })
    }

    pub fn open_mmap_or_empty(ngdb_path: &str, config: EngineConfig) -> io::Result<Self> {
        let db = if ngdb_path.is_empty() {
            RuleDb::empty()
        } else {
            RuleDb::open_mmap(ngdb_path)?
        };
        Self::new(db, config)
    }

    /// Lock-free atomic live DB reload (`ArcSwap`) while the VPN loop runs with zero dropped packets.
    pub fn reload_db_mmap(&self, ngdb_path: impl AsRef<Path>) -> io::Result<()> {
        let new_db = RuleDb::open_mmap(ngdb_path)?;
        self.db.store(Arc::new(new_db));
        Ok(())
    }

    /// Lock-free atomic replacement with an owned or mapped `RuleDb`.
    pub fn swap_db(&self, new_db: RuleDb) {
        self.db.store(Arc::new(new_db));
    }

    /// Atomically update runtime config (block mode, block TTL, cache, upstream transport).
    pub fn update_config(&self, new_config: EngineConfig) {
        let cache_cfg = new_config.cache_config();
        self.config.store(Arc::new(new_config));
        if let Ok(mut cache) = self.cache.lock() {
            cache.update_config(cache_cfg);
        }
        self.config_changed.store(true, Ordering::Release);
        signal_eventfd(self.cmd_efd.load(Ordering::Acquire));
    }

    /// Signal the `epoll` loop to exit cleanly (< 1 ms).
    pub fn stop_vpn_loop(&self) {
        self.running.store(false, Ordering::Release);
        signal_eventfd(self.stop_efd.load(Ordering::Acquire));
    }

    /// Signal network handoff (Wi-Fi <-> cellular) to rebuild pooled sockets & reset connections.
    pub fn on_network_changed(&self) {
        self.network_gen.fetch_add(1, Ordering::AcqRel);
        self.network_changed.store(true, Ordering::Release);
        signal_eventfd(self.cmd_efd.load(Ordering::Acquire));
    }

    /// Clear all cached DNS responses.
    pub fn flush_cache(&self) {
        if let Ok(mut cache) = self.cache.lock() {
            cache.clear();
        }
    }

    /// Look up a domain against the currently active `RuleDb` (for UI rule tester).
    pub fn lookup_domain(&self, domain: &str) -> (LookupResult, String) {
        let db = self.db.load();
        let res = db.lookup(domain.as_bytes());
        let name = res
            .list_id
            .and_then(|id| db.list_name(id))
            .unwrap_or("")
            .to_string();
        (res, name)
    }

    /// Batched analytics pull returning exact JSON matching `docs/JNI_CONTRACT.md`.
    pub fn drain_analytics_json(&self, max_events: usize) -> String {
        let db = self.db.load();
        let db_rules = db.entry_count();
        let db_mmap_bytes = db.mmap_bytes();
        let list_names = db.list_names();

        if let Ok(mut store) = self.analytics.lock() {
            store.drain_batch_json(max_events, db_rules, db_mmap_bytes, list_names)
        } else {
            "{}".to_string()
        }
    }

    /// Run the blocking Linux/Android TUN `epoll` event loop.
    ///
    /// Does NOT close `tun_fd` on exit (owned by Android `ParcelFileDescriptor` or caller).
    /// Returns `0` on clean stop, non-zero error code on fault.
    pub fn run_vpn_loop(&self, tun_fd: RawFd, protector: Arc<dyn SocketProtector>) -> i32 {
        if tun_fd < 0 {
            return -1;
        }
        let my_gen = self.loop_gen.fetch_add(1, Ordering::AcqRel) + 1;
        let stop_efd = self.stop_efd.load(Ordering::Acquire);
        let cmd_efd = self.cmd_efd.load(Ordering::Acquire);
        drain_eventfd(stop_efd);
        drain_eventfd(cmd_efd);

        // Clear any pending flags before loading fresh config for this loop generation
        // so warm TUN restarts never trigger a spurious first-packet SERVFAIL / pool reset.
        self.config_changed.store(false, Ordering::Release);
        self.network_changed.store(false, Ordering::Release);
        self.running.store(true, Ordering::Release);

        // Set tun_fd non-blocking so we can drain bursts without blocking epoll.
        let prev_flags = unsafe { libc::fcntl(tun_fd, libc::F_GETFL) };
        if prev_flags >= 0 && (prev_flags & libc::O_NONBLOCK) == 0 {
            unsafe { libc::fcntl(tun_fd, libc::F_SETFL, prev_flags | libc::O_NONBLOCK) };
        }

        let epfd = unsafe { libc::epoll_create1(libc::EPOLL_CLOEXEC) };
        if epfd < 0 {
            if self.loop_gen.load(Ordering::Acquire) == my_gen {
                self.running.store(false, Ordering::Release);
            }
            return -2;
        }

        const TOKEN_TUN: u64 = 1;
        const TOKEN_STOP: u64 = 2;
        const TOKEN_CMD: u64 = 3;
        const TOKEN_UDP_BASE: u64 = 1024;

        if epoll_add(epfd, tun_fd, TOKEN_TUN).is_err()
            || epoll_add(epfd, stop_efd, TOKEN_STOP).is_err()
            || epoll_add(epfd, cmd_efd, TOKEN_CMD).is_err()
        {
            unsafe { libc::close(epfd) };
            if self.loop_gen.load(Ordering::Acquire) == my_gen {
                self.running.store(false, Ordering::Release);
            }
            return -3;
        }

        let mut cur_cfg = (**self.config.load()).clone();
        let mut upstream_cfg = cur_cfg.upstream_config();
        let mut targets = upstream_cfg.resolve_targets();
        let mut cur_net_gen = self.network_gen.load(Ordering::Acquire);

        let mut udp_pool: Option<UdpUpstreamPool> = None;
        if upstream_cfg.protocol == UpstreamProtocol::Udp {
            if let Ok(pool) = UdpUpstreamPool::new(
                targets[0],
                DEFAULT_UDP_POOL_SIZE,
                boottime_ns(),
                protector.as_ref(),
            ) {
                for (i, s) in pool.sockets().iter().enumerate() {
                    let _ = epoll_add(epfd, s.raw_fd(), TOKEN_UDP_BASE + i as u64);
                }
                udp_pool = Some(pool);
            }
        }

        let completed_async: Arc<Mutex<VecDeque<AsyncUpstreamResult>>> =
            Arc::new(Mutex::new(VecDeque::with_capacity(128)));
        let mut async_workers = spawn_async_workers(
            ASYNC_WORKER_COUNT,
            PREWARM_WORKER_COUNT,
            upstream_cfg.clone(),
            protector.clone(),
            completed_async.clone(),
            cmd_efd,
        );

        let mut in_flight = InFlightTable::new(DEFAULT_MAX_IN_FLIGHT, DEFAULT_QUERY_TIMEOUT_NS);
        let mut pending_async: HashMap<PendingAsyncKey, Vec<InFlightEntry>> =
            HashMap::with_capacity(64);
        let mut events = [libc::epoll_event { events: 0, u64: 0 }; 64];
        let mut pkt_buf = [0u8; 4096];
        let mut dns_out = [0u8; 4096];
        let mut ip_out = [0u8; 4096];
        let mut qname_buf = [0u8; 256];
        let mut last_sweep_ns = boottime_ns();

        while self.running.load(Ordering::Acquire)
            && self.loop_gen.load(Ordering::Acquire) == my_gen
        {
            let nfds = unsafe {
                libc::epoll_wait(epfd, events.as_mut_ptr(), events.len() as libc::c_int, 250)
            };
            if nfds < 0 {
                let err = io::Error::last_os_error();
                if err.kind() == io::ErrorKind::Interrupted {
                    continue;
                }
                break;
            }

            let now_ns = boottime_ns();

            for ev in &events[..nfds as usize] {
                let token = ev.u64;
                if token == TOKEN_STOP {
                    drain_eventfd(stop_efd);
                    if self.loop_gen.load(Ordering::Acquire) == my_gen {
                        self.running.store(false, Ordering::Release);
                    }
                    break;
                } else if token == TOKEN_CMD {
                    drain_eventfd(cmd_efd);

                    let net_changed = self.network_changed.swap(false, Ordering::AcqRel);
                    let cfg_changed = self.config_changed.swap(false, Ordering::AcqRel);

                    if cfg_changed {
                        cur_cfg = (**self.config.load()).clone();
                        upstream_cfg = cur_cfg.upstream_config();
                        targets = upstream_cfg.resolve_targets();
                    }

                    if net_changed || cfg_changed {
                        cur_net_gen = self.network_gen.load(Ordering::Acquire);
                        // Unregister existing UDP fds from epoll before rebuilding/dropping.
                        if let Some(pool) = udp_pool.take() {
                            for s in pool.sockets() {
                                let _ = epoll_del(epfd, s.raw_fd());
                            }
                        }
                        if upstream_cfg.protocol == UpstreamProtocol::Udp {
                            if let Ok(pool) = UdpUpstreamPool::new(
                                targets[0],
                                DEFAULT_UDP_POOL_SIZE,
                                now_ns,
                                protector.as_ref(),
                            ) {
                                for (i, s) in pool.sockets().iter().enumerate() {
                                    let _ =
                                        epoll_add(epfd, s.raw_fd(), TOKEN_UDP_BASE + i as u64);
                                }
                                udp_pool = Some(pool);
                            }
                        }
                        // Cancel stale in-flight entries so clients retry immediately.
                        let cancelled = in_flight.clear_all();
                        for entry in cancelled {
                            if !entry.is_stale_refresh {
                                send_servfail_to_tun(tun_fd, &entry, &mut dns_out, &mut ip_out);
                            }
                        }
                        for (_, waiters) in pending_async.drain() {
                            for entry in waiters {
                                if !entry.is_stale_refresh {
                                    send_servfail_to_tun(tun_fd, &entry, &mut dns_out, &mut ip_out);
                                }
                            }
                        }
                        // Respawn async DoT/DoH workers with new config/connections + eager warm-up.
                        async_workers.shutdown();
                        async_workers = spawn_async_workers(
                            ASYNC_WORKER_COUNT,
                            PREWARM_WORKER_COUNT,
                            upstream_cfg.clone(),
                            protector.clone(),
                            completed_async.clone(),
                            cmd_efd,
                        );
                    }

                    // Drain completed async DoT/DoH/TCP replies.
                    loop {
                        let item = {
                            let mut q = completed_async.lock().unwrap();
                            q.pop_front()
                        };
                        let Some(res) = item else { break };
                        if res.net_gen != cur_net_gen {
                            continue;
                        }
                        match res.kind {
                            AsyncResultKind::Coalesced(key) => {
                                if let Some(waiters) = pending_async.remove(&key) {
                                    handle_coalesced_async_result(
                                        waiters,
                                        res.reply,
                                        tun_fd,
                                        now_ns,
                                        &self.cache,
                                        &self.analytics,
                                        &mut dns_out,
                                        &mut ip_out,
                                    );
                                }
                            }
                            AsyncResultKind::Direct(entry) => {
                                handle_coalesced_async_result(
                                    vec![entry],
                                    res.reply,
                                    tun_fd,
                                    now_ns,
                                    &self.cache,
                                    &self.analytics,
                                    &mut dns_out,
                                    &mut ip_out,
                                );
                            }
                        }
                    }
                } else if token == TOKEN_TUN {
                    // Drain available TUN packets until EAGAIN.
                    loop {
                        let n = unsafe {
                            libc::read(
                                tun_fd,
                                pkt_buf.as_mut_ptr() as *mut libc::c_void,
                                pkt_buf.len(),
                            )
                        };
                        if n <= 0 {
                            break;
                        }
                        let pkt = &pkt_buf[..n as usize];
                        let pkt_start_ns = boottime_ns();

                        match parse_ip_packet(pkt) {
                            Some(ParsedIpPacket::Tcp(tcp)) => {
                                if cur_cfg.fast_reject_dot_853 && tcp.dst_port == 853 {
                                    if let Some(rst_len) = build_tcp_rst_response(&tcp, &mut ip_out)
                                    {
                                        write_tun(tun_fd, &ip_out[..rst_len]);
                                    }
                                }
                            }
                            Some(ParsedIpPacket::Udp(udp)) if udp.dst_port == 53 => {
                                let Some(parsed_q) = parse_dns_query(udp.payload, &mut qname_buf)
                                else {
                                    continue;
                                };
                                let qname = &qname_buf[..parsed_q.qname_len];

                                // 1. Lock-free RuleDb lookup.
                                let db = self.db.load();
                                let rule_res = db.lookup(qname);
                                if rule_res.blocked {
                                    if let Some(resp_len) = build_blocked_ip_packet(
                                        &udp,
                                        &parsed_q,
                                        cur_cfg.block_mode,
                                        cur_cfg.block_ttl_sec,
                                        &mut ip_out,
                                    ) {
                                        write_tun(tun_fd, &ip_out[..resp_len]);
                                        let lat_us = (boottime_ns()
                                            .saturating_sub(pkt_start_ns)
                                            / 1000)
                                            as u32;
                                        if let Ok(mut st) = self.analytics.lock() {
                                            st.record(
                                                qname,
                                                parsed_q.qtype,
                                                QueryOutcome::Blocked,
                                                rule_res.list_id,
                                                lat_us,
                                                -1,
                                            );
                                        }
                                    }
                                    continue;
                                }

                                // 2. Cache lookup (positive + negative + Serve-Stale).
                                let ckey = CacheKey {
                                    qname_lower: qname,
                                    qtype: parsed_q.qtype,
                                    qclass: parsed_q.qclass,
                                    edns_do: parsed_q.edns_do,
                                    cd: parsed_q.cd,
                                };
                                let cache_hit = if let Ok(mut cache) = self.cache.lock() {
                                    cache.lookup_into(&ckey, parsed_q.txid, pkt_start_ns, &mut dns_out)
                                } else {
                                    CacheHit::Miss
                                };

                                let mut is_stale_refresh = false;
                                match cache_hit {
                                    CacheHit::Fresh { len, is_negative } => {
                                        if let Some(pkt_len) = build_udp_ip_response(
                                            udp.src_ip,
                                            udp.dst_ip,
                                            udp.src_port,
                                            udp.dst_port,
                                            &dns_out[..len],
                                            &mut ip_out,
                                        ) {
                                            write_tun(tun_fd, &ip_out[..pkt_len]);
                                            let lat_us = (boottime_ns()
                                                .saturating_sub(pkt_start_ns)
                                                / 1000)
                                                as u32;
                                            let outcome = if is_negative {
                                                QueryOutcome::NegativeCached
                                            } else {
                                                QueryOutcome::Cached
                                            };
                                            if let Ok(mut st) = self.analytics.lock() {
                                                st.record(
                                                    qname,
                                                    parsed_q.qtype,
                                                    outcome,
                                                    None,
                                                    lat_us,
                                                    -1,
                                                );
                                            }
                                        }
                                        continue;
                                    }
                                    CacheHit::StaleNeedsRefresh { len, is_negative } => {
                                        if let Some(pkt_len) = build_udp_ip_response(
                                            udp.src_ip,
                                            udp.dst_ip,
                                            udp.src_port,
                                            udp.dst_port,
                                            &dns_out[..len],
                                            &mut ip_out,
                                        ) {
                                            write_tun(tun_fd, &ip_out[..pkt_len]);
                                            let lat_us = (boottime_ns()
                                                .saturating_sub(pkt_start_ns)
                                                / 1000)
                                                as u32;
                                            let outcome = if is_negative {
                                                QueryOutcome::NegativeCached
                                            } else {
                                                QueryOutcome::Cached
                                            };
                                            if let Ok(mut st) = self.analytics.lock() {
                                                st.record(
                                                    qname,
                                                    parsed_q.qtype,
                                                    outcome,
                                                    None,
                                                    lat_us,
                                                    -1,
                                                );
                                            }
                                        }
                                        // Continue below to dispatch background refresh.
                                        is_stale_refresh = true;
                                    }
                                    CacheHit::Miss => {}
                                }

                                // 3. Forward to upstream (Plain UDP pool or async DoT/DoH worker).
                                if upstream_cfg.protocol == UpstreamProtocol::Udp {
                                    if let Some(pool) = udp_pool.as_mut() {
                                        if let Some(wire_txid) = in_flight.alloc_txid() {
                                            let qlen = udp.payload.len();
                                            if qlen <= dns_out.len() {
                                                dns_out[..qlen].copy_from_slice(udp.payload);
                                                dns_out[0..2]
                                                    .copy_from_slice(&wire_txid.to_be_bytes());
                                                if let Ok((sidx, sgen, peer)) =
                                                    pool.send_query(&dns_out[..qlen])
                                                {
                                                    let _ = in_flight.register(
                                                        wire_txid,
                                                        sidx,
                                                        sgen,
                                                        peer,
                                                        &udp,
                                                        &parsed_q,
                                                        &qname_buf,
                                                        pkt_start_ns,
                                                        is_stale_refresh,
                                                        -1,
                                                    );
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // Async DoT / DoH worker dispatch with single-flight coalescing.
                                    let q_wire =
                                        udp.payload[12..parsed_q.question_end].to_vec();
                                    let mut qn_arr = [0u8; 256];
                                    qn_arr[..parsed_q.qname_len]
                                        .copy_from_slice(&qname_buf[..parsed_q.qname_len]);
                                    let mut qw_arr = [0u8; 264];
                                    if q_wire.len() <= 264 {
                                        qw_arr[..q_wire.len()].copy_from_slice(&q_wire);
                                        let entry = InFlightEntry {
                                            client_txid: parsed_q.txid,
                                            wire_txid: parsed_q.txid,
                                            socket_idx: 0,
                                            socket_gen: 0,
                                            expected_peer: targets[0],
                                            client_src_ip: udp.src_ip,
                                            client_dst_ip: udp.dst_ip,
                                            client_src_port: udp.src_port,
                                            client_dst_port: udp.dst_port,
                                            qname: qn_arr,
                                            qname_len: parsed_q.qname_len as u8,
                                            question_wire: qw_arr,
                                            question_wire_len: q_wire.len() as u16,
                                            qtype: parsed_q.qtype,
                                            qclass: parsed_q.qclass,
                                            rd: parsed_q.rd,
                                            edns_do: parsed_q.edns_do,
                                            cd: parsed_q.cd,
                                            has_edns: parsed_q.has_edns,
                                            started_ns: pkt_start_ns,
                                            deadline_ns: pkt_start_ns + DEFAULT_QUERY_TIMEOUT_NS,
                                            is_stale_refresh,
                                            uid: -1,
                                            original_query: udp.payload.to_vec(),
                                        };
                                        let pkey = PendingAsyncKey::from_entry(&entry);
                                        if let Some(waiters) = pending_async.get_mut(&pkey) {
                                            if waiters.len() < MAX_WAITERS_PER_KEY {
                                                waiters.push(entry);
                                            }
                                        } else if pending_async.len() < MAX_PENDING_ASYNC_KEYS {
                                            let wire_query = entry.original_query.clone();
                                            pending_async.insert(pkey.clone(), vec![entry]);
                                            if async_workers
                                                .send(AsyncUpstreamJob {
                                                    kind: AsyncJobKind::Coalesced {
                                                        key: pkey.clone(),
                                                        wire_query,
                                                    },
                                                    net_gen: cur_net_gen,
                                                })
                                                .is_err()
                                            {
                                                if let Some(waiters) = pending_async.remove(&pkey) {
                                                    for w in waiters {
                                                        if !w.is_stale_refresh {
                                                            send_servfail_to_tun(
                                                                tun_fd,
                                                                &w,
                                                                &mut dns_out,
                                                                &mut ip_out,
                                                            );
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            // Coalescing map saturated: dispatch direct without losing query
                                            let _ = async_workers.send(AsyncUpstreamJob {
                                                kind: AsyncJobKind::Direct {
                                                    entry,
                                                    force_tcp_fallback: false,
                                                },
                                                net_gen: cur_net_gen,
                                            });
                                        }
                                    }
                                }
                            }
                            _ => {}
                        }
                    }
                } else if token >= TOKEN_UDP_BASE {
                    let sidx = (token - TOKEN_UDP_BASE) as usize;
                    if let Some(pool) = udp_pool.as_ref() {
                        if let Some(psock) = pool.get(sidx) {
                            let sgen = psock.gen;
                            loop {
                                match psock.socket.recv_from(&mut dns_out) {
                                    Ok((n, peer)) => {
                                        let reply = &mut dns_out[..n];
                                        match in_flight.match_reply(reply, peer, sidx, sgen) {
                                            ReplyMatch::Accepted(entry) => {
                                                // If truncated (TC=1), dispatch TCP/53 fallback.
                                                if is_dns_truncated(reply) {
                                                    let _ = async_workers.send(AsyncUpstreamJob {
                                                        kind: AsyncJobKind::Direct {
                                                            entry,
                                                            force_tcp_fallback: true,
                                                        },
                                                        net_gen: cur_net_gen,
                                                    });
                                                    continue;
                                                }

                                                let rnow = boottime_ns();
                                                // Insert into positive/negative cache.
                                                let ckey = CacheKey {
                                                    qname_lower: entry.qname_bytes(),
                                                    qtype: entry.qtype,
                                                    qclass: entry.qclass,
                                                    edns_do: entry.edns_do,
                                                    cd: entry.cd,
                                                };
                                                if let Ok(mut cache) = self.cache.lock() {
                                                    cache.insert(&ckey, reply, rnow);
                                                }

                                                if !entry.is_stale_refresh {
                                                    // Restore client's original TXID.
                                                    reply[0..2].copy_from_slice(
                                                        &entry.client_txid.to_be_bytes(),
                                                    );
                                                    if let Some(pkt_len) = build_udp_ip_response(
                                                        entry.client_src_ip,
                                                        entry.client_dst_ip,
                                                        entry.client_src_port,
                                                        entry.client_dst_port,
                                                        reply,
                                                        &mut ip_out,
                                                    ) {
                                                        write_tun(tun_fd, &ip_out[..pkt_len]);
                                                    }
                                                    let lat_us = (rnow
                                                        .saturating_sub(entry.started_ns)
                                                        / 1000)
                                                        as u32;
                                                    if let Ok(mut st) = self.analytics.lock() {
                                                        st.record(
                                                            entry.qname_bytes(),
                                                            entry.qtype,
                                                            QueryOutcome::Allowed,
                                                            None,
                                                            lat_us,
                                                            entry.uid,
                                                        );
                                                    }
                                                }
                                            }
                                            ReplyMatch::Rejected(_) => {
                                                // Anti-spoofing: silently drop forged packet!
                                            }
                                        }
                                    }
                                    Err(e) if e.kind() == io::ErrorKind::WouldBlock => break,
                                    Err(_) => break,
                                }
                            }
                        }
                    }
                }
            }

            // Periodic timeout reaper & safe UDP socket rotation (every 250 ms).
            if now_ns.saturating_sub(last_sweep_ns) >= 250_000_000 {
                last_sweep_ns = now_ns;
                let timed_out = in_flight.sweep_timeouts(now_ns);
                for entry in timed_out {
                    if !entry.is_stale_refresh {
                        send_servfail_to_tun(tun_fd, &entry, &mut dns_out, &mut ip_out);
                        if let Ok(mut st) = self.analytics.lock() {
                            let lat_us =
                                (now_ns.saturating_sub(entry.started_ns) / 1000) as u32;
                            st.record(
                                entry.qname_bytes(),
                                entry.qtype,
                                QueryOutcome::Error,
                                None,
                                lat_us,
                                entry.uid,
                            );
                        }
                    }
                }

                // Sweep expired single-flight DoT/DoH entries (allow up to 5.5s for 2 attempts).
                if !pending_async.is_empty() {
                    let expired_keys: Vec<PendingAsyncKey> = pending_async
                        .iter()
                        .filter_map(|(k, waiters)| {
                            let oldest_start = waiters
                                .first()
                                .map(|w| w.started_ns)
                                .unwrap_or(now_ns);
                            if now_ns.saturating_sub(oldest_start) > 5_500_000_000 {
                                Some(k.clone())
                            } else {
                                None
                            }
                        })
                        .collect();
                    for k in expired_keys {
                        if let Some(waiters) = pending_async.remove(&k) {
                            for entry in waiters {
                                if !entry.is_stale_refresh {
                                    send_servfail_to_tun(tun_fd, &entry, &mut dns_out, &mut ip_out);
                                    if let Ok(mut st) = self.analytics.lock() {
                                        let lat_us =
                                            (now_ns.saturating_sub(entry.started_ns) / 1000) as u32;
                                        st.record(
                                            entry.qname_bytes(),
                                            entry.qtype,
                                            QueryOutcome::Error,
                                            None,
                                            lat_us,
                                            entry.uid,
                                        );
                                    }
                                }
                            }
                        }
                    }
                }

                if let Some(pool) = udp_pool.as_mut() {
                    if let Some((old_fd, new_fd, idx)) = pool.maybe_rotate(
                        now_ns,
                        protector.as_ref(),
                        |sidx, sgen| in_flight.has_in_flight_for_socket(sidx, sgen),
                    ) {
                        let _ = epoll_del(epfd, old_fd);
                        let _ = epoll_add(epfd, new_fd, TOKEN_UDP_BASE + idx as u64);
                    }
                }
            }
        }

        async_workers.shutdown();
        if let Some(pool) = udp_pool.take() {
            for s in pool.sockets() {
                let _ = epoll_del(epfd, s.raw_fd());
            }
        }
        unsafe { libc::close(epfd) };
        if self.loop_gen.load(Ordering::Acquire) == my_gen {
            self.running.store(false, Ordering::Release);
        }
        0
    }
}

impl Drop for NullgateEngine {
    fn drop(&mut self) {
        let sfd = self.stop_efd.swap(-1, Ordering::AcqRel);
        if sfd >= 0 {
            unsafe { libc::close(sfd) };
        }
        let cfd = self.cmd_efd.swap(-1, Ordering::AcqRel);
        if cfd >= 0 {
            unsafe { libc::close(cfd) };
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
struct PendingAsyncKey {
    qname_lower: Vec<u8>,
    qtype: u16,
    qclass: u16,
    edns_do: bool,
    cd: bool,
}

impl PendingAsyncKey {
    fn from_entry(entry: &InFlightEntry) -> Self {
        Self {
            qname_lower: entry.qname_bytes().to_vec(),
            qtype: entry.qtype,
            qclass: entry.qclass,
            edns_do: entry.edns_do,
            cd: entry.cd,
        }
    }
}

enum AsyncJobKind {
    Coalesced {
        key: PendingAsyncKey,
        wire_query: Vec<u8>,
    },
    Direct {
        entry: InFlightEntry,
        force_tcp_fallback: bool,
    },
}

struct AsyncUpstreamJob {
    kind: AsyncJobKind,
    net_gen: u64,
}

enum AsyncResultKind {
    Coalesced(PendingAsyncKey),
    Direct(InFlightEntry),
}

struct AsyncUpstreamResult {
    kind: AsyncResultKind,
    net_gen: u64,
    reply: Option<Vec<u8>>,
}

struct AsyncWorkerPool {
    tx: Option<mpsc::SyncSender<AsyncUpstreamJob>>,
    cancel_efd: RawFd,
    handles: Vec<std::thread::JoinHandle<()>>,
}

impl AsyncWorkerPool {
    fn send(&self, job: AsyncUpstreamJob) -> Result<(), mpsc::TrySendError<AsyncUpstreamJob>> {
        if let Some(tx) = &self.tx {
            tx.try_send(job)
        } else {
            Err(mpsc::TrySendError::Disconnected(job))
        }
    }

    fn shutdown(&mut self) {
        if self.cancel_efd >= 0 {
            signal_eventfd(self.cancel_efd);
        }
        self.tx.take();
        for h in self.handles.drain(..) {
            let _ = h.join();
        }
        if self.cancel_efd >= 0 {
            unsafe { libc::close(self.cancel_efd) };
            self.cancel_efd = -1;
        }
    }
}

impl Drop for AsyncWorkerPool {
    fn drop(&mut self) {
        self.shutdown();
    }
}

fn spawn_async_workers(
    num_workers: usize,
    prewarm_workers: usize,
    cfg: UpstreamConfig,
    protector: Arc<dyn SocketProtector>,
    completed: Arc<Mutex<VecDeque<AsyncUpstreamResult>>>,
    cmd_efd: RawFd,
) -> AsyncWorkerPool {
    let (tx, rx) = mpsc::sync_channel::<AsyncUpstreamJob>(512);
    let rx = Arc::new(Mutex::new(rx));
    let cancel_efd = create_eventfd().unwrap_or(-1);
    let cancel_opt = (cancel_efd >= 0).then_some(cancel_efd);
    let mut handles = Vec::with_capacity(num_workers);

    for worker_idx in 0..num_workers {
        let rx = rx.clone();
        let cfg = cfg.clone();
        let protector = protector.clone();
        let completed = completed.clone();
        let should_prewarm = worker_idx < prewarm_workers;
        let builder = std::thread::Builder::new()
            .name(format!("nullgate-up-{worker_idx}"))
            .stack_size(256 * 1024);

        let spawn_res = builder.spawn(move || {
            let targets = cfg.resolve_targets();
            let timeout = Duration::from_millis(cfg.timeout_ms.max(500));
            let mut dot = DotClient::new(targets.clone(), cfg.sni.clone(), timeout);
            let mut doh = DohClient::new(targets.clone(), cfg.sni.clone(), &cfg.doh_url, timeout);

            // Eagerly establish TLS 1.3 keep-alive sockets on startup & network handoff so the
            // first cold DNS lookup pays only 1 RTT instead of TCP SYN + TLS handshake + POST.
            if should_prewarm {
                match cfg.protocol {
                    UpstreamProtocol::Doh => {
                        let _ = doh.warm(protector.as_ref(), cancel_opt);
                    }
                    UpstreamProtocol::Dot => {
                        let _ = dot.warm(protector.as_ref(), cancel_opt);
                    }
                    UpstreamProtocol::Udp => {}
                }
            }

            loop {
                let job = {
                    let guard = rx.lock().unwrap();
                    guard.recv()
                };
                let Ok(job) = job else { break };

                let (result_kind, reply) = match job.kind {
                    AsyncJobKind::Coalesced { key, wire_query } => {
                        let rep = match cfg.protocol {
                            UpstreamProtocol::Dot => dot
                                .exchange_cancellable(&wire_query, protector.as_ref(), cancel_opt)
                                .ok(),
                            UpstreamProtocol::Doh => doh
                                .exchange_cancellable(&wire_query, protector.as_ref(), cancel_opt)
                                .ok(),
                            UpstreamProtocol::Udp => exchange_tcp_dns(
                                targets[0],
                                &wire_query,
                                timeout,
                                protector.as_ref(),
                            )
                            .ok(),
                        };
                        (AsyncResultKind::Coalesced(key), rep)
                    }
                    AsyncJobKind::Direct {
                        entry,
                        force_tcp_fallback,
                    } => {
                        let rep = if force_tcp_fallback {
                            let peer = SocketAddr::new(entry.expected_peer.ip(), 53);
                            exchange_tcp_dns(peer, &entry.original_query, timeout, protector.as_ref())
                                .ok()
                        } else {
                            match cfg.protocol {
                                UpstreamProtocol::Dot => dot
                                    .exchange_cancellable(
                                        &entry.original_query,
                                        protector.as_ref(),
                                        cancel_opt,
                                    )
                                    .ok(),
                                UpstreamProtocol::Doh => doh
                                    .exchange_cancellable(
                                        &entry.original_query,
                                        protector.as_ref(),
                                        cancel_opt,
                                    )
                                    .ok(),
                                UpstreamProtocol::Udp => exchange_tcp_dns(
                                    targets[0],
                                    &entry.original_query,
                                    timeout,
                                    protector.as_ref(),
                                )
                                .ok(),
                            }
                        };
                        (AsyncResultKind::Direct(entry), rep)
                    }
                };

                {
                    let mut q = completed.lock().unwrap();
                    q.push_back(AsyncUpstreamResult {
                        kind: result_kind,
                        net_gen: job.net_gen,
                        reply,
                    });
                }
                signal_eventfd(cmd_efd);
            }
        });
        if let Ok(handle) = spawn_res {
            handles.push(handle);
        }
    }

    AsyncWorkerPool {
        tx: Some(tx),
        cancel_efd,
        handles,
    }
}

fn handle_coalesced_async_result(
    waiters: Vec<InFlightEntry>,
    reply: Option<Vec<u8>>,
    tun_fd: RawFd,
    now_ns: u64,
    cache: &Mutex<DnsCache>,
    analytics: &Mutex<AnalyticsStore>,
    dns_out: &mut [u8],
    ip_out: &mut [u8],
) {
    let Some(first) = waiters.first() else {
        return;
    };

    if let Some(mut reply) = reply {
        if validate_dns_reply(
            &reply,
            first.client_txid,
            first.question_wire_bytes(),
            first.qtype,
            first.qclass,
        ) {
            let ckey = CacheKey {
                qname_lower: first.qname_bytes(),
                qtype: first.qtype,
                qclass: first.qclass,
                edns_do: first.edns_do,
                cd: first.cd,
            };
            if let Ok(mut c) = cache.lock() {
                c.insert(&ckey, &reply, now_ns);
            }
            for entry in waiters {
                if !entry.is_stale_refresh {
                    reply[0..2].copy_from_slice(&entry.client_txid.to_be_bytes());
                    if let Some(pkt_len) = build_udp_ip_response(
                        entry.client_src_ip,
                        entry.client_dst_ip,
                        entry.client_src_port,
                        entry.client_dst_port,
                        &reply,
                        ip_out,
                    ) {
                        write_tun(tun_fd, &ip_out[..pkt_len]);
                    }
                    let lat_us = (now_ns.saturating_sub(entry.started_ns) / 1000) as u32;
                    if let Ok(mut st) = analytics.lock() {
                        st.record(
                            entry.qname_bytes(),
                            entry.qtype,
                            QueryOutcome::Allowed,
                            None,
                            lat_us,
                            entry.uid,
                        );
                    }
                }
            }
            return;
        }
    }

    for entry in waiters {
        if !entry.is_stale_refresh {
            send_servfail_to_tun(tun_fd, &entry, dns_out, ip_out);
            let lat_us = (now_ns.saturating_sub(entry.started_ns) / 1000) as u32;
            if let Ok(mut st) = analytics.lock() {
                st.record(
                    entry.qname_bytes(),
                    entry.qtype,
                    QueryOutcome::Error,
                    None,
                    lat_us,
                    entry.uid,
                );
            }
        }
    }
}

fn send_servfail_to_tun(
    tun_fd: RawFd,
    entry: &InFlightEntry,
    dns_out: &mut [u8],
    ip_out: &mut [u8],
) {
    if let Some(dns_len) = build_servfail_dns_response(
        entry.client_txid,
        entry.question_wire_bytes(),
        entry.rd,
        entry.has_edns,
        dns_out,
    ) {
        if let Some(pkt_len) = build_udp_ip_response(
            entry.client_src_ip,
            entry.client_dst_ip,
            entry.client_src_port,
            entry.client_dst_port,
            &dns_out[..dns_len],
            ip_out,
        ) {
            write_tun(tun_fd, &ip_out[..pkt_len]);
        }
    }
}

#[inline]
fn write_tun(tun_fd: RawFd, pkt: &[u8]) {
    let _ = unsafe { libc::write(tun_fd, pkt.as_ptr() as *const libc::c_void, pkt.len()) };
}

fn create_eventfd() -> io::Result<RawFd> {
    let fd = unsafe { libc::eventfd(0, libc::EFD_NONBLOCK | libc::EFD_CLOEXEC) };
    if fd < 0 {
        Err(io::Error::last_os_error())
    } else {
        Ok(fd)
    }
}

fn signal_eventfd(fd: RawFd) {
    if fd >= 0 {
        let one: u64 = 1;
        let _ = unsafe { libc::write(fd, &one as *const u64 as *const libc::c_void, 8) };
    }
}

fn drain_eventfd(fd: RawFd) {
    if fd >= 0 {
        let mut val: u64 = 0;
        let _ = unsafe { libc::read(fd, &mut val as *mut u64 as *mut libc::c_void, 8) };
    }
}

fn epoll_add(epfd: RawFd, fd: RawFd, token: u64) -> io::Result<()> {
    let mut ev = libc::epoll_event {
        events: libc::EPOLLIN as u32,
        u64: token,
    };
    let rc = unsafe { libc::epoll_ctl(epfd, libc::EPOLL_CTL_ADD, fd, &mut ev) };
    if rc < 0 {
        Err(io::Error::last_os_error())
    } else {
        Ok(())
    }
}

fn epoll_del(epfd: RawFd, fd: RawFd) -> io::Result<()> {
    let rc = unsafe { libc::epoll_ctl(epfd, libc::EPOLL_CTL_DEL, fd, std::ptr::null_mut()) };
    if rc < 0 {
        Err(io::Error::last_os_error())
    } else {
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    struct TestNoopProtector;
    impl SocketProtector for TestNoopProtector {
        fn protect_fd(&self, _fd: i32) -> bool {
            true
        }
    }

    #[test]
    fn test_warm_loop_restart_clears_stale_config_flags_and_advances_generation() {
        let engine = Arc::new(
            NullgateEngine::new(RuleDb::empty(), EngineConfig::default()).expect("engine"),
        );
        // Simulate a config update right before a warm TUN restart
        engine.update_config(EngineConfig::default());
        assert!(engine.config_changed.load(Ordering::Acquire));

        let mut fds = [0i32; 2];
        assert_eq!(
            unsafe { libc::socketpair(libc::AF_UNIX, libc::SOCK_DGRAM, 0, fds.as_mut_ptr()) },
            0
        );

        let eng_clone = engine.clone();
        let tun_fd = fds[0];
        let handle = std::thread::spawn(move || {
            eng_clone.run_vpn_loop(tun_fd, Arc::new(TestNoopProtector))
        });

        std::thread::sleep(std::time::Duration::from_millis(40));
        assert!(engine.running.load(Ordering::Acquire));
        assert_eq!(engine.loop_gen.load(Ordering::Acquire), 1);
        assert!(!engine.config_changed.load(Ordering::Acquire));

        engine.stop_vpn_loop();
        assert_eq!(handle.join().unwrap(), 0);
        assert!(!engine.running.load(Ordering::Acquire));

        // Second generation on the same engine handle must start cleanly too
        let eng_clone2 = engine.clone();
        let handle2 = std::thread::spawn(move || {
            eng_clone2.run_vpn_loop(tun_fd, Arc::new(TestNoopProtector))
        });
        std::thread::sleep(std::time::Duration::from_millis(40));
        assert!(engine.running.load(Ordering::Acquire));
        assert_eq!(engine.loop_gen.load(Ordering::Acquire), 2);
        engine.stop_vpn_loop();
        assert_eq!(handle2.join().unwrap(), 0);

        unsafe {
            libc::close(fds[0]);
            libc::close(fds[1]);
        }
    }
}

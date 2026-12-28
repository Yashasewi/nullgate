//! Apples-to-apples Nullgate benchmark binary vs DNSNet Rust (`head_to_head`).
//!
//! Supported flags:
//! - `--rss-only`        : Cold RSS loading all 3 lists + allow overrides into `OwnedRuleDb`.
//! - `--mmap-rss-only`   : Cold RSS loading pre-compiled `.ngdb` via `MappedRuleDb` + warm RSS.
//! - `--udp-port <PORT>` : Use external mock UDP DNS responder on `127.0.0.1:<PORT>`.
//! - `--udp-only`        : Run ONLY the 2,000-query uncached UDP loopback bench (for `strace -c`).
//! - `--udp-cached-only` : Run ONLY the 2,000-query cached UDP loopback bench (for `strace -c`).
//!
//! Environment overrides:
//! - `NULLGATE_TEST_DATA_DIR`  : Directory containing filter list fixtures (default: `./test-data`).
//! - `NULLGATE_BENCH_DATA_DIR` : Directory containing query & override traces (default: `./bench-data`).

use nullgate_core::analytics::{read_process_hwm_kib, read_process_rss_kib, AnalyticsStore, QueryOutcome};
use nullgate_core::cache::{boottime_ns, CacheConfig, CacheHit, CacheKey, DnsCache};
use nullgate_core::mmap_db::{write_ngdb_atomic, MappedRuleDb, RuleDb};
use nullgate_core::packet::{
    build_blocked_ip_packet, build_udp_ip_response, parse_dns_query, parse_ip_packet, BlockMode,
    ParsedIpPacket, DNS_CLASS_IN, DNS_TYPE_A,
};
use nullgate_core::proxy::{InFlightTable, ReplyMatch};
use nullgate_core::rules::{compile_spec, CompileSpec, ListSpec, OwnedRuleDb, RuleAction};
use nullgate_core::upstream::{SocketProtector, UdpUpstreamPool, DEFAULT_UDP_POOL_SIZE};
use std::collections::HashSet;
use std::fs;
use std::net::{IpAddr, Ipv4Addr, SocketAddr, UdpSocket};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant};

const DEFAULT_TEST_DATA_DIR: &str = "./test-data";
const DEFAULT_BENCH_DATA_DIR: &str = "./bench-data";
const DEFAULT_NGDB_PATH: &str = "/tmp/nullgate_bench_full.ngdb";

fn test_data_dir() -> String {
    std::env::var("NULLGATE_TEST_DATA_DIR").unwrap_or_else(|_| DEFAULT_TEST_DATA_DIR.to_string())
}

fn bench_data_dir() -> String {
    std::env::var("NULLGATE_BENCH_DATA_DIR").unwrap_or_else(|_| DEFAULT_BENCH_DATA_DIR.to_string())
}

struct CountingProtector {
    calls: AtomicU64,
}

impl CountingProtector {
    fn new() -> Self {
        Self {
            calls: AtomicU64::new(0),
        }
    }
    fn count(&self) -> u64 {
        self.calls.load(Ordering::Relaxed)
    }
}

impl SocketProtector for CountingProtector {
    fn protect_fd(&self, _fd: i32) -> bool {
        self.calls.fetch_add(1, Ordering::Relaxed);
        true
    }
}

fn full_compile_spec() -> CompileSpec {
    let test_dir = test_data_dir();
    let bench_dir = bench_data_dir();
    CompileSpec {
        lists: vec![
            ListSpec {
                id: 0,
                name: "OISD Big".into(),
                path: format!("{test_dir}/oisd_big_abp.txt"),
                action: RuleAction::Deny,
            },
            ListSpec {
                id: 1,
                name: "HaGeZi Ultimate".into(),
                path: format!("{test_dir}/hagezi_ultimate_wildcard.txt"),
                action: RuleAction::Deny,
            },
            ListSpec {
                id: 2,
                name: "StevenBlack Hosts".into(),
                path: format!("{test_dir}/stevenblack_hosts.txt"),
                action: RuleAction::Deny,
            },
            ListSpec {
                id: 3,
                name: "Allow Overrides".into(),
                path: format!("{bench_dir}/allow_overrides.txt"),
                action: RuleAction::Allow,
            },
        ],
        custom_rules: vec![],
    }
}

fn single_list_spec(id: u16, name: &str, filename: &str) -> CompileSpec {
    let test_dir = test_data_dir();
    CompileSpec {
        lists: vec![ListSpec {
            id,
            name: name.into(),
            path: format!("{test_dir}/{filename}"),
            action: RuleAction::Deny,
        }],
        custom_rules: vec![],
    }
}

fn median(vals: &mut [f64]) -> f64 {
    vals.sort_by(|a, b| a.partial_cmp(b).unwrap());
    vals[vals.len() / 2]
}

fn load_lines(path: &str) -> Vec<String> {
    fs::read_to_string(path)
        .unwrap_or_else(|e| panic!("failed to read {path}: {e}"))
        .lines()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect()
}

fn build_dns_a_query(txid: u16, domain: &str) -> Vec<u8> {
    let mut pkt = Vec::with_capacity(64);
    pkt.extend_from_slice(&txid.to_be_bytes());
    pkt.extend_from_slice(&0x0100u16.to_be_bytes());
    pkt.extend_from_slice(&1u16.to_be_bytes());
    pkt.extend_from_slice(&0u16.to_be_bytes());
    pkt.extend_from_slice(&0u16.to_be_bytes());
    pkt.extend_from_slice(&0u16.to_be_bytes());
    for label in domain.trim_end_matches('.').split('.') {
        pkt.push(label.len() as u8);
        pkt.extend_from_slice(label.as_bytes());
    }
    pkt.push(0);
    pkt.extend_from_slice(&DNS_TYPE_A.to_be_bytes());
    pkt.extend_from_slice(&DNS_CLASS_IN.to_be_bytes());
    pkt
}

fn build_client_ipv4_dns_pkt(txid: u16, domain: &str) -> Vec<u8> {
    let dns = build_dns_a_query(txid, domain);
    let mut out = [0u8; 512];
    let len = build_udp_ip_response(
        IpAddr::V4(Ipv4Addr::new(10, 111, 222, 2)),
        IpAddr::V4(Ipv4Addr::new(10, 111, 222, 1)),
        53,
        51234,
        &dns,
        &mut out,
    )
    .unwrap();
    out[..len].to_vec()
}

fn spawn_internal_mock_dns() -> (u16, std::thread::JoinHandle<()>) {
    let sock = UdpSocket::bind("127.0.0.1:0").unwrap();
    let port = sock.local_addr().unwrap().port();
    sock.set_read_timeout(Some(Duration::from_millis(500))).unwrap();
    let handle = std::thread::spawn(move || {
        let ans: [u8; 16] = [
            0xC0, 0x0C, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x01, 0x2C, 0x00, 0x04, 93, 184, 216,
            34,
        ];
        let mut buf = [0u8; 2048];
        let mut idle = 0u32;
        loop {
            match sock.recv_from(&mut buf) {
                Ok((n, peer)) if n >= 12 => {
                    idle = 0;
                    buf[2] = 0x81;
                    buf[3] = 0x80;
                    buf[6] = 0x00;
                    buf[7] = 0x01;
                    buf[n..n + 16].copy_from_slice(&ans);
                    let _ = sock.send_to(&buf[..n + 16], peer);
                }
                _ => {
                    idle += 1;
                    if idle >= 6 {
                        break;
                    }
                }
            }
        }
    });
    (port, handle)
}

fn run_udp_bench(port: u16, cached: bool) {
    let queries = load_lines(&format!("{}/udp_allowed_2k.txt", bench_data_dir()));
    let peer: SocketAddr = format!("127.0.0.1:{port}").parse().unwrap();
    let protector = CountingProtector::new();
    let mut pool = UdpUpstreamPool::new(peer, DEFAULT_UDP_POOL_SIZE, boottime_ns(), &protector)
        .expect("failed to open UDP pool");
    let mut in_flight = InFlightTable::new(1024, 3_000_000_000);
    let mut cache = DnsCache::new(CacheConfig {
        enabled: cached,
        capacity: 4096,
        ..CacheConfig::default()
    });

    // Pre-build raw IPv4+UDP DNS query packets (matches apples-to-apples packet work).
    let pkts: Vec<Vec<u8>> = queries
        .iter()
        .enumerate()
        .map(|(i, d)| build_client_ipv4_dns_pkt((i as u16).wrapping_add(1), d))
        .collect();

    let mut qname_buf = [0u8; 256];
    let mut send_buf = [0u8; 512];
    let mut recv_buf = [0u8; 2048];
    let mut ip_out = [0u8; 2048];
    let mut responses = 0usize;
    let mut cache_hits = 0usize;
    let mut upstream_sent = 0usize;

    let start = Instant::now();
    for pkt in &pkts {
        let Some(ParsedIpPacket::Udp(udp)) = parse_ip_packet(pkt) else {
            continue;
        };
        let Some(parsed_q) = parse_dns_query(udp.payload, &mut qname_buf) else {
            continue;
        };
        let qname = &qname_buf[..parsed_q.qname_len];
        let now_ns = boottime_ns();
        let ckey = CacheKey {
            qname_lower: qname,
            qtype: parsed_q.qtype,
            qclass: parsed_q.qclass,
            edns_do: parsed_q.edns_do,
            cd: parsed_q.cd,
        };

        if cached {
            if let CacheHit::Fresh { len, .. } | CacheHit::StaleNeedsRefresh { len, .. } =
                cache.lookup_into(&ckey, parsed_q.txid, now_ns, &mut recv_buf)
            {
                let _ = build_udp_ip_response(
                    udp.src_ip,
                    udp.dst_ip,
                    udp.src_port,
                    udp.dst_port,
                    &recv_buf[..len],
                    &mut ip_out,
                );
                cache_hits += 1;
                responses += 1;
                continue;
            }
        }

        let wire_txid = in_flight.alloc_txid().unwrap();
        let qlen = udp.payload.len();
        send_buf[..qlen].copy_from_slice(udp.payload);
        send_buf[0..2].copy_from_slice(&wire_txid.to_be_bytes());
        let (sidx, sgen, s_peer) = pool.send_query(&send_buf[..qlen]).unwrap();
        in_flight
            .register(
                wire_txid,
                sidx,
                sgen,
                s_peer,
                &udp,
                &parsed_q,
                &qname_buf,
                now_ns,
                false,
                -1,
            )
            .unwrap();
        upstream_sent += 1;

        // Poll the selected pooled socket until validated reply arrives.
        let sock = &pool.get(sidx).unwrap().socket;
        let mut pfd = libc::pollfd {
            fd: std::os::fd::AsRawFd::as_raw_fd(sock),
            events: libc::POLLIN,
            revents: 0,
        };
        loop {
            let prc = unsafe { libc::poll(&mut pfd, 1, 2000) };
            if prc <= 0 {
                break;
            }
            if let Ok((n, from_peer)) = sock.recv_from(&mut recv_buf) {
                if let ReplyMatch::Accepted(entry) =
                    in_flight.match_reply(&recv_buf[..n], from_peer, sidx, sgen)
                {
                    if cached {
                        cache.insert(&ckey, &recv_buf[..n], boottime_ns());
                    }
                    recv_buf[0..2].copy_from_slice(&entry.client_txid.to_be_bytes());
                    let _ = build_udp_ip_response(
                        entry.client_src_ip,
                        entry.client_dst_ip,
                        entry.client_src_port,
                        entry.client_dst_port,
                        &recv_buf[..n],
                        &mut ip_out,
                    );
                    responses += 1;
                    break;
                }
            }
        }
    }

    let elapsed_ms = start.elapsed().as_secs_f64() * 1000.0;
    let us_per_q = (elapsed_ms * 1000.0) / (responses.max(1) as f64);
    let qps = (responses as f64) / (elapsed_ms / 1000.0);
    let label = if cached {
        "udp_loopback_2k_cached"
    } else {
        "udp_loopback_2k"
    };
    println!(
        "BENCH {label}: ms={elapsed_ms:.2} us_per_query={us_per_q:.2} qps={qps:.0} responses={responses} cache_hits={cache_hits} upstream_sent={upstream_sent} protect_fd_calls={}",
        protector.count()
    );
}

fn ensure_ngdb(path: &str) -> (PathBuf, u64, f64, usize) {
    let pb = PathBuf::from(path);
    let spec = full_compile_spec();
    let t0 = Instant::now();
    let db = compile_spec(&spec).expect("compile_spec failed");
    let bytes = write_ngdb_atomic(&db, &pb).expect("write_ngdb_atomic failed");
    let ms = t0.elapsed().as_secs_f64() * 1000.0;
    (pb, bytes, ms, db.entry_count())
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let mut rss_only = false;
    let mut mmap_rss_only = false;
    let mut udp_only = false;
    let mut udp_cached_only = false;
    let mut udp_port: Option<u16> = None;
    let mut ngdb_path = DEFAULT_NGDB_PATH.to_string();

    let mut i = 1;
    while i < args.len() {
        match args[i].as_str() {
            "--rss-only" => rss_only = true,
            "--mmap-rss-only" => mmap_rss_only = true,
            "--udp-only" => udp_only = true,
            "--udp-cached-only" => udp_cached_only = true,
            "--udp-port" => {
                i += 1;
                if i < args.len() {
                    udp_port = args[i].parse().ok();
                }
            }
            "--ngdb" => {
                i += 1;
                if i < args.len() {
                    ngdb_path = args[i].clone();
                }
            }
            _ => {}
        }
        i += 1;
    }

    if rss_only {
        let rss_before = read_process_rss_kib();
        let t0 = Instant::now();
        let db = compile_spec(&full_compile_spec()).expect("compile failed");
        let load_ms = t0.elapsed().as_secs_f64() * 1000.0;
        let rss_after = read_process_rss_kib();
        let hwm = read_process_hwm_kib();
        println!(
            "COLD_RSS nullgate_owned: load_ms={load_ms:.2} entries={} heap_kib={} rss_before_kib={rss_before} rss_after_kib={rss_after} hwm_kib={hwm}",
            db.entry_count(),
            db.heap_bytes() / 1024
        );
        return;
    }

    if mmap_rss_only {
        if !PathBuf::from(&ngdb_path).exists() {
            let _ = ensure_ngdb(&ngdb_path);
        }
        let rss_before = read_process_rss_kib();
        let t0 = Instant::now();
        let db = MappedRuleDb::open(&ngdb_path).expect("mmap open failed");
        let open_ms = t0.elapsed().as_secs_f64() * 1000.0;
        let rss_cold = read_process_rss_kib();
        let hwm_cold = read_process_hwm_kib();

        // Touch realistic queries to also report warm mmap RSS.
        let queries = load_lines(&format!("{}/queries_100k.txt", bench_data_dir()));
        let t1 = Instant::now();
        let mut blocked = 0usize;
        for q in &queries {
            if db.lookup(q.as_bytes()).blocked {
                blocked += 1;
            }
        }
        let warm_ms = t1.elapsed().as_secs_f64() * 1000.0;
        let rss_warm = read_process_rss_kib();
        let hwm_warm = read_process_hwm_kib();

        println!(
            "COLD_RSS nullgate_mmap: open_ms={open_ms:.3} entries={} file_kib={} rss_before_kib={rss_before} rss_after_open_kib={rss_cold} hwm_open_kib={hwm_cold} warm_100k_ms={warm_ms:.2} blocked={blocked} rss_warm_kib={rss_warm} hwm_warm_kib={hwm_warm}",
            db.entry_count(),
            db.file_bytes() / 1024
        );
        return;
    }

    if udp_only || udp_cached_only {
        let (port, _bg) = match udp_port {
            Some(p) => (p, None),
            None => {
                let (p, h) = spawn_internal_mock_dns();
                (p, Some(h))
            }
        };
        run_udp_bench(port, udp_cached_only);
        return;
    }

    println!("=== Nullgate Rust Core Benchmark (release) ===");

    // 1. Individual & combined parallel list loads (median of 5).
    for (label, spec) in [
        ("load_oisd", single_list_spec(0, "OISD Big", "oisd_big_abp.txt")),
        (
            "load_hagezi",
            single_list_spec(1, "HaGeZi Ultimate", "hagezi_ultimate_wildcard.txt"),
        ),
        (
            "load_stevenblack",
            single_list_spec(2, "StevenBlack Hosts", "stevenblack_hosts.txt"),
        ),
        ("load_all_3_plus_allow", full_compile_spec()),
    ] {
        let mut times = Vec::with_capacity(5);
        let mut entries = 0usize;
        for _ in 0..5 {
            let t0 = Instant::now();
            let db = compile_spec(&spec).unwrap();
            times.push(t0.elapsed().as_secs_f64() * 1000.0);
            entries = db.entry_count();
        }
        let med = median(&mut times);
        println!("BENCH {label}: median_ms={med:.2} entries={entries}");
    }

    // 2. Compile `.ngdb` + zero-copy `mmap` open time.
    let (ngdb_file, ngdb_bytes, compile_write_ms, ngdb_entries) = ensure_ngdb(&ngdb_path);
    let mut open_times = Vec::with_capacity(5);
    for _ in 0..5 {
        let t0 = Instant::now();
        let m = MappedRuleDb::open(&ngdb_file).unwrap();
        open_times.push(t0.elapsed().as_secs_f64() * 1000.0);
        assert_eq!(m.entry_count(), ngdb_entries);
    }
    println!(
        "BENCH ngdb_compile_and_mmap: compile_write_ms={compile_write_ms:.2} mmap_open_median_ms={:.3} entries={ngdb_entries} file_kib={}",
        median(&mut open_times),
        ngdb_bytes / 1024
    );

    // 3. In-memory OwnedRuleDb RSS delta.
    let rss_before = read_process_rss_kib();
    let owned_db: OwnedRuleDb = compile_spec(&full_compile_spec()).unwrap();
    let rss_after = read_process_rss_kib();
    let hwm = read_process_hwm_kib();
    println!(
        "BENCH rss_full_db_owned: entries={} heap_kib={} rss_before_kib={rss_before} rss_after_kib={rss_after} delta_kib={} hwm_kib={hwm}",
        owned_db.entry_count(),
        owned_db.heap_bytes() / 1024,
        rss_after.saturating_sub(rss_before)
    );

    // 4. 100k lookup benchmark (both Owned and Mapped).
    let queries_100k = load_lines(&format!("{}/queries_100k.txt", bench_data_dir()));
    let mapped_db = MappedRuleDb::open(&ngdb_file).unwrap();

    for (label, db) in [
        ("lookup_100k_owned", RuleDb::Owned(owned_db)),
        ("lookup_100k_mmap", RuleDb::Mapped(mapped_db)),
    ] {
        // Warmup
        let mut warmup_blocked = 0usize;
        for q in &queries_100k {
            if db.is_blocked(q.as_bytes()) {
                warmup_blocked += 1;
            }
        }
        let mut times = Vec::with_capacity(7);
        let mut blocked = 0usize;
        for _ in 0..7 {
            let t0 = Instant::now();
            let mut b = 0usize;
            for q in &queries_100k {
                if db.is_blocked(q.as_bytes()) {
                    b += 1;
                }
            }
            times.push(t0.elapsed().as_secs_f64() * 1000.0);
            blocked = b;
        }
        let med = median(&mut times);
        let ns_per_op = (med * 1_000_000.0) / (queries_100k.len() as f64);
        let mops = (queries_100k.len() as f64) / (med * 1000.0);
        println!(
            "BENCH {label}: median_ms={med:.3} ns_per_op={ns_per_op:.1} mops={mops:.2} blocked={blocked} (warmup={warmup_blocked})"
        );
    }

    // 5. Blocked packet synthesis 10k (NullIp + NoDataSoa, full IPv4+UDP+DNS parse+build+checksum).
    let mapped_for_pkt = MappedRuleDb::open(&ngdb_file).unwrap();
    let blocked_10k: Vec<Vec<u8>> = queries_100k
        .iter()
        .filter(|q| mapped_for_pkt.lookup(q.as_bytes()).blocked)
        .take(10_000)
        .enumerate()
        .map(|(i, q)| build_client_ipv4_dns_pkt((i as u16).wrapping_add(1), q))
        .collect();

    for (label, mode) in [
        ("blocked_pkt_10k_null_ip", BlockMode::NullIp),
        ("blocked_pkt_10k_nodata_soa", BlockMode::NoDataSoa),
    ] {
        let mut out = [0u8; 512];
        let mut qname_buf = [0u8; 256];
        let mut times = Vec::with_capacity(7);
        let mut total_bytes = 0usize;
        let mut responses = 0usize;

        for _ in 0..7 {
            let t0 = Instant::now();
            let mut tb = 0usize;
            let mut rc = 0usize;
            for pkt in &blocked_10k {
                if let Some(ParsedIpPacket::Udp(udp)) = parse_ip_packet(pkt) {
                    if let Some(pq) = parse_dns_query(udp.payload, &mut qname_buf) {
                        if let Some(n) =
                            build_blocked_ip_packet(&udp, &pq, mode, 120, &mut out)
                        {
                            tb += n;
                            rc += 1;
                        }
                    }
                }
            }
            times.push(t0.elapsed().as_secs_f64() * 1000.0);
            total_bytes = tb;
            responses = rc;
        }
        let med = median(&mut times);
        let ns_per_pkt = (med * 1_000_000.0) / (responses.max(1) as f64);
        let kpps = (responses as f64) / med;
        println!(
            "BENCH {label}: median_ms={med:.3} ns_per_pkt={ns_per_pkt:.1} kpps={kpps:.1} responses={responses} bytes={total_bytes}"
        );
    }

    // 6. 50,000 Zipf mobile workload with 4-way positive/negative cache + analytics ring!
    let zipf_50k = load_lines(&format!("{}/mobile_zipf_50k.txt", bench_data_dir()));
    let mut cache = DnsCache::new(CacheConfig::default());
    let mut analytics = AnalyticsStore::new(4096);
    let mut unique_seen = HashSet::with_capacity(8192);
    let mut cache_out = [0u8; 512];
    let mut blocked_cnt = 0usize;
    let mut cache_hits = 0usize;
    let mut upstream_sent = 0usize;
    let base_ns = boottime_ns();

    let t_zipf = Instant::now();
    for (idx, dom) in zipf_50k.iter().enumerate() {
        let now_ns = base_ns + (idx as u64) * 100_000; // 100us simulated spacing
        let res = mapped_for_pkt.lookup(dom.as_bytes());
        if res.blocked {
            blocked_cnt += 1;
            analytics.record_at(1_735_390_000_000, dom.as_bytes(), DNS_TYPE_A, QueryOutcome::Blocked, res.list_id, 1, -1);
            continue;
        }
        let ckey = CacheKey {
            qname_lower: dom.as_bytes(),
            qtype: DNS_TYPE_A,
            qclass: DNS_CLASS_IN,
            edns_do: false,
            cd: false,
        };
        match cache.lookup_into(&ckey, (idx as u16).wrapping_add(1), now_ns, &mut cache_out) {
            CacheHit::Fresh { .. } | CacheHit::StaleNeedsRefresh { .. } => {
                cache_hits += 1;
                analytics.record_at(1_735_390_000_000, dom.as_bytes(), DNS_TYPE_A, QueryOutcome::Cached, None, 2, -1);
            }
            CacheHit::Miss => {
                upstream_sent += 1;
                // Simulate upstream A reply (TTL=300s) being cached.
                let mut reply = build_dns_a_query((idx as u16).wrapping_add(1), dom);
                reply[2] = 0x81;
                reply[3] = 0x80;
                reply[6] = 0x00;
                reply[7] = 0x01;
                reply.extend_from_slice(&[
                    0xC0, 0x0C, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x01, 0x2C, 0x00, 0x04, 93,
                    184, 216, 34,
                ]);
                cache.insert(&ckey, &reply, now_ns);
                analytics.record_at(1_735_390_000_000, dom.as_bytes(), DNS_TYPE_A, QueryOutcome::Allowed, None, 25_000, -1);
            }
        }
        unique_seen.insert(dom.as_str());
    }
    let zipf_ms = t_zipf.elapsed().as_secs_f64() * 1000.0;
    let non_blocked = zipf_50k.len() - blocked_cnt;
    let hit_pct = (cache_hits as f64) * 100.0 / (non_blocked.max(1) as f64);
    println!(
        "BENCH mobile_zipf_50k: ms={zipf_ms:.3} blocked={blocked_cnt} cache_hits={cache_hits} cache_hit_pct={hit_pct:.2}% upstream_sent={upstream_sent} unique_allowed={} total_logged={}",
        unique_seen.len(),
        analytics.total_queries()
    );

    // 7. UDP loopback 2k (uncached AND cached against shared mock_dns_server).
    let (port, _bg) = match udp_port {
        Some(p) => (p, None),
        None => {
            let (p, h) = spawn_internal_mock_dns();
            (p, Some(h))
        }
    };
    run_udp_bench(port, false);
    run_udp_bench(port, true);
}

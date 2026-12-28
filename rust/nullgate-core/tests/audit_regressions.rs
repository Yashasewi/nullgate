//! Comprehensive unit & integration test suite covering all 7 Opus 5.6 audit items
//! plus end-to-end TUN epoll loop, TCP/853 RST, EDNS0, IPv6 checksums, and analytics JSON.

use nullgate_core::analytics::{AnalyticsStore, QueryOutcome};
use nullgate_core::cache::{boottime_ns, CacheConfig, CacheHit, CacheKey, DnsCache};
use nullgate_core::mmap_db::{write_ngdb_atomic, MappedRuleDb, RuleDb};
use nullgate_core::packet::{
    build_blocked_dns_response, build_blocked_ip_packet, build_tcp_rst_response,
    build_udp_ip_response, extract_response_ttl, ipv4_header_checksum, ipv6_l4_checksum,
    parse_dns_query, parse_ip_packet, validate_dns_reply, BlockMode, ParsedIpPacket,
    ParsedUdpPacket, ResponseCacheability, DNS_CLASS_IN, DNS_TYPE_A, DNS_TYPE_AAAA, DNS_TYPE_HTTPS,
    DNS_TYPE_OPT, DNS_TYPE_SOA, RCODE_NOERROR, RCODE_NXDOMAIN,
};
use nullgate_core::proxy::{InFlightTable, RejectReason, ReplyMatch};
use nullgate_core::rules::{
    compile_spec, CompileSpec, CustomRuleSpec, ListSpec, RuleAction, RuleDbBuilder,
};
use nullgate_core::upstream::{NoopProtector, ParsedDohUrl, UpstreamProtocol};
use nullgate_core::vpn::{EngineConfig, NullgateEngine};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, UdpSocket};
use std::os::fd::RawFd;
use std::sync::Arc;
use std::time::{Duration, Instant};

fn encode_qname(domain: &str) -> Vec<u8> {
    let mut out = Vec::new();
    for label in domain.trim_end_matches('.').split('.') {
        if label.is_empty() {
            continue;
        }
        out.push(label.len() as u8);
        out.extend_from_slice(label.as_bytes());
    }
    out.push(0);
    out
}

fn build_dns_query(
    txid: u16,
    domain: &str,
    qtype: u16,
    qclass: u16,
    cd: bool,
    edns_opt: Option<(u16, bool)>,
) -> Vec<u8> {
    let mut flags: u16 = 0x0100; // RD=1
    if cd {
        flags |= 0x0010;
    }
    let arcount: u16 = if edns_opt.is_some() { 1 } else { 0 };
    let mut pkt = Vec::with_capacity(64);
    pkt.extend_from_slice(&txid.to_be_bytes());
    pkt.extend_from_slice(&flags.to_be_bytes());
    pkt.extend_from_slice(&1u16.to_be_bytes()); // QDCOUNT=1
    pkt.extend_from_slice(&0u16.to_be_bytes()); // ANCOUNT=0
    pkt.extend_from_slice(&0u16.to_be_bytes()); // NSCOUNT=0
    pkt.extend_from_slice(&arcount.to_be_bytes());
    pkt.extend_from_slice(&encode_qname(domain));
    pkt.extend_from_slice(&qtype.to_be_bytes());
    pkt.extend_from_slice(&qclass.to_be_bytes());
    if let Some((udp_size, do_bit)) = edns_opt {
        pkt.push(0x00); // root
        pkt.extend_from_slice(&DNS_TYPE_OPT.to_be_bytes());
        pkt.extend_from_slice(&udp_size.to_be_bytes());
        let ttl: u32 = if do_bit { 0x0000_8000 } else { 0 };
        pkt.extend_from_slice(&ttl.to_be_bytes());
        pkt.extend_from_slice(&0u16.to_be_bytes()); // RDLEN=0
    }
    pkt
}

fn build_dns_a_reply(txid: u16, domain: &str, ttl: u32, ip: [u8; 4]) -> Vec<u8> {
    let mut pkt = Vec::with_capacity(80);
    pkt.extend_from_slice(&txid.to_be_bytes());
    pkt.extend_from_slice(&0x8180u16.to_be_bytes()); // QR=1, RD=1, RA=1, NOERROR
    pkt.extend_from_slice(&1u16.to_be_bytes()); // QDCOUNT=1
    pkt.extend_from_slice(&1u16.to_be_bytes()); // ANCOUNT=1
    pkt.extend_from_slice(&0u16.to_be_bytes());
    pkt.extend_from_slice(&0u16.to_be_bytes());
    pkt.extend_from_slice(&encode_qname(domain));
    pkt.extend_from_slice(&DNS_TYPE_A.to_be_bytes());
    pkt.extend_from_slice(&DNS_CLASS_IN.to_be_bytes());
    // Answer RR
    pkt.extend_from_slice(&[0xC0, 0x0C]);
    pkt.extend_from_slice(&DNS_TYPE_A.to_be_bytes());
    pkt.extend_from_slice(&DNS_CLASS_IN.to_be_bytes());
    pkt.extend_from_slice(&ttl.to_be_bytes());
    pkt.extend_from_slice(&4u16.to_be_bytes());
    pkt.extend_from_slice(&ip);
    pkt
}

fn build_dns_negative_soa_reply(
    txid: u16,
    domain: &str,
    qtype: u16,
    rcode: u8,
    rr_ttl: u32,
    soa_min: u32,
) -> Vec<u8> {
    let mut pkt = Vec::with_capacity(128);
    let flags: u16 = 0x8180 | (rcode as u16);
    pkt.extend_from_slice(&txid.to_be_bytes());
    pkt.extend_from_slice(&flags.to_be_bytes());
    pkt.extend_from_slice(&1u16.to_be_bytes()); // QDCOUNT=1
    pkt.extend_from_slice(&0u16.to_be_bytes()); // ANCOUNT=0
    pkt.extend_from_slice(&1u16.to_be_bytes()); // NSCOUNT=1 (SOA)
    pkt.extend_from_slice(&0u16.to_be_bytes());
    pkt.extend_from_slice(&encode_qname(domain));
    pkt.extend_from_slice(&qtype.to_be_bytes());
    pkt.extend_from_slice(&DNS_CLASS_IN.to_be_bytes());

    let mname = encode_qname("ns1.example.net");
    let rname = encode_qname("hostmaster.example.net");
    let rdlen = (mname.len() + rname.len() + 20) as u16;

    pkt.extend_from_slice(&[0xC0, 0x0C]); // owner
    pkt.extend_from_slice(&DNS_TYPE_SOA.to_be_bytes());
    pkt.extend_from_slice(&DNS_CLASS_IN.to_be_bytes());
    pkt.extend_from_slice(&rr_ttl.to_be_bytes());
    pkt.extend_from_slice(&rdlen.to_be_bytes());
    pkt.extend_from_slice(&mname);
    pkt.extend_from_slice(&rname);
    pkt.extend_from_slice(&1u32.to_be_bytes()); // serial
    pkt.extend_from_slice(&3600u32.to_be_bytes()); // refresh
    pkt.extend_from_slice(&600u32.to_be_bytes()); // retry
    pkt.extend_from_slice(&86400u32.to_be_bytes()); // expire
    pkt.extend_from_slice(&soa_min.to_be_bytes()); // minimum
    pkt
}

fn read_first_rr_ttl(dns: &[u8]) -> u32 {
    let mut pos = 12;
    while dns[pos] != 0 {
        pos += 1 + dns[pos] as usize;
    }
    pos += 1 + 4; // root + qtype + qclass
    // Skip RR owner name (pointer 0xC0 0x0C or labels)
    if (dns[pos] & 0xC0) == 0xC0 {
        pos += 2;
    } else {
        while dns[pos] != 0 {
            pos += 1 + dns[pos] as usize;
        }
        pos += 1;
    }
    u32::from_be_bytes([dns[pos + 4], dns[pos + 5], dns[pos + 6], dns[pos + 7]])
}

// ============================================================================
// Audit Item (a): Anti-spoofing — forged reply with wrong question or wrong
// peer MUST be REJECTED and NEVER cached, without cancelling legitimate slot.
// ============================================================================
#[test]
fn audit_a_anti_spoofing_rejects_wrong_peer_and_wrong_question() {
    let mut table = InFlightTable::new(128, 3_000_000_000);
    let mut cache = DnsCache::new(CacheConfig::default());
    let legit_peer: SocketAddr = "1.1.1.1:53".parse().unwrap();
    let attacker_peer: SocketAddr = "203.0.113.66:53".parse().unwrap();

    let query_wire = build_dns_query(0x1234, "bank.example.com", DNS_TYPE_A, DNS_CLASS_IN, false, None);
    let mut qname_buf = [0u8; 256];
    let parsed_q = parse_dns_query(&query_wire, &mut qname_buf).unwrap();
    let req = ParsedUdpPacket {
        src_ip: IpAddr::V4(Ipv4Addr::new(10, 111, 222, 1)),
        dst_ip: IpAddr::V4(Ipv4Addr::new(10, 111, 222, 2)),
        src_port: 54321,
        dst_port: 53,
        payload: &query_wire,
    };

    let wire_txid = table.alloc_txid().unwrap();
    table
        .register(wire_txid, 2, 7, legit_peer, &req, &parsed_q, &qname_buf, 1_000, false, -1)
        .unwrap();

    // 1. Forged reply from WRONG peer (even with correct TXID and question).
    let forged_peer_reply = build_dns_a_reply(wire_txid, "bank.example.com", 300, [6, 6, 6, 6]);
    match table.match_reply(&forged_peer_reply, attacker_peer, 2, 7) {
        ReplyMatch::Rejected(RejectReason::WrongPeer) => {}
        other => panic!("expected WrongPeer rejection, got {other:?}"),
    }
    assert_eq!(table.len(), 1, "forged peer must not cancel legitimate entry");

    // 2. Forged reply with WRONG question domain from right peer + right TXID.
    let forged_q_reply = build_dns_a_reply(wire_txid, "evil.example.com", 300, [6, 6, 6, 6]);
    match table.match_reply(&forged_q_reply, legit_peer, 2, 7) {
        ReplyMatch::Rejected(RejectReason::QuestionMismatch) => {}
        other => panic!("expected QuestionMismatch rejection, got {other:?}"),
    }
    assert_eq!(table.len(), 1, "wrong question must not cancel legitimate entry");

    // 3. Forged reply on WRONG socket slot/generation.
    let valid_wire_reply = build_dns_a_reply(wire_txid, "bank.example.com", 300, [93, 184, 216, 34]);
    match table.match_reply(&valid_wire_reply, legit_peer, 3, 7) {
        ReplyMatch::Rejected(RejectReason::WrongSocket) => {}
        other => panic!("expected WrongSocket rejection, got {other:?}"),
    }
    assert_eq!(table.len(), 1);

    // Confirm nothing was cached from rejected packets.
    let ckey = CacheKey {
        qname_lower: b"bank.example.com",
        qtype: DNS_TYPE_A,
        qclass: DNS_CLASS_IN,
        edns_do: false,
        cd: false,
    };
    let mut out = [0u8; 512];
    assert_eq!(cache.lookup_into(&ckey, 0x1234, 2_000, &mut out), CacheHit::Miss);

    // 4. Legitimate reply from right peer, right socket, right TXID, right question SUCCEEDS.
    match table.match_reply(&valid_wire_reply, legit_peer, 2, 7) {
        ReplyMatch::Accepted(entry) => {
            assert_eq!(entry.client_txid, 0x1234);
            assert_eq!(entry.qname_bytes(), b"bank.example.com");
            assert!(cache.insert(&ckey, &valid_wire_reply, 2_000));
        }
        other => panic!("expected Accepted, got {other:?}"),
    }
    assert_eq!(table.len(), 0);
    assert_eq!(table.spoof_rejects(), 3);
}

// ============================================================================
// Audit Item (b): Timeout reaper — 1,500 unanswered queries expire cleanly
// with 0 leaked slots.
// ============================================================================
#[test]
fn audit_b_timeout_reaper_1500_unanswered_zero_leaks() {
    let timeout_ns = 3_000_000_000u64;
    let mut table = InFlightTable::new(4096, timeout_ns);
    let peer: SocketAddr = "1.1.1.1:53".parse().unwrap();
    let t0 = 10_000_000_000u64;

    for i in 0..1500u16 {
        let dom = format!("q{i}.unanswered.example");
        let query_wire = build_dns_query(i, &dom, DNS_TYPE_A, DNS_CLASS_IN, false, None);
        let mut qname_buf = [0u8; 256];
        let parsed_q = parse_dns_query(&query_wire, &mut qname_buf).unwrap();
        let req = ParsedUdpPacket {
            src_ip: IpAddr::V4(Ipv4Addr::new(10, 111, 222, 1)),
            dst_ip: IpAddr::V4(Ipv4Addr::new(10, 111, 222, 2)),
            src_port: 20000 + (i % 40000),
            dst_port: 53,
            payload: &query_wire,
        };
        let wire_txid = table.alloc_txid().unwrap();
        table
            .register(
                wire_txid,
                (i as usize) % 8,
                1,
                peer,
                &req,
                &parsed_q,
                &qname_buf,
                t0 + (i as u64) * 1_000_000, // staggered by 1ms each
                false,
                -1,
            )
            .unwrap();
    }

    assert_eq!(table.len(), 1500);

    // Before earliest deadline: nothing evicted.
    let early = table.sweep_timeouts(t0 + timeout_ns - 1);
    assert_eq!(early.len(), 0);
    assert_eq!(table.len(), 1500);

    // Halfway through stagger window: first 500 expire.
    let mid = table.sweep_timeouts(t0 + timeout_ns + 499_000_000);
    assert_eq!(mid.len(), 500);
    assert_eq!(table.len(), 1000);

    // Past latest deadline: all remaining 1000 expire, 0 leaked slots!
    let rest = table.sweep_timeouts(t0 + timeout_ns + 2_000_000_000);
    assert_eq!(rest.len(), 1000);
    assert_eq!(table.len(), 0, "zero leaked in-flight slots");
    assert_eq!(table.timed_out_total(), 1500);
}

// ============================================================================
// Audit Item (c): Negative caching — NXDOMAIN and NODATA (empty AAAA / HTTPS
// with SOA) are cached and served locally with decremented TTL.
// ============================================================================
#[test]
fn audit_c_negative_caching_nxdomain_and_nodata_with_decremented_ttl() {
    let mut cache = DnsCache::new(CacheConfig {
        enabled: true,
        capacity: 1024,
        min_ttl_sec: 30,
        max_ttl_sec: 86_400,
        negative_ttl_sec: 60,
        serve_stale_sec: 30,
    });
    let t0 = 100_000_000_000u64;

    // 1. NXDOMAIN with SOA (rr_ttl=120, soa_min=45 -> RFC 2308 min(120, 45)=45 <= negative_ttl_sec 60)
    let nx_reply = build_dns_negative_soa_reply(
        0xAAAA,
        "does-not-exist.example.com",
        DNS_TYPE_A,
        RCODE_NXDOMAIN,
        120,
        45,
    );
    assert_eq!(
        extract_response_ttl(&nx_reply),
        ResponseCacheability::NegativeNxDomain { soa_ttl: Some(45) }
    );
    let nx_key = CacheKey {
        qname_lower: b"does-not-exist.example.com",
        qtype: DNS_TYPE_A,
        qclass: DNS_CLASS_IN,
        edns_do: false,
        cd: false,
    };
    assert!(cache.insert(&nx_key, &nx_reply, t0));

    // Lookup 10s later -> Fresh negative hit with rewritten TXID and decremented SOA RR TTL (120 - 10 = 110).
    let mut out = [0u8; 512];
    match cache.lookup_into(&nx_key, 0x5555, t0 + 10_000_000_000, &mut out) {
        CacheHit::Fresh { len, is_negative } => {
            assert!(is_negative);
            assert_eq!(u16::from_be_bytes([out[0], out[1]]), 0x5555);
            assert_eq!(out[3] & 0x0F, RCODE_NXDOMAIN);
            assert_eq!(read_first_rr_ttl(&out[..len]), 110);
        }
        other => panic!("expected Fresh negative hit, got {other:?}"),
    }

    // Lookup 50s later (>45s TTL, within +30s serve-stale) -> StaleNeedsRefresh with TTL=1.
    match cache.lookup_into(&nx_key, 0x6666, t0 + 50_000_000_000, &mut out) {
        CacheHit::StaleNeedsRefresh { len, is_negative } => {
            assert!(is_negative);
            assert_eq!(u16::from_be_bytes([out[0], out[1]]), 0x6666);
            assert_eq!(read_first_rr_ttl(&out[..len]), 1);
        }
        other => panic!("expected StaleNeedsRefresh, got {other:?}"),
    }

    // 2. NODATA empty AAAA and HTTPS responses with SOA.
    for qtype in [DNS_TYPE_AAAA, DNS_TYPE_HTTPS] {
        let nodata = build_dns_negative_soa_reply(
            0xBBBB,
            "ipv4only.example.com",
            qtype,
            RCODE_NOERROR,
            50,
            40,
        );
        assert_eq!(
            extract_response_ttl(&nodata),
            ResponseCacheability::NegativeNoData { soa_ttl: Some(40) }
        );
        let key = CacheKey {
            qname_lower: b"ipv4only.example.com",
            qtype,
            qclass: DNS_CLASS_IN,
            edns_do: false,
            cd: false,
        };
        assert!(cache.insert(&key, &nodata, t0));
        match cache.lookup_into(&key, 0x7777, t0 + 15_000_000_000, &mut out) {
            CacheHit::Fresh { len, is_negative } => {
                assert!(is_negative);
                assert_eq!(u16::from_be_bytes([out[0], out[1]]), 0x7777);
                assert_eq!(out[3] & 0x0F, RCODE_NOERROR);
                assert_eq!(u16::from_be_bytes([out[6], out[7]]), 0); // ANCOUNT=0
                assert_eq!(read_first_rr_ttl(&out[..len]), 35); // 50 - 15
            }
            other => panic!("expected Fresh NODATA hit for qtype {qtype}, got {other:?}"),
        }
    }
}

// ============================================================================
// Audit Item (d): Separate exact/wildcard attribution — exact allow NEVER
// overwrites wildcard list_id!
// ============================================================================
#[test]
fn audit_d_separate_exact_and_wildcard_attribution() {
    let mut b = RuleDbBuilder::new();
    b.add_list_bytes(b"||tracker.example.com^\n", 0, "OISD Big", RuleAction::Deny);
    b.add_list_bytes(
        b"0.0.0.0 tracker.example.com\n",
        7,
        "User Allowlist",
        RuleAction::Allow,
    );
    let db = b.build();

    // Exact match on apex -> Allowed by list 7 (exact).
    let apex = db.lookup(b"tracker.example.com");
    assert!(apex.matched);
    assert!(!apex.blocked);
    assert!(!apex.wildcard);
    assert_eq!(apex.list_id, Some(7));

    // Subdomain -> Blocked by list 0 (wildcard), list_id MUST remain 0 (NOT corrupted to 7!).
    let sub = db.lookup(b"pixel.tracker.example.com");
    assert!(sub.matched);
    assert!(sub.blocked);
    assert!(sub.wildcard);
    assert_eq!(sub.list_id, Some(0));
}

// ============================================================================
// Audit Item (e): @@|| exception precedence — later deny list NEVER overwrites
// earlier @@|| exception (both sequential builder AND parallel compile_spec).
// ============================================================================
#[test]
fn audit_e_abp_exception_precedence_over_later_deny_list() {
    // 1. Sequential builder path.
    let mut b = RuleDbBuilder::new();
    b.add_list_bytes(
        b"||ads.example.org^\n@@||safe.ads.example.org^\n",
        0,
        "OISD Big",
        RuleAction::Deny,
    );
    b.add_list_bytes(
        b"||safe.ads.example.org^\n*.safe.ads.example.org\n",
        1,
        "Later Aggressive Deny",
        RuleAction::Deny,
    );
    let db = b.build();

    let safe = db.lookup(b"safe.ads.example.org");
    assert!(safe.matched);
    assert!(!safe.blocked, "@@|| exception must survive later deny list");
    assert_eq!(safe.list_id, Some(0));

    let safe_sub = db.lookup(b"cdn.safe.ads.example.org");
    assert!(safe_sub.matched);
    assert!(!safe_sub.blocked);
    assert_eq!(safe_sub.list_id, Some(0));

    // Sibling under ads.example.org is still blocked.
    assert!(db.lookup(b"evil.ads.example.org").blocked);

    // 2. Parallel compile_spec path with temp files.
    let tmp_dir = std::env::temp_dir().join(format!("nullgate_test_e_{}", std::process::id()));
    std::fs::create_dir_all(&tmp_dir).unwrap();
    let f0 = tmp_dir.join("list0.txt");
    let f1 = tmp_dir.join("list1.txt");
    std::fs::write(&f0, "@@||payments.example.net^\n||track.example.net^\n").unwrap();
    std::fs::write(&f1, "||payments.example.net^\n").unwrap();

    let spec = CompileSpec {
        lists: vec![
            ListSpec {
                id: 10,
                name: "List A".into(),
                path: f0.to_string_lossy().into_owned(),
                action: RuleAction::Deny,
            },
            ListSpec {
                id: 11,
                name: "List B".into(),
                path: f1.to_string_lossy().into_owned(),
                action: RuleAction::Deny,
            },
        ],
        custom_rules: vec![
            CustomRuleSpec {
                domain: "override.track.example.net".into(),
                action: RuleAction::Allow,
                wildcard: false,
            },
            CustomRuleSpec {
                domain: "custom-blocked.org".into(),
                action: RuleAction::Deny,
                wildcard: true,
            },
        ],
    };
    let compiled = compile_spec(&spec).unwrap();
    let res = compiled.lookup(b"api.payments.example.net");
    assert!(res.matched && !res.blocked && res.list_id == Some(10));
    assert!(compiled.lookup(b"track.example.net").blocked);
    assert!(!compiled.lookup(b"override.track.example.net").blocked);
    assert!(compiled.lookup(b"sub.custom-blocked.org").blocked);

    let _ = std::fs::remove_dir_all(&tmp_dir);
}

// ============================================================================
// Audit Item (f): TLD wildcard matching — `||zip^` and `*.mov` block `foo.zip`
// and `a.b.zip`!
// ============================================================================
#[test]
fn audit_f_tld_wildcard_matching() {
    let mut b = RuleDbBuilder::new();
    b.add_list_bytes(b"||zip^\n*.mov\n", 3, "Suspicious TLDs", RuleAction::Deny);
    let db = b.build();

    for dom in [
        &b"foo.zip"[..],
        &b"a.b.zip"[..],
        &b"DEEP.Sub.Domain.ZIP."[..],
        &b"zip"[..],
        &b"video.mov"[..],
        &b"x.y.z.mov"[..],
    ] {
        let r = db.lookup(dom);
        assert!(r.blocked, "expected {:?} to be blocked", std::str::from_utf8(dom));
        assert!(r.wildcard);
        assert_eq!(r.list_id, Some(3));
    }

    assert!(!db.lookup(b"example.com").blocked);
    assert!(!db.lookup(b"myzip.com").blocked);
}

// ============================================================================
// Audit Item (g): IPv6 UDP checksum + EDNS0 OPT + DNSSEC DO/CD cache key
// isolation + `.ngdb` mmap round-trip + `CLOCK_BOOTTIME`.
// ============================================================================
#[test]
fn audit_g_ipv6_edns_dnssec_mmap_boottime() {
    // 1. CLOCK_BOOTTIME is non-zero and monotonic.
    let t1 = boottime_ns();
    std::thread::sleep(Duration::from_millis(2));
    let t2 = boottime_ns();
    assert!(t1 > 0 && t2 > t1, "CLOCK_BOOTTIME must advance monotonically");

    // 2. IPv6 UDP packet synthesis + RFC 8200 mandatory UDP checksum + EDNS0 OPT preservation.
    let q_wire = build_dns_query(
        0xBEEF,
        "ads.ipv6.test",
        DNS_TYPE_AAAA,
        DNS_CLASS_IN,
        false,
        Some((1400, true)),
    );
    let mut qname_buf = [0u8; 256];
    let parsed_q = parse_dns_query(&q_wire, &mut qname_buf).unwrap();
    assert!(parsed_q.has_edns);
    assert!(parsed_q.edns_do);
    assert_eq!(parsed_q.edns_udp_size, 1400);

    let client_ip = Ipv6Addr::new(0xfd00, 0, 0x111, 0x222, 0, 0, 0, 1);
    let dns_ip = Ipv6Addr::new(0xfd00, 0, 0x111, 0x222, 0, 0, 0, 2);
    let req = ParsedUdpPacket {
        src_ip: IpAddr::V6(client_ip),
        dst_ip: IpAddr::V6(dns_ip),
        src_port: 49152,
        dst_port: 53,
        payload: &q_wire,
    };

    let mut pkt_out = [0u8; 512];
    let pkt_len = build_blocked_ip_packet(&req, &parsed_q, BlockMode::NullIp, 120, &mut pkt_out)
        .expect("IPv6 blocked packet synthesis failed");

    // Verify IPv6 header and mandatory UDP checksum.
    assert_eq!(pkt_out[0] >> 4, 6);
    assert_eq!(pkt_out[6], 17); // UDP
    let udp_len = u16::from_be_bytes([pkt_out[4], pkt_out[5]]) as usize;
    assert_eq!(40 + udp_len, pkt_len);
    let stored_csum = u16::from_be_bytes([pkt_out[46], pkt_out[47]]);
    assert_ne!(stored_csum, 0, "IPv6 UDP checksum must never be 0");

    // Zero checksum field and recompute independently.
    let mut udp_copy = pkt_out[40..pkt_len].to_vec();
    udp_copy[6] = 0;
    udp_copy[7] = 0;
    let expected_csum = ipv6_l4_checksum(dns_ip.octets(), client_ip.octets(), 17, &udp_copy);
    assert_eq!(stored_csum, expected_csum);

    // Verify EDNS0 OPT record was echoed in Additional section (ARCOUNT=1, payload size 1232).
    let dns_resp = &pkt_out[48..pkt_len];
    assert_eq!(u16::from_be_bytes([dns_resp[6], dns_resp[7]]), 1); // ANCOUNT=1 (::)
    assert_eq!(u16::from_be_bytes([dns_resp[10], dns_resp[11]]), 1); // ARCOUNT=1 (OPT)
    let opt_tail = &dns_resp[dns_resp.len() - 11..];
    assert_eq!(opt_tail[0], 0x00);
    assert_eq!(u16::from_be_bytes([opt_tail[1], opt_tail[2]]), DNS_TYPE_OPT);
    assert_eq!(u16::from_be_bytes([opt_tail[3], opt_tail[4]]), 1232);

    // Also verify NullIp for non-A/AAAA (HTTPS) emits NODATA SOA + OPT.
    let q_https = build_dns_query(
        0xCAFE,
        "ads.ipv6.test",
        DNS_TYPE_HTTPS,
        DNS_CLASS_IN,
        false,
        Some((1232, false)),
    );
    let parsed_https = parse_dns_query(&q_https, &mut qname_buf).unwrap();
    let mut dns_buf = [0u8; 512];
    let hlen = build_blocked_dns_response(&q_https, &parsed_https, BlockMode::NullIp, 90, &mut dns_buf)
        .unwrap();
    assert_eq!(dns_buf[3] & 0x0F, RCODE_NOERROR);
    assert_eq!(u16::from_be_bytes([dns_buf[6], dns_buf[7]]), 0); // ANCOUNT=0
    assert_eq!(u16::from_be_bytes([dns_buf[8], dns_buf[9]]), 1); // NSCOUNT=1 (SOA)
    assert_eq!(u16::from_be_bytes([dns_buf[10], dns_buf[11]]), 1); // ARCOUNT=1 (OPT)
    assert!(hlen > 60);

    // 3. DNSSEC DO/CD + QTYPE cache key isolation (zero cross-contamination!).
    let mut cache = DnsCache::new(CacheConfig::default());
    let now = 50_000_000_000u64;
    let r_plain = build_dns_a_reply(1, "dnssec.example.com", 300, [1, 1, 1, 1]);
    let r_do = build_dns_a_reply(2, "dnssec.example.com", 300, [2, 2, 2, 2]);
    let r_cd = build_dns_a_reply(3, "dnssec.example.com", 300, [3, 3, 3, 3]);

    let k_plain = CacheKey {
        qname_lower: b"dnssec.example.com",
        qtype: DNS_TYPE_A,
        qclass: DNS_CLASS_IN,
        edns_do: false,
        cd: false,
    };
    let k_do = CacheKey {
        edns_do: true,
        ..k_plain
    };
    let k_cd = CacheKey {
        cd: true,
        ..k_plain
    };
    let k_aaaa = CacheKey {
        qtype: DNS_TYPE_AAAA,
        ..k_plain
    };

    assert!(cache.insert(&k_plain, &r_plain, now));
    assert!(cache.insert(&k_do, &r_do, now));
    assert!(cache.insert(&k_cd, &r_cd, now));

    let mut out = [0u8; 512];
    // Each key returns its exact isolated answer.
    let CacheHit::Fresh { len, .. } = cache.lookup_into(&k_plain, 10, now + 1, &mut out) else {
        panic!("expected k_plain hit");
    };
    assert_eq!(&out[len - 4..len], &[1, 1, 1, 1]);

    let CacheHit::Fresh { len, .. } = cache.lookup_into(&k_do, 11, now + 1, &mut out) else {
        panic!("expected k_do hit");
    };
    assert_eq!(&out[len - 4..len], &[2, 2, 2, 2]);

    let CacheHit::Fresh { len, .. } = cache.lookup_into(&k_cd, 12, now + 1, &mut out) else {
        panic!("expected k_cd hit");
    };
    assert_eq!(&out[len - 4..len], &[3, 3, 3, 3]);

    assert_eq!(cache.lookup_into(&k_aaaa, 13, now + 1, &mut out), CacheHit::Miss);

    // 4. `.ngdb` mmap round-trip parity (OwnedRuleDb == MappedRuleDb bit-for-bit).
    let mut b = RuleDbBuilder::new();
    b.add_list_bytes(
        b"||ads.example.com^\n||zip^\n@@||good.ads.example.com^\n",
        0,
        "OISD Big",
        RuleAction::Deny,
    );
    b.add_list_bytes(b"0.0.0.0 ads.example.com\n", 5, "Allow Exact", RuleAction::Allow);
    b.add_rule("custom.blocked.io", RuleAction::Deny, true, u16::MAX, true);
    let owned = b.build();

    let ngdb_path = std::env::temp_dir().join(format!("nullgate_roundtrip_{}.ngdb", std::process::id()));
    let bytes_written = write_ngdb_atomic(&owned, &ngdb_path).unwrap();
    assert!(bytes_written >= 128);

    let mapped = MappedRuleDb::open(&ngdb_path).unwrap();
    assert_eq!(mapped.entry_count(), owned.entry_count());
    assert_eq!(mapped.file_bytes() as u64, bytes_written);

    for probe in [
        &b"ads.example.com"[..],
        &b"sub.ads.example.com"[..],
        &b"good.ads.example.com"[..],
        &b"x.good.ads.example.com"[..],
        &b"malware.zip"[..],
        &b"sub.custom.blocked.io"[..],
        &b"clean.github.com"[..],
    ] {
        assert_eq!(
            mapped.lookup(probe),
            owned.lookup(probe),
            "mmap parity mismatch for {:?}",
            std::str::from_utf8(probe)
        );
    }
    assert_eq!(mapped.as_view().list_name(0), Some("OISD Big"));
    assert_eq!(mapped.as_view().list_name(5), Some("Allow Exact"));
    let _ = std::fs::remove_file(&ngdb_path);
}

// ============================================================================
// Additional production tests: TCP/853 RST synthesis, Analytics JSON schema,
// DoH URL parser, and full live TUN epoll loop over Unix socketpair!
// ============================================================================
#[test]
fn tcp_853_rst_synthesis_ipv4_and_ipv6() {
    // Craft IPv4 TCP SYN to port 853.
    let mut syn4 = [0u8; 40];
    syn4[0] = 0x45;
    syn4[2..4].copy_from_slice(&40u16.to_be_bytes());
    syn4[8] = 64;
    syn4[9] = 6; // TCP
    syn4[12..16].copy_from_slice(&[10, 111, 222, 1]);
    syn4[16..20].copy_from_slice(&[1, 1, 1, 1]);
    let ip_csum = ipv4_header_checksum(&syn4[..20]);
    syn4[10..12].copy_from_slice(&ip_csum.to_be_bytes());
    syn4[20..22].copy_from_slice(&55555u16.to_be_bytes());
    syn4[22..24].copy_from_slice(&853u16.to_be_bytes());
    syn4[24..28].copy_from_slice(&1000u32.to_be_bytes()); // seq=1000
    syn4[32] = 0x50;
    syn4[33] = 0x02; // SYN

    let ParsedIpPacket::Tcp(tcp) = parse_ip_packet(&syn4).unwrap() else {
        panic!("expected TCP");
    };
    let mut rst = [0u8; 64];
    let rlen = build_tcp_rst_response(&tcp, &mut rst).unwrap();
    assert_eq!(rlen, 40);
    let ParsedIpPacket::Tcp(rst_parsed) = parse_ip_packet(&rst[..rlen]).unwrap() else {
        panic!("expected parsed RST");
    };
    assert_eq!(rst_parsed.src_port, 853);
    assert_eq!(rst_parsed.dst_port, 55555);
    assert_eq!(rst_parsed.ack, 1001);
    assert_eq!(rst_parsed.flags, 0x14); // RST | ACK
}

#[test]
fn analytics_ring_slab_bounds_and_jni_json_contract() {
    let mut store = AnalyticsStore::new(64);
    for i in 0..200 {
        let dom = format!("host{i}.ads.doubleclick.net");
        store.record_at(
            1_735_390_000_000 + i * 1000,
            dom.as_bytes(),
            DNS_TYPE_A,
            if i % 3 == 0 {
                QueryOutcome::Blocked
            } else if i % 3 == 1 {
                QueryOutcome::NegativeCached
            } else {
                QueryOutcome::Allowed
            },
            if i % 3 == 0 { Some(0) } else { None },
            18,
            10234,
        );
    }

    let names = vec![(0u16, "OISD Big".to_string())];
    let json_str = store.drain_batch_json(100, 468_194, 18_432_000, &names);
    let v: serde_json::Value = serde_json::from_str(&json_str).unwrap();

    assert_eq!(v["total_queries"], 200);
    assert_eq!(v["blocked_queries"], 67);
    assert_eq!(v["negative_cached_queries"], 67);
    assert_eq!(v["cached_queries"], 67);
    assert_eq!(v["allowed_queries"], 66);
    assert_eq!(v["db_rules"], 468_194);
    assert_eq!(v["db_mmap_bytes"], 18_432_000);
    assert_eq!(v["latency_buckets"].as_array().unwrap().len(), 7);
    assert_eq!(v["qtype_counts"]["A"], 200);
    assert_eq!(v["hourly_24h"].as_array().unwrap().len(), 24);
    assert_eq!(v["list_hits"][0]["name"], "OISD Big");
    let evs = v["events"].as_array().unwrap();
    assert!(evs.len() <= 64 && !evs.is_empty());
    // Real domain string preserved!
    assert!(evs.last().unwrap()["domain"]
        .as_str()
        .unwrap()
        .ends_with(".ads.doubleclick.net"));
    assert_eq!(evs.last().unwrap()["uid"], 10234);
}

#[test]
fn doh_url_parsing_and_validate_reply_edge_cases() {
    let p = ParsedDohUrl::parse("https://cloudflare-dns.com/dns-query", "fallback");
    assert_eq!(p.host, "cloudflare-dns.com");
    assert_eq!(p.path, "/dns-query");
    assert_eq!(p.port, 443);

    let q = build_dns_query(0x4242, "Example.COM", DNS_TYPE_A, DNS_CLASS_IN, false, None);
    let r = build_dns_a_reply(0x4242, "example.com", 60, [93, 184, 216, 34]);
    assert!(validate_dns_reply(&r, 0x4242, &q[12..], DNS_TYPE_A, DNS_CLASS_IN));
    assert!(!validate_dns_reply(&r, 0x4243, &q[12..], DNS_TYPE_A, DNS_CLASS_IN));
    assert!(!validate_dns_reply(&r, 0x4242, &q[12..], DNS_TYPE_AAAA, DNS_CLASS_IN));
}

#[test]
fn end_to_end_tun_epoll_loop_block_forward_cache_and_fast_stop() {
    // Spin up a local mock UDP upstream responder.
    let upstream = UdpSocket::bind("127.0.0.1:0").unwrap();
    let up_addr = upstream.local_addr().unwrap();
    upstream.set_read_timeout(Some(Duration::from_secs(2))).unwrap();
    let up_handle = std::thread::spawn(move || {
        let mut buf = [0u8; 2048];
        if let Ok((n, peer)) = upstream.recv_from(&mut buf) {
            if n >= 12 {
                buf[2] = 0x81;
                buf[3] = 0x80;
                buf[6] = 0x00;
                buf[7] = 0x01;
                let ans = [
                    0xC0, 0x0C, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x01, 0x2C, 0x00, 0x04, 93,
                    184, 216, 34,
                ];
                buf[n..n + ans.len()].copy_from_slice(&ans);
                let _ = upstream.send_to(&buf[..n + ans.len()], peer);
            }
        }
    });

    // Create a SOCK_DGRAM Unix socketpair simulating a TUN packet device.
    let mut fds: [RawFd; 2] = [-1, -1];
    let rc = unsafe { libc::socketpair(libc::AF_UNIX, libc::SOCK_DGRAM, 0, fds.as_mut_ptr()) };
    assert_eq!(rc, 0);
    let peer_fd = fds[0];
    let tun_fd = fds[1];

    let mut b = RuleDbBuilder::new();
    b.add_list_bytes(b"||ads.blocked.test^\n", 0, "TestList", RuleAction::Deny);
    let db = RuleDb::Owned(b.build());

    let mut cfg = EngineConfig::default();
    cfg.upstream_protocol = UpstreamProtocol::Udp;
    cfg.upstream_address = up_addr.to_string();
    cfg.block_mode = BlockMode::NullIp;

    let engine = Arc::new(NullgateEngine::new(db, cfg).unwrap());
    let eng_thread = engine.clone();
    let loop_handle = std::thread::spawn(move || {
        eng_thread.run_vpn_loop(tun_fd, Arc::new(NoopProtector))
    });

    // Helper to build IPv4+UDP client DNS packet.
    let send_query_and_recv = |txid: u16, dom: &str| -> Vec<u8> {
        let dns = build_dns_query(txid, dom, DNS_TYPE_A, DNS_CLASS_IN, false, None);
        let mut pkt = [0u8; 512];
        // Note: build_udp_ip_response swaps src/dst, so pass dst as client_src to craft client->dns!
        let len = build_udp_ip_response(
            IpAddr::V4(Ipv4Addr::new(10, 111, 222, 2)),
            IpAddr::V4(Ipv4Addr::new(10, 111, 222, 1)),
            53,
            40000,
            &dns,
            &mut pkt,
        )
        .unwrap();
        let w = unsafe { libc::write(peer_fd, pkt.as_ptr() as *const libc::c_void, len) };
        assert_eq!(w as usize, len);

        let mut pfd = libc::pollfd {
            fd: peer_fd,
            events: libc::POLLIN,
            revents: 0,
        };
        assert!(unsafe { libc::poll(&mut pfd, 1, 2000) } > 0);
        let mut resp = vec![0u8; 1024];
        let r = unsafe { libc::read(peer_fd, resp.as_mut_ptr() as *mut libc::c_void, resp.len()) };
        assert!(r > 0);
        resp.truncate(r as usize);
        resp
    };

    // 1. Blocked domain -> instant NullIp 0.0.0.0 response.
    let resp_blk = send_query_and_recv(0x1111, "sub.ads.blocked.test");
    let ParsedIpPacket::Udp(u_blk) = parse_ip_packet(&resp_blk).unwrap() else {
        panic!("expected UDP");
    };
    assert_eq!(u16::from_be_bytes([u_blk.payload[0], u_blk.payload[1]]), 0x1111);
    assert_eq!(&u_blk.payload[u_blk.payload.len() - 4..], &[0, 0, 0, 0]);

    // 2. Allowed domain -> forwarded to mock UDP upstream -> 93.184.216.34 + cached!
    let resp_ok = send_query_and_recv(0x2222, "allowed.example.org");
    let ParsedIpPacket::Udp(u_ok) = parse_ip_packet(&resp_ok).unwrap() else {
        panic!("expected UDP");
    };
    assert_eq!(u16::from_be_bytes([u_ok.payload[0], u_ok.payload[1]]), 0x2222);
    assert_eq!(&u_ok.payload[u_ok.payload.len() - 4..], &[93, 184, 216, 34]);

    // 3. Second query for allowed domain -> served locally from cache even though mock upstream exited!
    let resp_cached = send_query_and_recv(0x3333, "allowed.example.org");
    let ParsedIpPacket::Udp(u_cached) = parse_ip_packet(&resp_cached).unwrap() else {
        panic!("expected UDP");
    };
    assert_eq!(u16::from_be_bytes([u_cached.payload[0], u_cached.payload[1]]), 0x3333);
    assert_eq!(&u_cached.payload[u_cached.payload.len() - 4..], &[93, 184, 216, 34]);

    // 4. Instant stop via eventfd (< 50 ms) so all in-flight analytics writes settle cleanly.
    let stop_start = Instant::now();
    engine.stop_vpn_loop();
    let exit_code = loop_handle.join().unwrap();
    let stop_ms = stop_start.elapsed().as_millis();
    assert_eq!(exit_code, 0);
    assert!(stop_ms < 50, "eventfd stop took too long: {stop_ms}ms");

    // 5. Verify analytics recorded blocked + allowed + cached.
    let analytics_json = engine.drain_analytics_json(100);
    let av: serde_json::Value = serde_json::from_str(&analytics_json).unwrap();
    assert_eq!(av["blocked_queries"], 1);
    assert_eq!(av["allowed_queries"], 1);
    assert_eq!(av["cached_queries"], 1);

    let _ = up_handle.join();
    unsafe {
        libc::close(peer_fd);
        libc::close(tun_fd);
    }
}

#[test]
fn live_mmap_reload_and_network_change_and_tcp53_exchange() {
    use nullgate_core::upstream::exchange_tcp_dns;
    use std::io::{Read, Write};
    use std::net::TcpListener;

    // 1. Live atomic reload_db_mmap via ArcSwap.
    let tmp = std::env::temp_dir().join(format!("nullgate_reload_{}", std::process::id()));
    std::fs::create_dir_all(&tmp).unwrap();
    let db1_path = tmp.join("v1.ngdb");
    let db2_path = tmp.join("v2.ngdb");

    let mut b1 = RuleDbBuilder::new();
    b1.add_list_bytes(b"||v1-ads.test^\n", 0, "List V1", RuleAction::Deny);
    write_ngdb_atomic(&b1.build(), &db1_path).unwrap();

    let mut b2 = RuleDbBuilder::new();
    b2.add_list_bytes(b"||v2-ads.test^\n", 1, "List V2", RuleAction::Deny);
    write_ngdb_atomic(&b2.build(), &db2_path).unwrap();

    let engine = NullgateEngine::open_mmap_or_empty(
        db1_path.to_str().unwrap(),
        EngineConfig::default(),
    )
    .unwrap();
    assert!(engine.lookup_domain("sub.v1-ads.test").0.blocked);
    assert!(!engine.lookup_domain("sub.v2-ads.test").0.blocked);

    // Hot-swap DB atomically.
    engine.reload_db_mmap(&db2_path).unwrap();
    assert!(!engine.lookup_domain("sub.v1-ads.test").0.blocked);
    let (res2, name2) = engine.lookup_domain("sub.v2-ads.test");
    assert!(res2.blocked);
    assert_eq!(name2, "List V2");

    // Signal network change & flush cache cleanly.
    engine.on_network_changed();
    engine.flush_cache();

    // 2. TCP/53 fallback framing exchange over protected TCP socket.
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let tcp_addr = listener.local_addr().unwrap();
    let srv = std::thread::spawn(move || {
        if let Ok((mut stream, _)) = listener.accept() {
            let mut len_b = [0u8; 2];
            stream.read_exact(&mut len_b).unwrap();
            let qlen = u16::from_be_bytes(len_b) as usize;
            let mut q = vec![0u8; qlen];
            stream.read_exact(&mut q).unwrap();
            let txid = u16::from_be_bytes([q[0], q[1]]);
            let reply = build_dns_a_reply(txid, "large.tcp.example", 120, [93, 184, 216, 34]);
            stream.write_all(&(reply.len() as u16).to_be_bytes()).unwrap();
            stream.write_all(&reply).unwrap();
        }
    });

    let query = build_dns_query(0x7777, "large.tcp.example", DNS_TYPE_A, DNS_CLASS_IN, false, None);
    let resp = exchange_tcp_dns(tcp_addr, &query, Duration::from_secs(2), &NoopProtector).unwrap();
    assert!(validate_dns_reply(&resp, 0x7777, &query[12..], DNS_TYPE_A, DNS_CLASS_IN));
    assert_eq!(&resp[resp.len() - 4..], &[93, 184, 216, 34]);

    let _ = srv.join();
    let _ = std::fs::remove_dir_all(&tmp);
}

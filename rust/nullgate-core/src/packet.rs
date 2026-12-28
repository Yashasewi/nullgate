//! Zero-allocation IPv4/IPv6 + UDP/TCP + RFC 1035/2308/6891 DNS packet parser and synthesizer.

use serde::{Deserialize, Serialize};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

pub const DNS_TYPE_A: u16 = 1;
pub const DNS_TYPE_SOA: u16 = 6;
pub const DNS_TYPE_AAAA: u16 = 28;
pub const DNS_TYPE_OPT: u16 = 41;
pub const DNS_TYPE_HTTPS: u16 = 65;

pub const DNS_CLASS_IN: u16 = 1;

pub const RCODE_NOERROR: u8 = 0;
pub const RCODE_SERVFAIL: u8 = 2;
pub const RCODE_NXDOMAIN: u8 = 3;

pub const EDNS_UDP_PAYLOAD_SIZE: u16 = 1232;

const TCP_FLAG_SYN: u8 = 0x02;
const TCP_FLAG_RST: u8 = 0x04;
const TCP_FLAG_ACK: u8 = 0x10;

/// Configured DNS blocking response synthesis mode.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum BlockMode {
    NullIp,
    NxDomain,
    NoDataSoa,
}

impl Default for BlockMode {
    fn default() -> Self {
        Self::NullIp
    }
}

/// Parsed UDP packet extracted from an IPv4 or IPv6 TUN frame.
#[derive(Debug, Clone, Copy)]
pub struct ParsedUdpPacket<'a> {
    pub src_ip: IpAddr,
    pub dst_ip: IpAddr,
    pub src_port: u16,
    pub dst_port: u16,
    pub payload: &'a [u8],
}

/// Parsed TCP header extracted from an IPv4 or IPv6 TUN frame (used for TCP/853 fast RST).
#[derive(Debug, Clone, Copy)]
pub struct ParsedTcpPacket {
    pub src_ip: IpAddr,
    pub dst_ip: IpAddr,
    pub src_port: u16,
    pub dst_port: u16,
    pub seq: u32,
    pub ack: u32,
    pub flags: u8,
    pub payload_len: usize,
}

/// Result of parsing a raw L3 IP packet from TUN.
#[derive(Debug, Clone, Copy)]
pub enum ParsedIpPacket<'a> {
    Udp(ParsedUdpPacket<'a>),
    Tcp(ParsedTcpPacket),
}

/// Zero-allocation IPv4 & IPv6 L3 + UDP/TCP L4 parser.
pub fn parse_ip_packet(pkt: &[u8]) -> Option<ParsedIpPacket<'_>> {
    if pkt.is_empty() {
        return None;
    }
    let version = pkt[0] >> 4;
    match version {
        4 => parse_ipv4(pkt),
        6 => parse_ipv6(pkt),
        _ => None,
    }
}

fn parse_ipv4(pkt: &[u8]) -> Option<ParsedIpPacket<'_>> {
    if pkt.len() < 20 {
        return None;
    }
    let ihl = ((pkt[0] & 0x0F) as usize) * 4;
    if ihl < 20 || ihl > pkt.len() {
        return None;
    }
    let total_len = u16::from_be_bytes([pkt[2], pkt[3]]) as usize;
    if total_len < ihl || total_len > pkt.len() {
        return None;
    }
    // Reject non-initial IPv4 fragments.
    let frag = u16::from_be_bytes([pkt[6], pkt[7]]);
    if (frag & 0x1FFF) != 0 {
        return None;
    }
    let proto = pkt[9];
    let src_ip = IpAddr::V4(Ipv4Addr::new(pkt[12], pkt[13], pkt[14], pkt[15]));
    let dst_ip = IpAddr::V4(Ipv4Addr::new(pkt[16], pkt[17], pkt[18], pkt[19]));
    parse_l4(proto, src_ip, dst_ip, &pkt[ihl..total_len])
}

fn parse_ipv6(pkt: &[u8]) -> Option<ParsedIpPacket<'_>> {
    if pkt.len() < 40 {
        return None;
    }
    let payload_len = u16::from_be_bytes([pkt[4], pkt[5]]) as usize;
    let total_end = 40usize.checked_add(payload_len)?;
    if total_end > pkt.len() {
        return None;
    }
    let mut next_hdr = pkt[6];
    let src_bytes: [u8; 16] = pkt[8..24].try_into().ok()?;
    let dst_bytes: [u8; 16] = pkt[24..40].try_into().ok()?;
    let src_ip = IpAddr::V6(Ipv6Addr::from(src_bytes));
    let dst_ip = IpAddr::V6(Ipv6Addr::from(dst_bytes));

    let mut offset = 40usize;
    // Walk IPv6 extension headers cleanly (bounded to prevent malicious loops).
    for _ in 0..8 {
        match next_hdr {
            17 | 6 => return parse_l4(next_hdr, src_ip, dst_ip, &pkt[offset..total_end]),
            // Hop-by-Hop (0), Routing (43), Destination Options (60)
            0 | 43 | 60 => {
                if offset + 2 > total_end {
                    return None;
                }
                next_hdr = pkt[offset];
                let ext_len = ((pkt[offset + 1] as usize) + 1) * 8;
                offset = offset.checked_add(ext_len)?;
                if offset > total_end {
                    return None;
                }
            }
            // Fragment header (44)
            44 => {
                if offset + 8 > total_end {
                    return None;
                }
                let frag_off = u16::from_be_bytes([pkt[offset + 2], pkt[offset + 3]]) >> 3;
                if frag_off != 0 {
                    return None;
                }
                next_hdr = pkt[offset];
                offset += 8;
            }
            _ => return None,
        }
    }
    None
}

fn parse_l4(
    proto: u8,
    src_ip: IpAddr,
    dst_ip: IpAddr,
    l4: &[u8],
) -> Option<ParsedIpPacket<'_>> {
    match proto {
        17 => {
            if l4.len() < 8 {
                return None;
            }
            let src_port = u16::from_be_bytes([l4[0], l4[1]]);
            let dst_port = u16::from_be_bytes([l4[2], l4[3]]);
            let udp_len = u16::from_be_bytes([l4[4], l4[5]]) as usize;
            if udp_len < 8 || udp_len > l4.len() {
                return None;
            }
            Some(ParsedIpPacket::Udp(ParsedUdpPacket {
                src_ip,
                dst_ip,
                src_port,
                dst_port,
                payload: &l4[8..udp_len],
            }))
        }
        6 => {
            if l4.len() < 20 {
                return None;
            }
            let src_port = u16::from_be_bytes([l4[0], l4[1]]);
            let dst_port = u16::from_be_bytes([l4[2], l4[3]]);
            let seq = u32::from_be_bytes([l4[4], l4[5], l4[6], l4[7]]);
            let ack = u32::from_be_bytes([l4[8], l4[9], l4[10], l4[11]]);
            let data_off = ((l4[12] >> 4) as usize) * 4;
            if data_off < 20 || data_off > l4.len() {
                return None;
            }
            let flags = l4[13];
            Some(ParsedIpPacket::Tcp(ParsedTcpPacket {
                src_ip,
                dst_ip,
                src_port,
                dst_port,
                seq,
                ack,
                flags,
                payload_len: l4.len() - data_off,
            }))
        }
        _ => None,
    }
}

/// RFC 1071 ones-complement accumulation helper.
#[inline]
pub fn checksum_add(mut sum: u32, data: &[u8]) -> u32 {
    let mut i = 0usize;
    let len = data.len();
    while i + 1 < len {
        sum += u16::from_be_bytes([data[i], data[i + 1]]) as u32;
        i += 2;
    }
    if i < len {
        sum += (data[i] as u32) << 8;
    }
    sum
}

#[inline]
pub fn checksum_finish(mut sum: u32) -> u16 {
    while (sum >> 16) != 0 {
        sum = (sum & 0xFFFF) + (sum >> 16);
    }
    !(sum as u16)
}

#[inline]
pub fn ipv4_header_checksum(hdr: &[u8]) -> u16 {
    checksum_finish(checksum_add(0, hdr))
}

#[inline]
pub fn ipv4_l4_checksum(src: [u8; 4], dst: [u8; 4], proto: u8, l4: &[u8]) -> u16 {
    let mut sum = 0u32;
    sum = checksum_add(sum, &src);
    sum = checksum_add(sum, &dst);
    sum += proto as u32;
    sum += l4.len() as u32;
    sum = checksum_add(sum, l4);
    let csum = checksum_finish(sum);
    if proto == 17 && csum == 0 {
        0xFFFF
    } else {
        csum
    }
}

#[inline]
pub fn ipv6_l4_checksum(src: [u8; 16], dst: [u8; 16], proto: u8, l4: &[u8]) -> u16 {
    let mut sum = 0u32;
    sum = checksum_add(sum, &src);
    sum = checksum_add(sum, &dst);
    let len_be = (l4.len() as u32).to_be_bytes();
    sum = checksum_add(sum, &len_be);
    sum += proto as u32;
    sum = checksum_add(sum, l4);
    let csum = checksum_finish(sum);
    if proto == 17 && csum == 0 {
        0xFFFF
    } else {
        csum
    }
}

/// Synthesize a fast TCP RST response packet (for rejecting DoT TCP/853 probes cleanly).
/// Returns total packet length written into `out`, or `None` if incoming packet is already RST.
pub fn build_tcp_rst_response(tcp: &ParsedTcpPacket, out: &mut [u8]) -> Option<usize> {
    if (tcp.flags & TCP_FLAG_RST) != 0 {
        return None;
    }
    let (rst_seq, rst_ack, rst_flags) = if (tcp.flags & TCP_FLAG_SYN) != 0 {
        (0u32, tcp.seq.wrapping_add(1), TCP_FLAG_RST | TCP_FLAG_ACK)
    } else if (tcp.flags & TCP_FLAG_ACK) != 0 {
        (tcp.ack, 0u32, TCP_FLAG_RST)
    } else {
        let advance = (tcp.payload_len as u32).max(1);
        (
            0u32,
            tcp.seq.wrapping_add(advance),
            TCP_FLAG_RST | TCP_FLAG_ACK,
        )
    };

    let mut tcp_hdr = [0u8; 20];
    tcp_hdr[0..2].copy_from_slice(&tcp.dst_port.to_be_bytes());
    tcp_hdr[2..4].copy_from_slice(&tcp.src_port.to_be_bytes());
    tcp_hdr[4..8].copy_from_slice(&rst_seq.to_be_bytes());
    tcp_hdr[8..12].copy_from_slice(&rst_ack.to_be_bytes());
    tcp_hdr[12] = 0x50; // data offset = 5 (20 bytes)
    tcp_hdr[13] = rst_flags;
    // window = 0, checksum = 0 (filled below), urgent = 0

    match (tcp.dst_ip, tcp.src_ip) {
        (IpAddr::V4(src4), IpAddr::V4(dst4)) => {
            let total = 40;
            if out.len() < total {
                return None;
            }
            let src = src4.octets();
            let dst = dst4.octets();
            let csum = ipv4_l4_checksum(src, dst, 6, &tcp_hdr);
            tcp_hdr[16..18].copy_from_slice(&csum.to_be_bytes());

            let ip = &mut out[..20];
            ip.fill(0);
            ip[0] = 0x45;
            ip[2..4].copy_from_slice(&(total as u16).to_be_bytes());
            ip[6] = 0x40; // DF
            ip[8] = 64; // TTL
            ip[9] = 6; // TCP
            ip[12..16].copy_from_slice(&src);
            ip[16..20].copy_from_slice(&dst);
            let ip_csum = ipv4_header_checksum(ip);
            ip[10..12].copy_from_slice(&ip_csum.to_be_bytes());

            out[20..40].copy_from_slice(&tcp_hdr);
            Some(total)
        }
        (IpAddr::V6(src6), IpAddr::V6(dst6)) => {
            let total = 60;
            if out.len() < total {
                return None;
            }
            let src = src6.octets();
            let dst = dst6.octets();
            let csum = ipv6_l4_checksum(src, dst, 6, &tcp_hdr);
            tcp_hdr[16..18].copy_from_slice(&csum.to_be_bytes());

            let ip = &mut out[..40];
            ip.fill(0);
            ip[0] = 0x60;
            ip[4..6].copy_from_slice(&20u16.to_be_bytes());
            ip[6] = 6; // TCP
            ip[7] = 64; // Hop limit
            ip[8..24].copy_from_slice(&src);
            ip[24..40].copy_from_slice(&dst);

            out[40..60].copy_from_slice(&tcp_hdr);
            Some(total)
        }
        _ => None,
    }
}

/// Parsed DNS query header, question, and EDNS0 metadata.
#[derive(Debug, Clone, Copy)]
pub struct ParsedDnsQuery {
    pub txid: u16,
    pub rd: bool,
    pub cd: bool,
    pub qname_len: usize,
    pub qtype: u16,
    pub qclass: u16,
    /// Offset in the original DNS wire buffer immediately after QCLASS (`dns[12..question_end]`).
    pub question_end: usize,
    pub has_edns: bool,
    pub edns_udp_size: u16,
    pub edns_do: bool,
}

/// Decode a DNS wire name (RFC 1035, compression-safe) into lowercase ASCII `out`.
/// Returns `(decoded_len, offset_after_name_in_packet)`.
pub fn decode_dns_name(dns: &[u8], start: usize, out: &mut [u8; 256]) -> Option<(usize, usize)> {
    let mut pos = start;
    let mut jumped = false;
    let mut next_pos = 0usize;
    let mut jumps = 0u8;
    let mut out_len = 0usize;

    loop {
        if pos >= dns.len() {
            return None;
        }
        let len_byte = dns[pos];
        if len_byte == 0 {
            if !jumped {
                next_pos = pos + 1;
            }
            return Some((out_len, next_pos));
        }
        let tag = len_byte & 0xC0;
        if tag == 0xC0 {
            if pos + 1 >= dns.len() {
                return None;
            }
            jumps += 1;
            if jumps > 16 {
                return None;
            }
            let ptr = (((len_byte & 0x3F) as usize) << 8) | (dns[pos + 1] as usize);
            if ptr >= dns.len() {
                return None;
            }
            if !jumped {
                next_pos = pos + 2;
                jumped = true;
            }
            pos = ptr;
        } else if tag == 0 {
            let label_len = len_byte as usize;
            if label_len > 63 || pos + 1 + label_len > dns.len() {
                return None;
            }
            if out_len > 0 {
                if out_len >= 254 {
                    return None;
                }
                out[out_len] = b'.';
                out_len += 1;
            }
            if out_len + label_len > 253 {
                return None;
            }
            for &b in &dns[pos + 1..pos + 1 + label_len] {
                out[out_len] = if b.wrapping_sub(b'A') <= 25 {
                    b + 32
                } else {
                    b
                };
                out_len += 1;
            }
            pos += 1 + label_len;
        } else {
            return None;
        }
    }
}

/// Skip a DNS wire name without decoding. Returns offset immediately after the name.
#[inline]
pub fn skip_dns_name(dns: &[u8], mut pos: usize) -> Option<usize> {
    let mut steps = 0usize;
    loop {
        if pos >= dns.len() || steps > 128 {
            return None;
        }
        steps += 1;
        let b = dns[pos];
        if b == 0 {
            return Some(pos + 1);
        }
        let tag = b & 0xC0;
        if tag == 0xC0 {
            if pos + 1 >= dns.len() {
                return None;
            }
            return Some(pos + 2);
        } else if tag == 0 {
            pos += 1 + (b as usize);
        } else {
            return None;
        }
    }
}

/// Parse an incoming DNS query packet without heap allocation.
pub fn parse_dns_query(dns: &[u8], qname_buf: &mut [u8; 256]) -> Option<ParsedDnsQuery> {
    if dns.len() < 12 {
        return None;
    }
    let txid = u16::from_be_bytes([dns[0], dns[1]]);
    let flags = u16::from_be_bytes([dns[2], dns[3]]);
    // QR must be 0 (query).
    if (flags & 0x8000) != 0 {
        return None;
    }
    let qdcount = u16::from_be_bytes([dns[4], dns[5]]);
    if qdcount == 0 {
        return None;
    }
    let ancount = u16::from_be_bytes([dns[6], dns[7]]);
    let nscount = u16::from_be_bytes([dns[8], dns[9]]);
    let arcount = u16::from_be_bytes([dns[10], dns[11]]);

    let (qname_len, after_name) = decode_dns_name(dns, 12, qname_buf)?;
    if after_name + 4 > dns.len() {
        return None;
    }
    let qtype = u16::from_be_bytes([dns[after_name], dns[after_name + 1]]);
    let qclass = u16::from_be_bytes([dns[after_name + 2], dns[after_name + 3]]);
    let question_end = after_name + 4;

    // Inspect Additional section for EDNS0 OPT record (RFC 6891).
    let mut has_edns = false;
    let mut edns_udp_size = 512u16;
    let mut edns_do = false;

    if arcount > 0 {
        let mut pos = question_end;
        // Skip any extra questions (uncommon) + answer + authority records.
        let mut ok = true;
        for _ in 1..qdcount {
            if let Some(p) = skip_dns_name(dns, pos) {
                if p + 4 <= dns.len() {
                    pos = p + 4;
                } else {
                    ok = false;
                    break;
                }
            } else {
                ok = false;
                break;
            }
        }
        if ok {
            let skip_rrs = (ancount as usize) + (nscount as usize);
            for _ in 0..skip_rrs {
                if let Some(p) = skip_dns_name(dns, pos) {
                    if p + 10 <= dns.len() {
                        let rdlen = u16::from_be_bytes([dns[p + 8], dns[p + 9]]) as usize;
                        if p + 10 + rdlen <= dns.len() {
                            pos = p + 10 + rdlen;
                        } else {
                            ok = false;
                            break;
                        }
                    } else {
                        ok = false;
                        break;
                    }
                } else {
                    ok = false;
                    break;
                }
            }
        }
        if ok {
            for _ in 0..arcount {
                let Some(p) = skip_dns_name(dns, pos) else {
                    break;
                };
                if p + 10 > dns.len() {
                    break;
                }
                let rtype = u16::from_be_bytes([dns[p], dns[p + 1]]);
                let rclass = u16::from_be_bytes([dns[p + 2], dns[p + 3]]);
                let ttl = u32::from_be_bytes([dns[p + 4], dns[p + 5], dns[p + 6], dns[p + 7]]);
                let rdlen = u16::from_be_bytes([dns[p + 8], dns[p + 9]]) as usize;
                if p + 10 + rdlen > dns.len() {
                    break;
                }
                if rtype == DNS_TYPE_OPT {
                    has_edns = true;
                    edns_udp_size = rclass.max(512);
                    edns_do = (ttl & 0x8000) != 0;
                    break;
                }
                pos = p + 10 + rdlen;
            }
        }
    }

    Some(ParsedDnsQuery {
        txid,
        rd: (flags & 0x0100) != 0,
        cd: (flags & 0x0010) != 0,
        qname_len,
        qtype,
        qclass,
        question_end,
        has_edns,
        edns_udp_size,
        edns_do,
    })
}

/// Clean 11-byte EDNS0 OPT record advertising UDP payload size 1232.
const OPT_RECORD_1232: [u8; 11] = [
    0x00, // Root owner name
    0x00, 0x29, // TYPE = OPT (41)
    0x04, 0xD0, // CLASS = 1232 bytes UDP payload size
    0x00, // Extended RCODE = 0
    0x00, // EDNS version = 0
    0x00, 0x00, // Z flags = 0
    0x00, 0x00, // RDLEN = 0
];

/// Synthetic SOA RDATA prefix: MNAME=`ns.nullgate.invalid.` + RNAME=`host.nullgate.invalid.`
const SOA_NAMES: &[u8] = &[
    2, b'n', b's', 8, b'n', b'u', b'l', b'l', b'g', b'a', b't', b'e', 7, b'i', b'n', b'v', b'a',
    b'l', b'i', b'd', 0, // 21 bytes
    4, b'h', b'o', b's', b't', 8, b'n', b'u', b'l', b'l', b'g', b'a', b't', b'e', 7, b'i', b'n',
    b'v', b'a', b'l', b'i', b'd', 0, // 23 bytes
];

/// Write a synthetic SOA record into `out[pos..]`. Returns new offset.
#[inline]
fn write_synthetic_soa(out: &mut [u8], pos: usize, block_ttl_sec: u32) -> Option<usize> {
    let rdlen = SOA_NAMES.len() + 20;
    let needed = 12 + rdlen; // 2-byte ptr + 10-byte RR header + rdata
    if pos + needed > out.len() {
        return None;
    }
    let mut p = pos;
    out[p] = 0xC0;
    out[p + 1] = 0x0C; // Pointer to QNAME at offset 12
    out[p + 2..p + 4].copy_from_slice(&DNS_TYPE_SOA.to_be_bytes());
    out[p + 4..p + 6].copy_from_slice(&DNS_CLASS_IN.to_be_bytes());
    out[p + 6..p + 10].copy_from_slice(&block_ttl_sec.to_be_bytes());
    out[p + 10..p + 12].copy_from_slice(&(rdlen as u16).to_be_bytes());
    p += 12;

    out[p..p + SOA_NAMES.len()].copy_from_slice(SOA_NAMES);
    p += SOA_NAMES.len();

    out[p..p + 4].copy_from_slice(&1u32.to_be_bytes()); // serial
    out[p + 4..p + 8].copy_from_slice(&3600u32.to_be_bytes()); // refresh
    out[p + 8..p + 12].copy_from_slice(&600u32.to_be_bytes()); // retry
    out[p + 12..p + 16].copy_from_slice(&86400u32.to_be_bytes()); // expire
    out[p + 16..p + 20].copy_from_slice(&block_ttl_sec.to_be_bytes()); // minimum
    Some(p + 20)
}

/// Synthesize a blocked DNS wire response directly into `out`.
/// Preserves EDNS0 OPT if the incoming query included an OPT record.
pub fn build_blocked_dns_response(
    query_dns: &[u8],
    parsed: &ParsedDnsQuery,
    mode: BlockMode,
    block_ttl_sec: u32,
    out: &mut [u8],
) -> Option<usize> {
    let q_slice = query_dns.get(12..parsed.question_end)?;
    let header_and_q = 12 + q_slice.len();
    if header_and_q > out.len() {
        return None;
    }

    let (rcode, ancount, nscount, use_soa, write_a, write_aaaa) = match mode {
        BlockMode::NullIp => match parsed.qtype {
            DNS_TYPE_A => (RCODE_NOERROR, 1u16, 0u16, false, true, false),
            DNS_TYPE_AAAA => (RCODE_NOERROR, 1u16, 0u16, false, false, true),
            _ => (RCODE_NOERROR, 0u16, 1u16, true, false, false),
        },
        BlockMode::NxDomain => (RCODE_NXDOMAIN, 0u16, 1u16, true, false, false),
        BlockMode::NoDataSoa => (RCODE_NOERROR, 0u16, 1u16, true, false, false),
    };

    let arcount: u16 = if parsed.has_edns { 1 } else { 0 };
    let mut flags: u16 = 0x8080 | (rcode as u16); // QR=1, RA=1
    if parsed.rd {
        flags |= 0x0100;
    }

    out[0..2].copy_from_slice(&parsed.txid.to_be_bytes());
    out[2..4].copy_from_slice(&flags.to_be_bytes());
    out[4..6].copy_from_slice(&1u16.to_be_bytes());
    out[6..8].copy_from_slice(&ancount.to_be_bytes());
    out[8..10].copy_from_slice(&nscount.to_be_bytes());
    out[10..12].copy_from_slice(&arcount.to_be_bytes());
    out[12..header_and_q].copy_from_slice(q_slice);

    let mut pos = header_and_q;

    if write_a {
        if pos + 16 > out.len() {
            return None;
        }
        out[pos] = 0xC0;
        out[pos + 1] = 0x0C;
        out[pos + 2..pos + 4].copy_from_slice(&DNS_TYPE_A.to_be_bytes());
        out[pos + 4..pos + 6].copy_from_slice(&DNS_CLASS_IN.to_be_bytes());
        out[pos + 6..pos + 10].copy_from_slice(&block_ttl_sec.to_be_bytes());
        out[pos + 10..pos + 12].copy_from_slice(&4u16.to_be_bytes());
        out[pos + 12..pos + 16].fill(0); // 0.0.0.0
        pos += 16;
    } else if write_aaaa {
        if pos + 28 > out.len() {
            return None;
        }
        out[pos] = 0xC0;
        out[pos + 1] = 0x0C;
        out[pos + 2..pos + 4].copy_from_slice(&DNS_TYPE_AAAA.to_be_bytes());
        out[pos + 4..pos + 6].copy_from_slice(&DNS_CLASS_IN.to_be_bytes());
        out[pos + 6..pos + 10].copy_from_slice(&block_ttl_sec.to_be_bytes());
        out[pos + 10..pos + 12].copy_from_slice(&16u16.to_be_bytes());
        out[pos + 12..pos + 28].fill(0); // ::
        pos += 28;
    } else if use_soa {
        pos = write_synthetic_soa(out, pos, block_ttl_sec)?;
    }

    if parsed.has_edns {
        if pos + OPT_RECORD_1232.len() > out.len() {
            return None;
        }
        out[pos..pos + OPT_RECORD_1232.len()].copy_from_slice(&OPT_RECORD_1232);
        pos += OPT_RECORD_1232.len();
    }

    Some(pos)
}

/// Synthesize a SERVFAIL DNS wire response (e.g., on upstream timeout or failure).
pub fn build_servfail_dns_response(
    txid: u16,
    question_wire: &[u8],
    rd: bool,
    has_edns: bool,
    out: &mut [u8],
) -> Option<usize> {
    let base_len = 12 + question_wire.len();
    let total = base_len + if has_edns { OPT_RECORD_1232.len() } else { 0 };
    if total > out.len() {
        return None;
    }
    let mut flags: u16 = 0x8080 | (RCODE_SERVFAIL as u16);
    if rd {
        flags |= 0x0100;
    }
    out[0..2].copy_from_slice(&txid.to_be_bytes());
    out[2..4].copy_from_slice(&flags.to_be_bytes());
    out[4..6].copy_from_slice(&1u16.to_be_bytes());
    out[6..8].copy_from_slice(&0u16.to_be_bytes());
    out[8..10].copy_from_slice(&0u16.to_be_bytes());
    out[10..12].copy_from_slice(&(if has_edns { 1u16 } else { 0u16 }).to_be_bytes());
    out[12..base_len].copy_from_slice(question_wire);
    if has_edns {
        out[base_len..total].copy_from_slice(&OPT_RECORD_1232);
    }
    Some(total)
}

/// Wrap an already-built DNS payload into a complete IPv4/IPv6 + UDP response packet.
pub fn build_udp_ip_response(
    client_src_ip: IpAddr,
    client_dst_ip: IpAddr,
    client_src_port: u16,
    client_dst_port: u16,
    dns_payload: &[u8],
    out: &mut [u8],
) -> Option<usize> {
    // Response swaps src <-> dst IP and src <-> dst port.
    let udp_len = 8usize.checked_add(dns_payload.len())?;
    if udp_len > u16::MAX as usize {
        return None;
    }

    match (client_dst_ip, client_src_ip) {
        (IpAddr::V4(src4), IpAddr::V4(dst4)) => {
            let total_len = 20 + udp_len;
            if total_len > out.len() || total_len > u16::MAX as usize {
                return None;
            }
            let src = src4.octets();
            let dst = dst4.octets();

            // Write UDP header + payload first so we can checksum it in-place.
            let udp = &mut out[20..total_len];
            udp[0..2].copy_from_slice(&client_dst_port.to_be_bytes());
            udp[2..4].copy_from_slice(&client_src_port.to_be_bytes());
            udp[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            udp[6..8].fill(0);
            udp[8..].copy_from_slice(dns_payload);
            let udp_csum = ipv4_l4_checksum(src, dst, 17, udp);
            udp[6..8].copy_from_slice(&udp_csum.to_be_bytes());

            // Write IPv4 header.
            let ip = &mut out[..20];
            ip.fill(0);
            ip[0] = 0x45;
            ip[2..4].copy_from_slice(&(total_len as u16).to_be_bytes());
            ip[6] = 0x40; // DF
            ip[8] = 64; // TTL
            ip[9] = 17; // UDP
            ip[12..16].copy_from_slice(&src);
            ip[16..20].copy_from_slice(&dst);
            let ip_csum = ipv4_header_checksum(ip);
            ip[10..12].copy_from_slice(&ip_csum.to_be_bytes());

            Some(total_len)
        }
        (IpAddr::V6(src6), IpAddr::V6(dst6)) => {
            let total_len = 40 + udp_len;
            if total_len > out.len() {
                return None;
            }
            let src = src6.octets();
            let dst = dst6.octets();

            let udp = &mut out[40..total_len];
            udp[0..2].copy_from_slice(&client_dst_port.to_be_bytes());
            udp[2..4].copy_from_slice(&client_src_port.to_be_bytes());
            udp[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            udp[6..8].fill(0);
            udp[8..].copy_from_slice(dns_payload);
            let udp_csum = ipv6_l4_checksum(src, dst, 17, udp);
            udp[6..8].copy_from_slice(&udp_csum.to_be_bytes());

            let ip = &mut out[..40];
            ip.fill(0);
            ip[0] = 0x60;
            ip[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            ip[6] = 17; // UDP
            ip[7] = 64; // Hop limit
            ip[8..24].copy_from_slice(&src);
            ip[24..40].copy_from_slice(&dst);

            Some(total_len)
        }
        _ => None,
    }
}

/// Single-pass zero-copy synthesis of a complete IP+UDP blocked DNS packet directly into `out`.
pub fn build_blocked_ip_packet(
    req: &ParsedUdpPacket<'_>,
    parsed_q: &ParsedDnsQuery,
    mode: BlockMode,
    block_ttl_sec: u32,
    out: &mut [u8],
) -> Option<usize> {
    let ip_hdr_len = match (req.dst_ip, req.src_ip) {
        (IpAddr::V4(_), IpAddr::V4(_)) => 20usize,
        (IpAddr::V6(_), IpAddr::V6(_)) => 40usize,
        _ => return None,
    };
    let payload_off = ip_hdr_len + 8;
    if payload_off >= out.len() {
        return None;
    }

    let dns_len = build_blocked_dns_response(
        req.payload,
        parsed_q,
        mode,
        block_ttl_sec,
        &mut out[payload_off..],
    )?;
    let udp_len = 8 + dns_len;
    let total_len = ip_hdr_len + udp_len;

    match (req.dst_ip, req.src_ip) {
        (IpAddr::V4(src4), IpAddr::V4(dst4)) => {
            let src = src4.octets();
            let dst = dst4.octets();
            let udp = &mut out[20..total_len];
            udp[0..2].copy_from_slice(&req.dst_port.to_be_bytes());
            udp[2..4].copy_from_slice(&req.src_port.to_be_bytes());
            udp[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            udp[6..8].fill(0);
            let udp_csum = ipv4_l4_checksum(src, dst, 17, udp);
            udp[6..8].copy_from_slice(&udp_csum.to_be_bytes());

            let ip = &mut out[..20];
            ip.fill(0);
            ip[0] = 0x45;
            ip[2..4].copy_from_slice(&(total_len as u16).to_be_bytes());
            ip[6] = 0x40;
            ip[8] = 64;
            ip[9] = 17;
            ip[12..16].copy_from_slice(&src);
            ip[16..20].copy_from_slice(&dst);
            let ip_csum = ipv4_header_checksum(ip);
            ip[10..12].copy_from_slice(&ip_csum.to_be_bytes());
            Some(total_len)
        }
        (IpAddr::V6(src6), IpAddr::V6(dst6)) => {
            let src = src6.octets();
            let dst = dst6.octets();
            let udp = &mut out[40..total_len];
            udp[0..2].copy_from_slice(&req.dst_port.to_be_bytes());
            udp[2..4].copy_from_slice(&req.src_port.to_be_bytes());
            udp[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            udp[6..8].fill(0);
            let udp_csum = ipv6_l4_checksum(src, dst, 17, udp);
            udp[6..8].copy_from_slice(&udp_csum.to_be_bytes());

            let ip = &mut out[..40];
            ip.fill(0);
            ip[0] = 0x60;
            ip[4..6].copy_from_slice(&(udp_len as u16).to_be_bytes());
            ip[6] = 17;
            ip[7] = 64;
            ip[8..24].copy_from_slice(&src);
            ip[24..40].copy_from_slice(&dst);
            Some(total_len)
        }
        _ => None,
    }
}

/// Strict RFC 1035 DNS reply validation.
///
/// Verifies:
/// 1. Header >= 12 bytes, `TXID == expected_txid`, `QR == 1`, `QDCOUNT == 1`.
/// 2. Question section (`qname`, `qtype`, `qclass`) matches the original query's
///    wire question structure byte-for-byte (with RFC 1035 ASCII case-insensitive
///    label comparison while enforcing exact label boundaries, exact termination,
///    and exact `qtype`/`qclass`).
pub fn validate_dns_reply(
    reply: &[u8],
    expected_txid: u16,
    expected_question_wire: &[u8],
    expected_qtype: u16,
    expected_qclass: u16,
) -> bool {
    if reply.len() < 12 || expected_question_wire.len() < 5 {
        return false;
    }
    let txid = u16::from_be_bytes([reply[0], reply[1]]);
    if txid != expected_txid {
        return false;
    }
    // QR bit must be 1 (response).
    if (reply[2] & 0x80) == 0 {
        return false;
    }
    let qdcount = u16::from_be_bytes([reply[4], reply[5]]);
    if qdcount != 1 {
        return false;
    }
    let q_end = 12 + expected_question_wire.len();
    if q_end > reply.len() {
        return false;
    }

    let reply_q = &reply[12..q_end];
    let name_len = expected_question_wire.len() - 4;

    // Verify QTYPE and QCLASS exact byte match.
    let qtype = u16::from_be_bytes([reply_q[name_len], reply_q[name_len + 1]]);
    let qclass = u16::from_be_bytes([reply_q[name_len + 2], reply_q[name_len + 3]]);
    if qtype != expected_qtype || qclass != expected_qclass {
        return false;
    }

    // Verify uncompressed wire QNAME label-by-label (exact label lengths + ASCII case-insensitive bytes).
    let mut pos = 0usize;
    while pos < name_len {
        let exp_len = expected_question_wire[pos];
        let got_len = reply_q[pos];
        if exp_len != got_len {
            return false;
        }
        pos += 1;
        if exp_len == 0 {
            return pos == name_len;
        }
        if (exp_len & 0xC0) != 0 {
            return false;
        }
        let l = exp_len as usize;
        if pos + l > name_len {
            return false;
        }
        for k in 0..l {
            if !expected_question_wire[pos + k].eq_ignore_ascii_case(&reply_q[pos + k]) {
                return false;
            }
        }
        pos += l;
    }

    false
}

/// Returns true if the DNS reply has the TC (Truncation) flag set.
#[inline]
pub fn is_dns_truncated(reply: &[u8]) -> bool {
    reply.len() >= 12 && (reply[2] & 0x02) != 0
}

/// Classification of a DNS response for caching (positive vs RFC 2308 negative).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ResponseCacheability {
    Positive { min_ttl: u32 },
    NegativeNxDomain { soa_ttl: Option<u32> },
    NegativeNoData { soa_ttl: Option<u32> },
    Uncacheable,
}

/// Extract minimum TTL for BOTH positive answers (ANSWER section) AND negative
/// answers (`NXDOMAIN` / `NODATA` SOA RR TTL & SOA MINIMUM in AUTHORITY section per RFC 2308).
pub fn extract_response_ttl(dns: &[u8]) -> ResponseCacheability {
    if dns.len() < 12 {
        return ResponseCacheability::Uncacheable;
    }
    // Never cache truncated responses.
    if (dns[2] & 0x02) != 0 {
        return ResponseCacheability::Uncacheable;
    }
    let rcode = dns[3] & 0x0F;
    if rcode != RCODE_NOERROR && rcode != RCODE_NXDOMAIN {
        return ResponseCacheability::Uncacheable;
    }

    let qdcount = u16::from_be_bytes([dns[4], dns[5]]) as usize;
    let ancount = u16::from_be_bytes([dns[6], dns[7]]) as usize;
    let nscount = u16::from_be_bytes([dns[8], dns[9]]) as usize;

    let mut pos = 12usize;
    for _ in 0..qdcount {
        let Some(p) = skip_dns_name(dns, pos) else {
            return ResponseCacheability::Uncacheable;
        };
        if p + 4 > dns.len() {
            return ResponseCacheability::Uncacheable;
        }
        pos = p + 4;
    }

    // Walk ANSWER section.
    let mut min_answer_ttl: Option<u32> = None;
    for _ in 0..ancount {
        let Some(p) = skip_dns_name(dns, pos) else {
            return ResponseCacheability::Uncacheable;
        };
        if p + 10 > dns.len() {
            return ResponseCacheability::Uncacheable;
        }
        let rtype = u16::from_be_bytes([dns[p], dns[p + 1]]);
        let ttl = u32::from_be_bytes([dns[p + 4], dns[p + 5], dns[p + 6], dns[p + 7]]);
        let rdlen = u16::from_be_bytes([dns[p + 8], dns[p + 9]]) as usize;
        if p + 10 + rdlen > dns.len() {
            return ResponseCacheability::Uncacheable;
        }
        if rtype != DNS_TYPE_OPT {
            min_answer_ttl = Some(match min_answer_ttl {
                Some(cur) => cur.min(ttl),
                None => ttl,
            });
        }
        pos = p + 10 + rdlen;
    }

    if rcode == RCODE_NOERROR && ancount > 0 {
        return ResponseCacheability::Positive {
            min_ttl: min_answer_ttl.unwrap_or(0),
        };
    }

    // Walk AUTHORITY section for SOA negative caching TTL (RFC 2308 §3/§5).
    let mut soa_neg_ttl: Option<u32> = None;
    for _ in 0..nscount {
        let Some(p) = skip_dns_name(dns, pos) else {
            break;
        };
        if p + 10 > dns.len() {
            break;
        }
        let rtype = u16::from_be_bytes([dns[p], dns[p + 1]]);
        let rr_ttl = u32::from_be_bytes([dns[p + 4], dns[p + 5], dns[p + 6], dns[p + 7]]);
        let rdlen = u16::from_be_bytes([dns[p + 8], dns[p + 9]]) as usize;
        let rdata_start = p + 10;
        let rdata_end = rdata_start + rdlen;
        if rdata_end > dns.len() {
            break;
        }
        if rtype == DNS_TYPE_SOA {
            // Parse SOA RDATA: MNAME, RNAME, serial(4), refresh(4), retry(4), expire(4), minimum(4)
            if let Some(after_mname) = skip_dns_name(dns, rdata_start) {
                if let Some(after_rname) = skip_dns_name(dns, after_mname) {
                    if after_rname + 20 <= rdata_end {
                        let soa_min = u32::from_be_bytes([
                            dns[after_rname + 16],
                            dns[after_rname + 17],
                            dns[after_rname + 18],
                            dns[after_rname + 19],
                        ]);
                        let neg = rr_ttl.min(soa_min);
                        soa_neg_ttl = Some(match soa_neg_ttl {
                            Some(cur) => cur.min(neg),
                            None => neg,
                        });
                    }
                }
            }
        }
        pos = rdata_end;
    }

    if rcode == RCODE_NXDOMAIN {
        ResponseCacheability::NegativeNxDomain {
            soa_ttl: soa_neg_ttl,
        }
    } else {
        ResponseCacheability::NegativeNoData {
            soa_ttl: soa_neg_ttl,
        }
    }
}

/// Rewrite a cached DNS response's TXID and decrement all non-OPT RR TTLs in place.
/// When `force_ttl` is `Some(v)` (e.g. for Serve-Stale), sets non-OPT RR TTLs to `v`.
pub fn rewrite_dns_txid_and_ttls(
    buf: &mut [u8],
    new_txid: u16,
    elapsed_sec: u32,
    force_ttl: Option<u32>,
) -> bool {
    if buf.len() < 12 {
        return false;
    }
    buf[0..2].copy_from_slice(&new_txid.to_be_bytes());

    let qdcount = u16::from_be_bytes([buf[4], buf[5]]) as usize;
    let ancount = u16::from_be_bytes([buf[6], buf[7]]) as usize;
    let nscount = u16::from_be_bytes([buf[8], buf[9]]) as usize;
    let arcount = u16::from_be_bytes([buf[10], buf[11]]) as usize;

    let mut pos = 12usize;
    for _ in 0..qdcount {
        let Some(p) = skip_dns_name(buf, pos) else {
            return false;
        };
        if p + 4 > buf.len() {
            return false;
        }
        pos = p + 4;
    }

    let total_rrs = ancount + nscount + arcount;
    for _ in 0..total_rrs {
        let Some(p) = skip_dns_name(buf, pos) else {
            break;
        };
        if p + 10 > buf.len() {
            break;
        }
        let rtype = u16::from_be_bytes([buf[p], buf[p + 1]]);
        let rdlen = u16::from_be_bytes([buf[p + 8], buf[p + 9]]) as usize;
        if p + 10 + rdlen > buf.len() {
            break;
        }
        // NEVER alter EDNS0 OPT pseudo-record's TTL field (encodes ext-rcode/version/DO).
        if rtype != DNS_TYPE_OPT {
            let cur_ttl = u32::from_be_bytes([buf[p + 4], buf[p + 5], buf[p + 6], buf[p + 7]]);
            let updated = match force_ttl {
                Some(v) => v,
                None => cur_ttl.saturating_sub(elapsed_sec).max(1),
            };
            buf[p + 4..p + 8].copy_from_slice(&updated.to_be_bytes());
        }
        pos = p + 10 + rdlen;
    }

    true
}

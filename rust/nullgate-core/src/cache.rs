//! 4-way set-associative positive & negative DNS TTL cache with Doze-safe `CLOCK_BOOTTIME`
//! and RFC 8767 Serve-Stale support.

use crate::packet::{extract_response_ttl, rewrite_dns_txid_and_ttls, ResponseCacheability};
use crate::rules::mix64;
use serde::{Deserialize, Serialize};

const WAYS: usize = 4;
const NS_PER_SEC: u64 = 1_000_000_000;

/// Monotonic Doze-safe clock using `CLOCK_BOOTTIME` on Linux/Android so DNS TTLs
/// continue advancing accurately while the device is suspended in Deep Doze.
#[inline]
pub fn boottime_ns() -> u64 {
    #[cfg(any(target_os = "linux", target_os = "android"))]
    {
        let mut ts = libc::timespec {
            tv_sec: 0,
            tv_nsec: 0,
        };
        // SAFETY: `ts` is a valid mutable `libc::timespec` pointer.
        let rc = unsafe { libc::clock_gettime(libc::CLOCK_BOOTTIME, &mut ts) };
        if rc == 0 {
            return (ts.tv_sec as u64)
                .saturating_mul(NS_PER_SEC)
                .saturating_add(ts.tv_nsec as u64);
        }
    }

    use std::sync::OnceLock;
    use std::time::Instant;
    static EPOCH: OnceLock<Instant> = OnceLock::new();
    EPOCH.get_or_init(Instant::now).elapsed().as_nanos() as u64
}

/// Cache configuration parameters.
#[derive(Debug, Clone, Copy, Serialize, Deserialize)]
pub struct CacheConfig {
    pub enabled: bool,
    pub capacity: usize,
    pub min_ttl_sec: u32,
    pub max_ttl_sec: u32,
    pub negative_ttl_sec: u32,
    pub serve_stale_sec: u32,
}

impl Default for CacheConfig {
    fn default() -> Self {
        Self {
            enabled: true,
            capacity: 4096,
            min_ttl_sec: 30,
            max_ttl_sec: 86_400,
            negative_ttl_sec: 60,
            serve_stale_sec: 30,
        }
    }
}

/// Lookup key preventing cross-contamination across QNAME, QTYPE, QCLASS, DO, and CD.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CacheKey<'a> {
    pub qname_lower: &'a [u8],
    pub qtype: u16,
    pub qclass: u16,
    pub edns_do: bool,
    pub cd: bool,
}

impl<'a> CacheKey<'a> {
    #[inline]
    fn key_flags(&self) -> u8 {
        (self.edns_do as u8) | ((self.cd as u8) << 1)
    }

    #[inline]
    fn hash(&self) -> u64 {
        let mut acc: u64 = 0x9e37_79b9_7f4a_7c15
            ^ ((self.qtype as u64) << 16)
            ^ (self.qclass as u64)
            ^ ((self.key_flags() as u64) << 32);
        for &b in self.qname_lower {
            let c = if b.wrapping_sub(b'A') <= 25 {
                b + 32
            } else {
                b
            };
            acc = acc.wrapping_mul(0x517c_c1b7_2722_0a95) ^ (c as u64);
        }
        let h = mix64(acc ^ (self.qname_lower.len() as u64));
        if h == 0 { 1 } else { h }
    }
}

/// Outcome of a cache lookup into caller's output buffer.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CacheHit {
    Miss,
    Fresh { len: usize, is_negative: bool },
    StaleNeedsRefresh { len: usize, is_negative: bool },
}

#[derive(Default)]
struct CacheWay {
    hash: u64, // 0 = empty
    qtype: u16,
    qclass: u16,
    key_flags: u8,
    is_negative: bool,
    qname_len: u16,
    inserted_ns: u64,
    expires_ns: u64,
    stale_until_ns: u64,
    last_used: u64,
    /// Single compact buffer storing `[qname_lower | wire_dns_response]` (reused in place).
    data: Vec<u8>,
}

impl CacheWay {
    #[inline]
    fn matches(&self, key: &CacheKey<'_>, hash: u64) -> bool {
        if self.hash != hash
            || self.qtype != key.qtype
            || self.qclass != key.qclass
            || self.key_flags != key.key_flags()
            || (self.qname_len as usize) != key.qname_lower.len()
        {
            return false;
        }
        let stored = &self.data[..self.qname_len as usize];
        stored.eq_ignore_ascii_case(key.qname_lower)
    }

    #[inline]
    fn wire_response(&self) -> &[u8] {
        &self.data[self.qname_len as usize..]
    }
}

/// Fixed-capacity 4-way set-associative DNS response cache.
pub struct DnsCache {
    config: CacheConfig,
    sets: Vec<[CacheWay; WAYS]>,
    set_mask: usize,
    tick: u64,
    hits: u64,
    negative_hits: u64,
    stale_hits: u64,
    misses: u64,
}

impl DnsCache {
    pub fn new(config: CacheConfig) -> Self {
        let num_sets = (config.capacity.max(WAYS) / WAYS).max(1).next_power_of_two();
        let mut sets = Vec::with_capacity(num_sets);
        for _ in 0..num_sets {
            sets.push(Default::default());
        }
        Self {
            config,
            sets,
            set_mask: num_sets - 1,
            tick: 0,
            hits: 0,
            negative_hits: 0,
            stale_hits: 0,
            misses: 0,
        }
    }

    pub fn config(&self) -> CacheConfig {
        self.config
    }

    pub fn update_config(&mut self, config: CacheConfig) {
        let old_sets = self.sets.len();
        let new_sets = (config.capacity.max(WAYS) / WAYS).max(1).next_power_of_two();
        self.config = config;
        if !config.enabled {
            self.clear();
        } else if new_sets != old_sets {
            *self = Self::new(config);
        }
    }

    pub fn clear(&mut self) {
        for set in &mut self.sets {
            for way in set.iter_mut() {
                way.hash = 0;
                way.data.clear();
            }
        }
    }

    #[inline]
    pub fn stats(&self) -> (u64, u64, u64, u64) {
        (self.hits, self.negative_hits, self.stale_hits, self.misses)
    }

    /// Look up `key` at `now_ns` (`CLOCK_BOOTTIME`), writing the TXID-rewritten and
    /// TTL-decremented DNS wire response directly into `out_buf` with zero heap allocations.
    pub fn lookup_into(
        &mut self,
        key: &CacheKey<'_>,
        client_txid: u16,
        now_ns: u64,
        out_buf: &mut [u8],
    ) -> CacheHit {
        if !self.config.enabled {
            self.misses += 1;
            return CacheHit::Miss;
        }
        let h = key.hash();
        let set_idx = (h as usize) & self.set_mask;
        self.tick = self.tick.wrapping_add(1);
        let tick = self.tick;

        let set = &mut self.sets[set_idx];
        for way in set.iter_mut() {
            if way.matches(key, h) {
                if now_ns < way.expires_ns {
                    let wire = way.wire_response();
                    let wire_len = wire.len();
                    if wire_len > out_buf.len() {
                        self.misses += 1;
                        return CacheHit::Miss;
                    }
                    out_buf[..wire_len].copy_from_slice(wire);
                    let elapsed_sec = (now_ns.saturating_sub(way.inserted_ns) / NS_PER_SEC) as u32;
                    rewrite_dns_txid_and_ttls(
                        &mut out_buf[..wire_len],
                        client_txid,
                        elapsed_sec,
                        None,
                    );
                    way.last_used = tick;
                    let is_negative = way.is_negative;
                    self.hits += 1;
                    if is_negative {
                        self.negative_hits += 1;
                    }
                    return CacheHit::Fresh {
                        len: wire_len,
                        is_negative,
                    };
                } else if now_ns < way.stale_until_ns {
                    let wire = way.wire_response();
                    let wire_len = wire.len();
                    if wire_len > out_buf.len() {
                        self.misses += 1;
                        return CacheHit::Miss;
                    }
                    out_buf[..wire_len].copy_from_slice(wire);
                    // RFC 8767: serve stale with short TTL (1s) and trigger background refresh.
                    rewrite_dns_txid_and_ttls(&mut out_buf[..wire_len], client_txid, 0, Some(1));
                    way.last_used = tick;
                    let is_negative = way.is_negative;
                    self.hits += 1;
                    self.stale_hits += 1;
                    if is_negative {
                        self.negative_hits += 1;
                    }
                    return CacheHit::StaleNeedsRefresh {
                        len: wire_len,
                        is_negative,
                    };
                } else {
                    // Fully expired past serve-stale window.
                    way.hash = 0;
                    self.misses += 1;
                    return CacheHit::Miss;
                }
            }
        }

        self.misses += 1;
        CacheHit::Miss
    }

    /// Inspect and cache a validated DNS wire response (positive or negative NXDOMAIN/NODATA).
    /// Returns `true` if cached.
    pub fn insert(&mut self, key: &CacheKey<'_>, wire_response: &[u8], now_ns: u64) -> bool {
        if !self.config.enabled || wire_response.len() < 12 || wire_response.len() > 4096 {
            return false;
        }
        if key.qname_lower.len() > 255 {
            return false;
        }

        let (effective_ttl, is_negative) = match extract_response_ttl(wire_response) {
            ResponseCacheability::Positive { min_ttl } => {
                if min_ttl == 0 && self.config.min_ttl_sec == 0 {
                    return false;
                }
                let ttl = min_ttl.clamp(self.config.min_ttl_sec, self.config.max_ttl_sec);
                if ttl == 0 {
                    return false;
                }
                (ttl, false)
            }
            ResponseCacheability::NegativeNxDomain { soa_ttl }
            | ResponseCacheability::NegativeNoData { soa_ttl } => {
                if self.config.negative_ttl_sec == 0 {
                    return false;
                }
                let raw = soa_ttl.unwrap_or(self.config.negative_ttl_sec);
                let ttl = raw
                    .min(self.config.negative_ttl_sec)
                    .min(self.config.max_ttl_sec);
                if ttl == 0 {
                    return false;
                }
                (ttl, true)
            }
            ResponseCacheability::Uncacheable => return false,
        };

        let h = key.hash();
        let set_idx = (h as usize) & self.set_mask;
        self.tick = self.tick.wrapping_add(1);
        let tick = self.tick;

        let set = &mut self.sets[set_idx];

        // 1. Update in place if same key already exists.
        // 2. Otherwise pick empty or expired way.
        // 3. Otherwise evict LRU way in the 4-way set.
        let mut victim = 0usize;
        let mut found_empty = false;
        let mut oldest_tick = u64::MAX;

        for (i, way) in set.iter().enumerate() {
            if way.matches(key, h) {
                victim = i;
                break;
            }
            if !found_empty && (way.hash == 0 || now_ns >= way.stale_until_ns) {
                victim = i;
                found_empty = true;
            } else if !found_empty && way.last_used < oldest_tick {
                oldest_tick = way.last_used;
                victim = i;
            }
        }

        let way = &mut set[victim];
        way.hash = h;
        way.qtype = key.qtype;
        way.qclass = key.qclass;
        way.key_flags = key.key_flags();
        way.is_negative = is_negative;
        way.qname_len = key.qname_lower.len() as u16;
        way.inserted_ns = now_ns;
        way.expires_ns = now_ns.saturating_add((effective_ttl as u64).saturating_mul(NS_PER_SEC));
        way.stale_until_ns = way
            .expires_ns
            .saturating_add((self.config.serve_stale_sec as u64).saturating_mul(NS_PER_SEC));
        way.last_used = tick;

        way.data.clear();
        way.data.reserve(key.qname_lower.len() + wire_response.len());
        for &b in key.qname_lower {
            way.data.push(if b.wrapping_sub(b'A') <= 25 {
                b + 32
            } else {
                b
            });
        }
        way.data.extend_from_slice(wire_response);
        true
    }
}

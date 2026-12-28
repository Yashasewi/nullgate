//! Bounded, zero-allocation hot-path DNS telemetry & analytics ring buffer.
//!
//! Stores real domain strings inside a fixed circular byte slab (no unbounded heap growth,
//! no hash-only limitation) and serializes batched JSON matching `docs/JNI_CONTRACT.md`.

use crate::packet::{DNS_TYPE_A, DNS_TYPE_AAAA, DNS_TYPE_HTTPS};
use serde::Serialize;
use std::collections::HashMap;
use std::time::{SystemTime, UNIX_EPOCH};

/// Outcome of a handled DNS query.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum QueryOutcome {
    Blocked,
    Cached,
    NegativeCached,
    Allowed,
    Error,
}

impl QueryOutcome {
    #[inline]
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Blocked => "blocked",
            Self::Cached => "cached",
            Self::NegativeCached => "negative_cached",
            Self::Allowed => "allowed",
            Self::Error => "error",
        }
    }
}

#[derive(Clone, Copy)]
struct EventSlot {
    ts_ms: u64,
    domain_off: u32,
    domain_len: u16,
    qtype: u16,
    outcome: QueryOutcome,
    list_id: i32,
    latency_us: u32,
    uid: i32,
}

impl Default for EventSlot {
    fn default() -> Self {
        Self {
            ts_ms: 0,
            domain_off: 0,
            domain_len: 0,
            qtype: 0,
            outcome: QueryOutcome::Allowed,
            list_id: -1,
            latency_us: 0,
            uid: -1,
        }
    }
}

#[derive(Default, Clone, Copy)]
struct HourlyBucket {
    epoch_hour: u64,
    blocked: u64,
    cached: u64,
    allowed: u64,
}

/// Fixed-capacity telemetry store with compact circular domain string slab.
pub struct AnalyticsStore {
    total_queries: u64,
    blocked_queries: u64,
    cached_queries: u64,
    negative_cached_queries: u64,
    allowed_queries: u64,
    upstream_errors: u64,

    // 7-bucket microsecond latency histogram:
    // [0]: <50us, [1]: 50..250us, [2]: 250..1000us, [3]: 1..10ms,
    // [4]: 10..50ms, [5]: 50..200ms, [6]: >=200ms
    latency_buckets: [u64; 7],

    qtype_a: u64,
    qtype_aaaa: u64,
    qtype_https: u64,
    qtype_other: u64,

    list_hits: HashMap<u16, u64>,
    hourly: [HourlyBucket; 24],

    // Fixed circular event ring + fixed circular domain string slab.
    events: Vec<EventSlot>,
    cap: usize,
    head: usize,
    len: usize,

    slab: Vec<u8>,
    slab_write: usize,
}

impl AnalyticsStore {
    pub fn new(ring_capacity: usize) -> Self {
        let cap = ring_capacity.clamp(64, 65_536);
        let slab_size = (cap * 64).max(4096);
        Self {
            total_queries: 0,
            blocked_queries: 0,
            cached_queries: 0,
            negative_cached_queries: 0,
            allowed_queries: 0,
            upstream_errors: 0,
            latency_buckets: [0; 7],
            qtype_a: 0,
            qtype_aaaa: 0,
            qtype_https: 0,
            qtype_other: 0,
            list_hits: HashMap::with_capacity(32),
            hourly: [HourlyBucket::default(); 24],
            events: vec![EventSlot::default(); cap],
            cap,
            head: 0,
            len: 0,
            slab: vec![0u8; slab_size],
            slab_write: 0,
        }
    }

    #[inline]
    pub fn total_queries(&self) -> u64 {
        self.total_queries
    }

    #[inline]
    pub fn blocked_queries(&self) -> u64 {
        self.blocked_queries
    }

    #[inline]
    pub fn cached_queries(&self) -> u64 {
        self.cached_queries
    }

    #[inline]
    pub fn negative_cached_queries(&self) -> u64 {
        self.negative_cached_queries
    }

    #[inline]
    pub fn upstream_errors(&self) -> u64 {
        self.upstream_errors
    }

    /// Record a completed DNS query in O(1) time with zero heap allocations on the hot path.
    pub fn record(
        &mut self,
        domain: &[u8],
        qtype: u16,
        outcome: QueryOutcome,
        list_id: Option<u16>,
        latency_us: u32,
        uid: i32,
    ) {
        let ts_ms = unix_now_ms();
        self.record_at(ts_ms, domain, qtype, outcome, list_id, latency_us, uid);
    }

    /// Deterministic timestamp variant of `record` (also convenient for unit tests).
    #[allow(clippy::too_many_arguments)]
    pub fn record_at(
        &mut self,
        ts_ms: u64,
        domain: &[u8],
        qtype: u16,
        outcome: QueryOutcome,
        list_id: Option<u16>,
        latency_us: u32,
        uid: i32,
    ) {
        self.total_queries += 1;

        let epoch_hour = ts_ms / 3_600_000;
        let h_idx = (epoch_hour % 24) as usize;
        if self.hourly[h_idx].epoch_hour != epoch_hour {
            self.hourly[h_idx] = HourlyBucket {
                epoch_hour,
                blocked: 0,
                cached: 0,
                allowed: 0,
            };
        }

        match outcome {
            QueryOutcome::Blocked => {
                self.blocked_queries += 1;
                self.hourly[h_idx].blocked += 1;
                if let Some(id) = list_id {
                    *self.list_hits.entry(id).or_insert(0) += 1;
                }
            }
            QueryOutcome::Cached => {
                self.cached_queries += 1;
                self.hourly[h_idx].cached += 1;
            }
            QueryOutcome::NegativeCached => {
                self.cached_queries += 1;
                self.negative_cached_queries += 1;
                self.hourly[h_idx].cached += 1;
            }
            QueryOutcome::Allowed => {
                self.allowed_queries += 1;
                self.hourly[h_idx].allowed += 1;
            }
            QueryOutcome::Error => {
                self.upstream_errors += 1;
            }
        }

        match qtype {
            DNS_TYPE_A => self.qtype_a += 1,
            DNS_TYPE_AAAA => self.qtype_aaaa += 1,
            DNS_TYPE_HTTPS => self.qtype_https += 1,
            _ => self.qtype_other += 1,
        }

        let bucket = latency_bucket_index(latency_us);
        self.latency_buckets[bucket] += 1;

        // Write domain bytes into the fixed circular slab, evicting oldest events if overlapped.
        let dlen = domain.len().min(253);
        let slab_len = self.slab.len();
        if self.slab_write + dlen > slab_len {
            self.slab_write = 0;
        }
        let write_start = self.slab_write;
        let write_end = write_start + dlen;

        // Drop oldest events if ring is full or their domain bytes overlap [write_start..write_end).
        if self.len == self.cap {
            self.head = (self.head + 1) % self.cap;
            self.len -= 1;
        }
        while self.len > 0 {
            let oldest = self.events[self.head];
            let o_start = oldest.domain_off as usize;
            let o_end = o_start + (oldest.domain_len as usize);
            if o_start < write_end && write_start < o_end {
                self.head = (self.head + 1) % self.cap;
                self.len -= 1;
            } else {
                break;
            }
        }

        self.slab[write_start..write_end].copy_from_slice(&domain[..dlen]);
        self.slab_write = write_end;

        let tail = (self.head + self.len) % self.cap;
        self.events[tail] = EventSlot {
            ts_ms,
            domain_off: write_start as u32,
            domain_len: dlen as u16,
            qtype,
            outcome,
            list_id: list_id.map(|id| id as i32).unwrap_or(-1),
            latency_us,
            uid,
        };
        self.len += 1;
    }

    /// Drain up to `max_events` pending events and return the complete batched telemetry
    /// JSON payload matching `docs/JNI_CONTRACT.md`.
    pub fn drain_batch_json(
        &mut self,
        max_events: usize,
        db_rules: usize,
        db_mmap_bytes: usize,
        list_names: &[(u16, String)],
    ) -> String {
        let take = self.len.min(max_events);
        let mut drained = Vec::with_capacity(take);

        for _ in 0..take {
            let slot = self.events[self.head];
            self.head = (self.head + 1) % self.cap;
            self.len -= 1;

            let off = slot.domain_off as usize;
            let end = off + (slot.domain_len as usize);
            let domain = String::from_utf8_lossy(&self.slab[off..end]).into_owned();
            let list_name = if slot.list_id >= 0 {
                lookup_list_name(list_names, slot.list_id as u16)
            } else {
                String::new()
            };

            drained.push(EventJson {
                ts_ms: slot.ts_ms,
                domain,
                qtype: slot.qtype,
                outcome: slot.outcome.as_str(),
                list_id: slot.list_id,
                list_name,
                latency_us: slot.latency_us,
                uid: slot.uid,
            });
        }

        let mut list_hits_vec: Vec<ListHitJson> = self
            .list_hits
            .iter()
            .map(|(&id, &hits)| ListHitJson {
                id,
                name: lookup_list_name(list_names, id),
                hits,
            })
            .collect();
        list_hits_vec.sort_by(|a, b| b.hits.cmp(&a.hits).then_with(|| a.id.cmp(&b.id)));

        let hourly_24h: Vec<HourlyJson> = self
            .hourly
            .iter()
            .enumerate()
            .map(|(hour, b)| HourlyJson {
                hour: hour as u8,
                blocked: b.blocked,
                cached: b.cached,
                allowed: b.allowed,
            })
            .collect();

        let payload = AnalyticsBatchJson {
            total_queries: self.total_queries,
            blocked_queries: self.blocked_queries,
            cached_queries: self.cached_queries,
            negative_cached_queries: self.negative_cached_queries,
            allowed_queries: self.allowed_queries,
            upstream_errors: self.upstream_errors,
            db_rules,
            db_mmap_bytes,
            process_rss_kib: read_process_rss_kib(),
            latency_buckets: self.latency_buckets,
            qtype_counts: QtypeCountsJson {
                a: self.qtype_a,
                aaaa: self.qtype_aaaa,
                https: self.qtype_https,
                other: self.qtype_other,
            },
            list_hits: list_hits_vec,
            hourly_24h,
            events: drained,
        };

        serde_json::to_string(&payload).unwrap_or_else(|_| "{}".to_string())
    }
}

#[inline]
fn latency_bucket_index(us: u32) -> usize {
    if us < 50 {
        0
    } else if us < 250 {
        1
    } else if us < 1_000 {
        2
    } else if us < 10_000 {
        3
    } else if us < 50_000 {
        4
    } else if us < 200_000 {
        5
    } else {
        6
    }
}

#[inline]
fn unix_now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn lookup_list_name(list_names: &[(u16, String)], id: u16) -> String {
    for (lid, name) in list_names {
        if *lid == id {
            return name.clone();
        }
    }
    format!("List {id}")
}

/// Read current process RSS in KiB from `/proc/self/status`.
pub fn read_process_rss_kib() -> u64 {
    read_proc_status_kib("VmRSS:")
}

/// Read current process Peak RSS (VmHWM) in KiB from `/proc/self/status`.
pub fn read_process_hwm_kib() -> u64 {
    read_proc_status_kib("VmHWM:")
}

fn read_proc_status_kib(key: &str) -> u64 {
    let Ok(content) = std::fs::read_to_string("/proc/self/status") else {
        return 0;
    };
    for line in content.lines() {
        if let Some(rest) = line.strip_prefix(key) {
            if let Some(num) = rest.split_whitespace().next() {
                return num.parse::<u64>().unwrap_or(0);
            }
        }
    }
    0
}

#[derive(Serialize)]
struct QtypeCountsJson {
    #[serde(rename = "A")]
    a: u64,
    #[serde(rename = "AAAA")]
    aaaa: u64,
    #[serde(rename = "HTTPS")]
    https: u64,
    #[serde(rename = "OTHER")]
    other: u64,
}

#[derive(Serialize)]
struct ListHitJson {
    id: u16,
    name: String,
    hits: u64,
}

#[derive(Serialize)]
struct HourlyJson {
    hour: u8,
    blocked: u64,
    cached: u64,
    allowed: u64,
}

#[derive(Serialize)]
struct EventJson<'a> {
    ts_ms: u64,
    domain: String,
    qtype: u16,
    outcome: &'a str,
    list_id: i32,
    list_name: String,
    latency_us: u32,
    uid: i32,
}

#[derive(Serialize)]
struct AnalyticsBatchJson<'a> {
    total_queries: u64,
    blocked_queries: u64,
    cached_queries: u64,
    negative_cached_queries: u64,
    allowed_queries: u64,
    upstream_errors: u64,
    db_rules: usize,
    db_mmap_bytes: usize,
    process_rss_kib: u64,
    latency_buckets: [u64; 7],
    qtype_counts: QtypeCountsJson,
    list_hits: Vec<ListHitJson>,
    hourly_24h: Vec<HourlyJson>,
    events: Vec<EventJson<'a>>,
}

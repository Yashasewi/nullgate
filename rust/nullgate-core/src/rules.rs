//! Compact, zero-allocation DNS domain rule engine.
//!
//! Data layout (shared identically by `OwnedRuleDb` and `MappedRuleDb`):
//! - `arena`: flat byte slab storing per unique domain:
//!   `[exact_list_id: u16 LE][wild_list_id: u16 LE][lowercase domain bytes]`
//!   Keeping the 4-byte attribution header inline on the exact same cache line as the
//!   domain string eliminates a separate `list_ids` array (saving ~2.3 MiB RAM) AND
//!   eliminates an extra L3/DRAM cache miss on every matched lookup while keeping
//!   `exact_list_id` and `wild_list_id` 100% independent!
//! - `slots`: 8-byte open-addressing fingerprinted hash table:
//!   - bits  0..32: arena byte offset (`u32`)
//!   - bits 32..40: domain length (`u8`); `0` denotes an empty slot
//!   - bits 40..42: exact state (`0=None, 1=Deny, 2=Allow, 3=Exception`)
//!   - bits 42..44: wildcard state (`0=None, 1=Deny, 2=Allow, 3=Exception`)
//!   - bits 44..48: reserved (`0`)
//!   - bits 48..64: 16-bit hash fingerprint (`(hash >> 48) as u16`)
//! - `bloom`: L2-hot single-word 3-bit blocked Bloom filter (`u64` words).

use serde::{Deserialize, Serialize};
use std::fs;
use std::io;
use std::path::Path;

pub const NO_LIST_ID: u16 = u16::MAX;
const ARENA_HDR_LEN: usize = 4;

const STATE_NONE: u8 = 0;
const STATE_DENY: u8 = 1;
const STATE_ALLOW: u8 = 2;
const STATE_EXCEPTION: u8 = 3; // Sticky ABP @@|| or custom allow exception

const HASH_INIT: u64 = 0x9e37_79b9_7f4a_7c15;
const HASH_MUL: u64 = 0x517c_c1b7_2722_0a95;

#[inline(always)]
pub(crate) fn mix64(mut x: u64) -> u64 {
    x ^= x >> 30;
    x = x.wrapping_mul(0xbf58_476d_1ce4_e5b9);
    x ^= x >> 27;
    x = x.wrapping_mul(0x94d0_49bb_1331_11eb);
    x ^ (x >> 31)
}

#[inline(always)]
fn hash_step(acc: u64, byte_lower: u8) -> u64 {
    acc.wrapping_mul(HASH_MUL) ^ (byte_lower as u64)
}

#[inline(always)]
pub(crate) fn hash_domain_lower(domain: &[u8]) -> u64 {
    let mut acc = HASH_INIT;
    let mut i = domain.len();
    while i > 0 {
        i -= 1;
        acc = hash_step(acc, unsafe { *domain.get_unchecked(i) });
    }
    mix64(acc ^ (domain.len() as u64))
}

#[inline(always)]
fn bloom_bits(h: u64) -> u64 {
    let b1 = (h >> 24) & 63;
    let b2 = (h >> 30) & 63;
    let b3 = (h >> 36) & 63;
    (1u64 << b1) | (1u64 << b2) | (1u64 << b3)
}

#[inline(always)]
fn slot_offset(slot: u64) -> usize {
    (slot & 0xFFFF_FFFF) as usize
}

#[inline(always)]
fn slot_len(slot: u64) -> usize {
    ((slot >> 32) & 0xFF) as usize
}

#[inline(always)]
fn slot_exact_state(slot: u64) -> u8 {
    ((slot >> 40) & 0x03) as u8
}

#[inline(always)]
fn slot_wild_state(slot: u64) -> u8 {
    ((slot >> 42) & 0x03) as u8
}

#[inline(always)]
fn slot_fp(slot: u64) -> u16 {
    (slot >> 48) as u16
}

#[inline(always)]
fn pack_slot(offset: u32, len: u8, exact_state: u8, wild_state: u8, fp: u16) -> u64 {
    (offset as u64)
        | ((len as u64) << 32)
        | (((exact_state & 0x03) as u64) << 40)
        | (((wild_state & 0x03) as u64) << 42)
        | ((fp as u64) << 48)
}

#[inline(always)]
fn read_exact_list_id(arena: &[u8], off: usize) -> Option<u16> {
    let id = u16::from_le_bytes([arena[off], arena[off + 1]]);
    if id == NO_LIST_ID { None } else { Some(id) }
}

#[inline(always)]
fn read_wild_list_id(arena: &[u8], off: usize) -> Option<u16> {
    let id = u16::from_le_bytes([arena[off + 2], arena[off + 3]]);
    if id == NO_LIST_ID { None } else { Some(id) }
}

#[inline(always)]
fn write_exact_list_id(arena: &mut [u8], off: usize, id: u16) {
    let b = id.to_le_bytes();
    arena[off] = b[0];
    arena[off + 1] = b[1];
}

#[inline(always)]
fn write_wild_list_id(arena: &mut [u8], off: usize, id: u16) {
    let b = id.to_le_bytes();
    arena[off + 2] = b[0];
    arena[off + 3] = b[1];
}

#[inline(always)]
fn eq_query_lower(query: &[u8], arena_lower: &[u8]) -> bool {
    let n = query.len();
    if n != arena_lower.len() {
        return false;
    }
    // Fast word/slice check for the overwhelmingly common already-lowercase query path.
    if query == arena_lower {
        return true;
    }
    let mut i = 0;
    while i < n {
        let q = unsafe { *query.get_unchecked(i) };
        let a = unsafe { *arena_lower.get_unchecked(i) };
        let ql = if q.wrapping_sub(b'A') <= 25 { q + 32 } else { q };
        if ql != a {
            return false;
        }
        i += 1;
    }
    true
}

/// Filter list or rule action.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum RuleAction {
    Deny,
    Allow,
}

/// Specification for one filter list file during compilation.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ListSpec {
    pub id: u16,
    pub name: String,
    pub path: String,
    pub action: RuleAction,
}

/// Specification for one user custom rule.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CustomRuleSpec {
    pub domain: String,
    pub action: RuleAction,
    #[serde(default)]
    pub wildcard: bool,
}

/// Top-level compilation specification matching JNI `nativeCompileLists`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CompileSpec {
    #[serde(default)]
    pub lists: Vec<ListSpec>,
    #[serde(default)]
    pub custom_rules: Vec<CustomRuleSpec>,
}

/// Result of a domain lookup against `RuleDb`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct LookupResult {
    pub matched: bool,
    pub blocked: bool,
    pub wildcard: bool,
    pub list_id: Option<u16>,
}

impl LookupResult {
    pub const UNMATCHED: Self = Self {
        matched: false,
        blocked: false,
        wildcard: false,
        list_id: None,
    };
}

/// Borrowed zero-copy view over either `OwnedRuleDb` or `MappedRuleDb`.
#[derive(Clone, Copy)]
pub struct RuleDbView<'a> {
    pub slots: &'a [u64],
    pub bloom: &'a [u64],
    pub arena: &'a [u8],
    pub has_single_label_rules: bool,
    pub entry_count: usize,
    pub rule_count: usize,
    pub list_names: &'a [(u16, String)],
}

impl<'a> RuleDbView<'a> {
    /// Look up the name for a given `list_id`.
    #[inline]
    pub fn list_name(&self, id: u16) -> Option<&'a str> {
        for (lid, name) in self.list_names {
            if *lid == id {
                return Some(name.as_str());
            }
        }
        None
    }

    #[inline(always)]
    fn probe_slot(
        &self,
        suffix: &[u8],
        h: u64,
        is_exact_full: bool,
    ) -> Option<LookupResult> {
        let slots = self.slots;
        let slot_mask = slots.len() - 1;
        let arena = self.arena;
        let suffix_len = suffix.len();
        let fp = (h >> 48) as u16;
        let mut idx = (h as usize) & slot_mask;

        loop {
            let slot = unsafe { *slots.get_unchecked(idx) };
            let slen = slot_len(slot);
            if slen == 0 {
                return None;
            }
            if slen == suffix_len && slot_fp(slot) == fp {
                let off = slot_offset(slot);
                let dom_start = off + ARENA_HDR_LEN;
                if eq_query_lower(suffix, &arena[dom_start..dom_start + slen]) {
                    if is_exact_full {
                        let estate = slot_exact_state(slot);
                        if estate != STATE_NONE {
                            return Some(LookupResult {
                                matched: true,
                                blocked: estate == STATE_DENY,
                                wildcard: false,
                                list_id: read_exact_list_id(arena, off),
                            });
                        }
                    }
                    let wstate = slot_wild_state(slot);
                    if wstate != STATE_NONE {
                        return Some(LookupResult {
                            matched: true,
                            blocked: wstate == STATE_DENY,
                            wildcard: true,
                            list_id: read_wild_list_id(arena, off),
                        });
                    }
                    return None;
                }
            }
            idx = (idx + 1) & slot_mask;
        }
    }

    /// Zero-allocation, single-pass right-to-left suffix hashing + parallel Bloom filtering
    /// + most-specific-first early exit!
    ///
    /// Precedence:
    /// 1. More-specific suffixes override less-specific parent suffixes.
    /// 2. At the same domain, exact rules override wildcard rules.
    /// 3. Wildcard rules match both the domain itself and all subdomains
    ///    (including single-label TLD wildcards such as `||zip^` -> `foo.zip`).
    #[inline]
    pub fn lookup(&self, domain: &[u8]) -> LookupResult {
        if self.entry_count == 0 || self.slots.is_empty() || self.bloom.is_empty() {
            return LookupResult::UNMATCHED;
        }

        let mut start = 0usize;
        let mut end = domain.len();
        while end > start && domain[end - 1] == b'.' {
            end -= 1;
        }
        while start < end && domain[start] == b'.' {
            start += 1;
        }
        let d = &domain[start..end];
        let len = d.len();
        if len == 0 || len > 253 {
            return LookupResult::UNMATCHED;
        }

        // Single-pass right-to-left hash of all candidate suffixes into a tiny stack buffer.
        let mut cand_start = [0u8; 16];
        let mut cand_hash = [0u64; 16];
        let mut count = 0usize;

        let check_tld = self.has_single_label_rules;
        let mut acc = HASH_INIT;
        let mut seen_dot = false;
        let mut i = len;

        while i > 0 {
            i -= 1;
            let raw = unsafe { *d.get_unchecked(i) };
            let c = if raw.wrapping_sub(b'A') <= 25 {
                raw + 32
            } else {
                raw
            };
            acc = hash_step(acc, c);

            if raw == b'.' {
                seen_dot = true;
                continue;
            }

            if i == 0 || unsafe { *d.get_unchecked(i - 1) } == b'.' {
                if !seen_dot && i > 0 && !check_tld {
                    continue;
                }
                let h = mix64(acc ^ ((len - i) as u64));
                if count < 16 {
                    cand_start[count] = i as u8;
                    cand_hash[count] = h;
                    count += 1;
                } else {
                    return self.lookup_deep_fallback(d);
                }
            }
        }

        // Batch all Bloom probes together to exploit CPU Memory-Level Parallelism (MLP).
        let bloom = self.bloom;
        let bloom_mask = bloom.len() - 1;
        let mut hit_mask = 0u16;
        let mut k = 0usize;
        while k < count {
            let h = unsafe { *cand_hash.get_unchecked(k) };
            let bword = unsafe { *bloom.get_unchecked((h as usize) & bloom_mask) };
            let bmask = bloom_bits(h);
            if (bword & bmask) == bmask {
                hit_mask |= 1u16 << k;
            }
            k += 1;
        }

        if hit_mask == 0 {
            return LookupResult::UNMATCHED;
        }

        // Probe ONLY Bloom-matching suffixes from MOST-SPECIFIC down to LEAST-SPECIFIC:
        // first match is guaranteed highest precedence -> immediate early exit!
        while hit_mask != 0 {
            let top = (15 - hit_mask.leading_zeros()) as usize;
            hit_mask &= !(1u16 << top);
            let off = unsafe { *cand_start.get_unchecked(top) } as usize;
            let h = unsafe { *cand_hash.get_unchecked(top) };
            if let Some(res) = self.probe_slot(&d[off..len], h, off == 0) {
                return res;
            }
        }

        LookupResult::UNMATCHED
    }

    #[cold]
    fn lookup_deep_fallback(&self, d: &[u8]) -> LookupResult {
        let len = d.len();
        let bloom = self.bloom;
        let bloom_mask = bloom.len() - 1;
        let check_tld = self.has_single_label_rules;

        let mut best = LookupResult::UNMATCHED;
        let mut acc = HASH_INIT;
        let mut seen_dot = false;
        let mut i = len;

        while i > 0 {
            i -= 1;
            let raw = d[i];
            let c = if raw.wrapping_sub(b'A') <= 25 {
                raw + 32
            } else {
                raw
            };
            acc = hash_step(acc, c);
            if raw == b'.' {
                seen_dot = true;
                continue;
            }
            if i == 0 || d[i - 1] == b'.' {
                if !seen_dot && i > 0 && !check_tld {
                    continue;
                }
                let h = mix64(acc ^ ((len - i) as u64));
                let bword = bloom[(h as usize) & bloom_mask];
                let bmask = bloom_bits(h);
                if (bword & bmask) == bmask {
                    if let Some(res) = self.probe_slot(&d[i..len], h, i == 0) {
                        best = res;
                    }
                }
            }
        }
        best
    }

    #[inline]
    pub fn is_blocked(&self, domain: &[u8]) -> bool {
        self.lookup(domain).blocked
    }
}

/// Owned in-memory rule database.
#[derive(Debug, Clone)]
pub struct OwnedRuleDb {
    pub(crate) slots: Vec<u64>,
    pub(crate) bloom: Vec<u64>,
    pub(crate) arena: Vec<u8>,
    pub(crate) has_single_label_rules: bool,
    pub(crate) entry_count: usize,
    pub(crate) rule_count: usize,
    pub(crate) list_names: Vec<(u16, String)>,
}

impl OwnedRuleDb {
    pub fn empty() -> Self {
        Self {
            slots: vec![0u64; 16],
            bloom: vec![0u64; 16],
            arena: Vec::new(),
            has_single_label_rules: false,
            entry_count: 0,
            rule_count: 0,
            list_names: Vec::new(),
        }
    }

    #[inline]
    pub fn as_view(&self) -> RuleDbView<'_> {
        RuleDbView {
            slots: &self.slots,
            bloom: &self.bloom,
            arena: &self.arena,
            has_single_label_rules: self.has_single_label_rules,
            entry_count: self.entry_count,
            rule_count: self.rule_count,
            list_names: &self.list_names,
        }
    }

    #[inline]
    pub fn lookup(&self, domain: &[u8]) -> LookupResult {
        self.as_view().lookup(domain)
    }

    #[inline]
    pub fn entry_count(&self) -> usize {
        self.entry_count
    }

    #[inline]
    pub fn rule_count(&self) -> usize {
        self.rule_count
    }

    pub fn heap_bytes(&self) -> usize {
        self.slots.capacity() * std::mem::size_of::<u64>()
            + self.bloom.capacity() * std::mem::size_of::<u64>()
            + self.arena.capacity()
    }
}

/// Zero-copy span referencing a validated domain inside the raw file buffer.
#[derive(Debug, Clone, Copy)]
struct ParsedSpan {
    offset: u32,
    len: u8,
    flags: u8, // bit 0 = wildcard, bit 1 = is_exception, bit 2 = has_upper, bit 3 = is_single_label
    hash: u64,
}

const SPAN_WILDCARD: u8 = 1 << 0;
const SPAN_EXCEPTION: u8 = 1 << 1;
const SPAN_HAS_UPPER: u8 = 1 << 2;
const SPAN_SINGLE_LABEL: u8 = 1 << 3;

struct ParsedFile {
    list_id: u16,
    action: RuleAction,
    raw: Vec<u8>,
    spans: Vec<ParsedSpan>,
}

/// Validate a domain slice and compute its lowercase right-to-left hash in ONE zero-copy pass!
/// Returns `(trimmed_start_rel, len, hash, has_upper, has_dot)`.
#[inline]
fn validate_and_hash_domain(
    raw: &[u8],
    allow_single_label: bool,
    check_boilerplate: bool,
) -> Option<(usize, u8, u64, bool, bool)> {
    let mut s = 0usize;
    let mut e = raw.len();
    while s < e && (raw[s] <= b' ' || raw[s] == b'.') {
        s += 1;
    }
    while e > s && (raw[e - 1] <= b' ' || raw[e - 1] == b'.') {
        e -= 1;
    }
    let slice = &raw[s..e];
    let len = slice.len();
    if len == 0 || len > 253 {
        return None;
    }

    let mut has_dot = false;
    let mut has_upper = false;
    let mut all_digits_or_dot = true;
    let mut label_len = 0usize;
    let mut acc = HASH_INIT;

    let mut i = len;
    while i > 0 {
        i -= 1;
        let b = unsafe { *slice.get_unchecked(i) };
        if b == b'.' {
            if label_len == 0 || label_len > 63 {
                return None;
            }
            has_dot = true;
            label_len = 0;
            acc = hash_step(acc, b'.');
        } else if b.wrapping_sub(b'a') <= 25 || b == b'-' || b == b'_' {
            all_digits_or_dot = false;
            label_len += 1;
            acc = hash_step(acc, b);
        } else if b.wrapping_sub(b'0') <= 9 {
            label_len += 1;
            acc = hash_step(acc, b);
        } else if b.wrapping_sub(b'A') <= 25 {
            has_upper = true;
            all_digits_or_dot = false;
            label_len += 1;
            acc = hash_step(acc, b + 32);
        } else {
            return None;
        }
    }
    if label_len == 0 || label_len > 63 || all_digits_or_dot {
        return None;
    }
    if !has_dot && !allow_single_label {
        return None;
    }
    if check_boilerplate && is_boilerplate_host(slice) {
        return None;
    }

    let hash = mix64(acc ^ (len as u64));
    Some((s, len as u8, hash, has_upper, has_dot))
}

#[inline]
fn is_boilerplate_host(s: &[u8]) -> bool {
    if s.len() > 21 || s.is_empty() {
        return false;
    }
    match s[0] | 0x20 {
        b'l' => {
            s.eq_ignore_ascii_case(b"localhost")
                || s.eq_ignore_ascii_case(b"localhost.localdomain")
                || s.eq_ignore_ascii_case(b"local")
        }
        b'b' => s.eq_ignore_ascii_case(b"broadcasthost"),
        b'i' => {
            s.eq_ignore_ascii_case(b"ip6-localhost")
                || s.eq_ignore_ascii_case(b"ip6-loopback")
                || s.eq_ignore_ascii_case(b"ip6-localnet")
                || s.eq_ignore_ascii_case(b"ip6-mcastprefix")
                || s.eq_ignore_ascii_case(b"ip6-allnodes")
                || s.eq_ignore_ascii_case(b"ip6-allrouters")
                || s.eq_ignore_ascii_case(b"ip6-allhosts")
        }
        _ => false,
    }
}

fn abp_modifiers_dns_compatible(mods: &[u8]) -> bool {
    if mods.is_empty() {
        return true;
    }
    for part in mods.split(|&b| b == b',') {
        if part.is_empty() {
            continue;
        }
        if part.eq_ignore_ascii_case(b"important")
            || part.eq_ignore_ascii_case(b"all")
            || part.eq_ignore_ascii_case(b"document")
            || part.eq_ignore_ascii_case(b"doc")
        {
            continue;
        }
        return false;
    }
    true
}

#[inline]
fn trim_trailing_ws(mut s: &[u8]) -> &[u8] {
    while let Some(&b) = s.last() {
        if b == b' ' || b == b'\t' {
            s = &s[..s.len() - 1];
        } else {
            break;
        }
    }
    s
}

/// Zero-copy parallel-safe filter list parser: produces pre-hashed spans pointing directly
/// into `raw` (zero intermediate string copy!).
fn parse_list_owned(raw: Vec<u8>, list_id: u16, action: RuleAction) -> ParsedFile {
    let base_ptr = raw.as_ptr() as usize;
    let est_entries = (raw.len() / 22).max(64);
    let mut spans = Vec::with_capacity(est_entries);

    let mut push_span = |slice: &[u8],
                         allow_single: bool,
                         check_boiler: bool,
                         wildcard: bool,
                         is_exception: bool| {
        if let Some((rel, len, hash, has_upper, has_dot)) =
            validate_and_hash_domain(slice, allow_single, check_boiler)
        {
            let abs_off = (slice.as_ptr() as usize - base_ptr) + rel;
            if abs_off <= u32::MAX as usize {
                let mut flags = 0u8;
                if wildcard {
                    flags |= SPAN_WILDCARD;
                }
                if is_exception {
                    flags |= SPAN_EXCEPTION;
                }
                if has_upper {
                    flags |= SPAN_HAS_UPPER;
                }
                if !has_dot {
                    flags |= SPAN_SINGLE_LABEL;
                }
                spans.push(ParsedSpan {
                    offset: abs_off as u32,
                    len,
                    flags,
                    hash,
                });
            }
        }
    };

    for raw_line in raw.split(|&b| b == b'\n') {
        let mut line = raw_line;
        if let Some(&b'\r') = line.last() {
            line = &line[..line.len() - 1];
        }
        let mut s = 0;
        while s < line.len() && (line[s] == b' ' || line[s] == b'\t') {
            s += 1;
        }
        line = &line[s..];
        if line.is_empty() {
            continue;
        }
        let first = line[0];
        if first == b'#' || first == b'!' || first == b'[' {
            continue;
        }

        // Fast path 1: ABP block rule `||domain^`.
        if first == b'|' && line.len() >= 4 && line[1] == b'|' {
            let rest = &line[2..];
            if *rest.last().unwrap() == b'^' {
                push_span(&rest[..rest.len() - 1], true, false, true, false);
                continue;
            }
            if let Some(caret) = rest.iter().position(|&b| b == b'^') {
                let dom_part = &rest[..caret];
                let after = &rest[caret + 1..];
                let after_clean = match after.iter().position(|&b| b == b'#') {
                    Some(p) => &after[..p],
                    None => after,
                };
                let after_trim = trim_trailing_ws(after_clean);
                let mods_ok = if after_trim.is_empty() {
                    true
                } else if after_trim[0] == b'$' {
                    abp_modifiers_dns_compatible(&after_trim[1..])
                } else {
                    false
                };
                if mods_ok {
                    push_span(dom_part, true, false, true, false);
                }
            }
            continue;
        }

        // Fast path 2: Wildcard domain `*.domain`.
        if first == b'*' && line.len() >= 3 && line[1] == b'.' {
            let dom_part = match line[2..].iter().position(|&b| b == b'#') {
                Some(p) => &line[2..2 + p],
                None => &line[2..],
            };
            push_span(dom_part, true, false, true, false);
            continue;
        }

        // Fast path 3: ABP exception `@@||domain^` or `@@*.domain`.
        if first == b'@' && line.starts_with(b"@@") {
            let line = match line.iter().position(|&b| b == b'#') {
                Some(p) => trim_trailing_ws(&line[..p]),
                None => trim_trailing_ws(line),
            };
            if line.starts_with(b"@@||") {
                let rest = &line[4..];
                if let Some(caret) = rest.iter().position(|&b| b == b'^') {
                    let dom_part = &rest[..caret];
                    let after = &rest[caret + 1..];
                    let mods_ok = if after.is_empty() {
                        true
                    } else if after[0] == b'$' {
                        abp_modifiers_dns_compatible(&after[1..])
                    } else {
                        false
                    };
                    if mods_ok {
                        push_span(dom_part, true, false, true, true);
                    }
                }
            } else if line.starts_with(b"@@*.") {
                push_span(&line[4..], true, false, true, true);
            }
            continue;
        }

        // Strip inline '#' comment for hosts / plain domain lines.
        if let Some(pos) = line.iter().position(|&b| b == b'#') {
            line = &line[..pos];
        }
        line = trim_trailing_ws(line);
        if line.is_empty() {
            continue;
        }

        // 4. Hosts format: `<ip> <domain1> [domain2 ...]`
        if let Some(ws) = line.iter().position(|&b| b == b' ' || b == b'\t') {
            let ip_tok = &line[..ws];
            if matches!(
                ip_tok,
                b"0.0.0.0" | b"127.0.0.1" | b"::" | b"::0" | b"::1" | b"0::0"
            ) {
                let mut rest = &line[ws + 1..];
                while !rest.is_empty() {
                    let mut p = 0;
                    while p < rest.len() && (rest[p] == b' ' || rest[p] == b'\t') {
                        p += 1;
                    }
                    rest = &rest[p..];
                    if rest.is_empty() {
                        break;
                    }
                    let tok_end = rest
                        .iter()
                        .position(|&b| b == b' ' || b == b'\t')
                        .unwrap_or(rest.len());
                    let dom_part = &rest[..tok_end];
                    rest = &rest[tok_end..];
                    push_span(dom_part, false, true, false, false);
                }
            }
            continue;
        }

        // 5. Plain domain line.
        push_span(line, false, true, false, false);
    }

    ParsedFile {
        list_id,
        action,
        raw,
        spans,
    }
}

/// Incremental & batch builder for `OwnedRuleDb`.
pub struct RuleDbBuilder {
    slots: Vec<u64>,
    bloom: Vec<u64>,
    bloom_dirty: bool,
    arena: Vec<u8>,
    entry_count: usize,
    rule_count: usize,
    has_single_label_rules: bool,
    list_names: Vec<(u16, String)>,
}

impl RuleDbBuilder {
    pub fn with_capacity(expected_unique: usize, expected_arena_bytes: usize) -> Self {
        let cap = ((expected_unique.max(16) * 10) / 6).next_power_of_two();
        // 1 MiB 3-bit single-word blocked Bloom for ~470k rules (~0.37% FP rate!).
        let bloom_words = (expected_unique / 4)
            .max(16)
            .next_power_of_two()
            .min(1 << 18);
        Self {
            slots: vec![0u64; cap],
            bloom: vec![0u64; bloom_words],
            bloom_dirty: false,
            arena: Vec::with_capacity(expected_arena_bytes),
            entry_count: 0,
            rule_count: 0,
            has_single_label_rules: false,
            list_names: Vec::new(),
        }
    }

    pub fn new() -> Self {
        Self::with_capacity(1024, 32 * 1024)
    }

    pub fn register_list_name(&mut self, id: u16, name: String) {
        if let Some(existing) = self.list_names.iter_mut().find(|(lid, _)| *lid == id) {
            existing.1 = name;
        } else {
            self.list_names.push((id, name));
        }
    }

    fn grow(&mut self) {
        let new_cap = (self.slots.len() * 2).max(32);
        let mask = new_cap - 1;
        let mut new_slots = vec![0u64; new_cap];

        for &slot in &self.slots {
            let slen = slot_len(slot);
            if slen == 0 {
                continue;
            }
            let off = slot_offset(slot);
            let h = hash_domain_lower(&self.arena[off + ARENA_HDR_LEN..off + ARENA_HDR_LEN + slen]);
            let mut idx = (h as usize) & mask;
            while slot_len(new_slots[idx]) != 0 {
                idx = (idx + 1) & mask;
            }
            new_slots[idx] = slot;
        }

        self.slots = new_slots;
        self.bloom_dirty = true;
    }

    /// Insert a single validated domain span with precomputed hash.
    ///
    /// Sticky precedence rule:
    /// - When `force == false`, `STATE_DENY` NEVER overwrites `STATE_EXCEPTION`.
    /// - Exact and wildcard states AND inline `exact_list_id`/`wild_list_id` are 100% independent.
    #[inline]
    #[allow(clippy::too_many_arguments)]
    fn insert_prehashed(
        &mut self,
        domain_raw: &[u8],
        has_upper: bool,
        is_single_label: bool,
        hash: u64,
        wildcard: bool,
        new_state: u8,
        list_id: u16,
        force: bool,
    ) {
        let len = domain_raw.len();
        if len == 0 || len > 253 {
            return;
        }

        if (self.entry_count + 1) * 10 > self.slots.len() * 65 / 10 {
            self.grow();
        }

        if is_single_label {
            self.has_single_label_rules = true;
        }

        let mask = self.slots.len() - 1;
        let fp = (hash >> 48) as u16;
        let mut idx = (hash as usize) & mask;

        loop {
            let slot = unsafe { *self.slots.get_unchecked(idx) };
            let slen = slot_len(slot);
            if slen == 0 {
                let off = self.arena.len() as u32;
                let (estate, wstate, ex_id, wi_id) = if wildcard {
                    (STATE_NONE, new_state, NO_LIST_ID, list_id)
                } else {
                    (new_state, STATE_NONE, list_id, NO_LIST_ID)
                };
                self.arena.reserve(ARENA_HDR_LEN + len);
                self.arena.extend_from_slice(&ex_id.to_le_bytes());
                self.arena.extend_from_slice(&wi_id.to_le_bytes());
                if !has_upper {
                    self.arena.extend_from_slice(domain_raw);
                } else {
                    for &b in domain_raw {
                        self.arena
                            .push(if b.wrapping_sub(b'A') <= 25 { b + 32 } else { b });
                    }
                }
                self.slots[idx] = pack_slot(off, len as u8, estate, wstate, fp);
                if !self.bloom_dirty {
                    let bmask = self.bloom.len() - 1;
                    self.bloom[(hash as usize) & bmask] |= bloom_bits(hash);
                }
                self.entry_count += 1;
                self.rule_count += 1;
                return;
            }

            if slen == len && slot_fp(slot) == fp {
                let off = slot_offset(slot);
                let dom_start = off + ARENA_HDR_LEN;
                let matches = if !has_upper {
                    &self.arena[dom_start..dom_start + slen] == domain_raw
                } else {
                    eq_query_lower(domain_raw, &self.arena[dom_start..dom_start + slen])
                };
                if matches {
                    let mut estate = slot_exact_state(slot);
                    let mut wstate = slot_wild_state(slot);

                    if wildcard {
                        if !force && (new_state == STATE_DENY || new_state == STATE_ALLOW) && wstate == STATE_EXCEPTION {
                            return;
                        }
                        wstate = new_state;
                        write_wild_list_id(&mut self.arena, off, list_id);
                    } else {
                        if !force && (new_state == STATE_DENY || new_state == STATE_ALLOW) && estate == STATE_EXCEPTION {
                            return;
                        }
                        estate = new_state;
                        write_exact_list_id(&mut self.arena, off, list_id);
                    }

                    self.slots[idx] = pack_slot(off as u32, slen as u8, estate, wstate, fp);
                    self.rule_count += 1;
                    return;
                }
            }

            idx = (idx + 1) & mask;
        }
    }

    /// Add a single custom/manual rule directly.
    pub fn add_rule(
        &mut self,
        domain: &str,
        action: RuleAction,
        wildcard: bool,
        list_id: u16,
        force: bool,
    ) {
        let raw = domain.as_bytes();
        if let Some((rel, len, h, has_upper, has_dot)) =
            validate_and_hash_domain(raw, wildcard, false)
        {
            let slice = &raw[rel..rel + len as usize];
            let state = match action {
                RuleAction::Deny => STATE_DENY,
                RuleAction::Allow => STATE_EXCEPTION,
            };
            self.insert_prehashed(slice, has_upper, !has_dot, h, wildcard, state, list_id, force);
        }
    }

    /// Add filter list rules from an in-memory text buffer sequentially.
    pub fn add_list_bytes(&mut self, bytes: &[u8], list_id: u16, name: &str, action: RuleAction) {
        self.register_list_name(list_id, name.to_string());
        let parsed = parse_list_owned(bytes.to_vec(), list_id, action);
        for sp in &parsed.spans {
            if (sp.flags & SPAN_EXCEPTION) == 0 {
                let d = &parsed.raw[sp.offset as usize..sp.offset as usize + sp.len as usize];
                let st = match parsed.action {
                    RuleAction::Deny => STATE_DENY,
                    RuleAction::Allow => STATE_ALLOW,
                };
                self.insert_prehashed(
                    d,
                    (sp.flags & SPAN_HAS_UPPER) != 0,
                    (sp.flags & SPAN_SINGLE_LABEL) != 0,
                    sp.hash,
                    (sp.flags & SPAN_WILDCARD) != 0,
                    st,
                    parsed.list_id,
                    false,
                );
            }
        }
        for sp in &parsed.spans {
            if (sp.flags & SPAN_EXCEPTION) != 0 {
                let d = &parsed.raw[sp.offset as usize..sp.offset as usize + sp.len as usize];
                self.insert_prehashed(
                    d,
                    (sp.flags & SPAN_HAS_UPPER) != 0,
                    (sp.flags & SPAN_SINGLE_LABEL) != 0,
                    sp.hash,
                    (sp.flags & SPAN_WILDCARD) != 0,
                    STATE_EXCEPTION,
                    parsed.list_id,
                    false,
                );
            }
        }
    }

    /// Add a filter list file sequentially.
    pub fn add_list_file(
        &mut self,
        path: impl AsRef<Path>,
        list_id: u16,
        name: &str,
        action: RuleAction,
    ) -> io::Result<()> {
        let bytes = fs::read(path)?;
        self.add_list_bytes(&bytes, list_id, name, action);
        Ok(())
    }

    /// Finalize into an `OwnedRuleDb`.
    pub fn build(mut self) -> OwnedRuleDb {
        let target_bloom = (self.entry_count / 4)
            .max(16)
            .next_power_of_two()
            .min(1 << 18);

        if self.bloom_dirty || self.bloom.len() != target_bloom {
            let bloom_mask = target_bloom - 1;
            let mut bloom = vec![0u64; target_bloom];
            for &slot in &self.slots {
                let slen = slot_len(slot);
                if slen == 0 {
                    continue;
                }
                let off = slot_offset(slot);
                let h = hash_domain_lower(
                    &self.arena[off + ARENA_HDR_LEN..off + ARENA_HDR_LEN + slen],
                );
                bloom[(h as usize) & bloom_mask] |= bloom_bits(h);
            }
            self.bloom = bloom;
        }

        OwnedRuleDb {
            slots: self.slots,
            bloom: self.bloom,
            arena: self.arena,
            has_single_label_rules: self.has_single_label_rules,
            entry_count: self.entry_count,
            rule_count: self.rule_count,
            list_names: self.list_names,
        }
    }
}

impl Default for RuleDbBuilder {
    fn default() -> Self {
        Self::new()
    }
}

/// Deterministic parallel multi-file compiler.
///
/// Parses all list files in parallel via `std::thread::scope` into zero-copy pre-hashed
/// spans, then merges strictly in deterministic order:
///   1. Deny lists (non-exception rules, in list order)
///   2. Inline `@@||` / `@@*.` exception rules across all lists (sticky `STATE_EXCEPTION`)
///   3. Allow lists (in list order)
///   4. Custom rules (in order; user overrides take highest priority)
pub fn compile_spec(spec: &CompileSpec) -> io::Result<OwnedRuleDb> {
    let parsed_files: Vec<ParsedFile> = if spec.lists.len() <= 1 {
        let mut out = Vec::with_capacity(spec.lists.len());
        for list in &spec.lists {
            let raw = fs::read(&list.path)?;
            out.push(parse_list_owned(raw, list.id, list.action));
        }
        out
    } else {
        std::thread::scope(|s| -> io::Result<Vec<ParsedFile>> {
            let handles: Vec<_> = spec
                .lists
                .iter()
                .map(|list| {
                    s.spawn(move || -> io::Result<ParsedFile> {
                        let raw = fs::read(&list.path)?;
                        Ok(parse_list_owned(raw, list.id, list.action))
                    })
                })
                .collect();
            let mut out = Vec::with_capacity(handles.len());
            for h in handles {
                let res = h
                    .join()
                    .map_err(|_| io::Error::other("parallel list parser panicked"))??;
                out.push(res);
            }
            Ok(out)
        })?
    };

    let total_entries: usize = parsed_files
        .iter()
        .map(|f| f.spans.len())
        .sum::<usize>()
        + spec.custom_rules.len();
    let total_raw: usize = parsed_files.iter().map(|f| f.raw.len()).sum::<usize>();
    let est_unique = ((total_entries * 85) / 100).max(16);
    // Reserve enough for domain bytes + 4-byte inline list_id header per unique entry (zero realloc!).
    let est_arena = (total_raw + est_unique * ARENA_HDR_LEN).max(256);

    let mut builder = RuleDbBuilder::with_capacity(est_unique, est_arena);
    for list in &spec.lists {
        builder.register_list_name(list.id, list.name.clone());
    }

    // Pass 1: Deny lists' non-exception rules in deterministic list order.
    for pf in &parsed_files {
        if pf.action != RuleAction::Deny {
            continue;
        }
        for sp in &pf.spans {
            if (sp.flags & SPAN_EXCEPTION) == 0 {
                let d = &pf.raw[sp.offset as usize..sp.offset as usize + sp.len as usize];
                builder.insert_prehashed(
                    d,
                    (sp.flags & SPAN_HAS_UPPER) != 0,
                    (sp.flags & SPAN_SINGLE_LABEL) != 0,
                    sp.hash,
                    (sp.flags & SPAN_WILDCARD) != 0,
                    STATE_DENY,
                    pf.list_id,
                    false,
                );
            }
        }
    }

    // Pass 2: All inline @@|| / @@*. exceptions across all lists (sticky STATE_EXCEPTION).
    for pf in &parsed_files {
        for sp in &pf.spans {
            if (sp.flags & SPAN_EXCEPTION) != 0 {
                let d = &pf.raw[sp.offset as usize..sp.offset as usize + sp.len as usize];
                builder.insert_prehashed(
                    d,
                    (sp.flags & SPAN_HAS_UPPER) != 0,
                    (sp.flags & SPAN_SINGLE_LABEL) != 0,
                    sp.hash,
                    (sp.flags & SPAN_WILDCARD) != 0,
                    STATE_EXCEPTION,
                    pf.list_id,
                    false,
                );
            }
        }
    }

    // Pass 3: Allow lists in deterministic list order.
    for pf in &parsed_files {
        if pf.action != RuleAction::Allow {
            continue;
        }
        for sp in &pf.spans {
            if (sp.flags & SPAN_EXCEPTION) == 0 {
                let d = &pf.raw[sp.offset as usize..sp.offset as usize + sp.len as usize];
                builder.insert_prehashed(
                    d,
                    (sp.flags & SPAN_HAS_UPPER) != 0,
                    (sp.flags & SPAN_SINGLE_LABEL) != 0,
                    sp.hash,
                    (sp.flags & SPAN_WILDCARD) != 0,
                    STATE_ALLOW,
                    pf.list_id,
                    false,
                );
            }
        }
    }

    // Pass 4: Custom user rules (highest precedence).
    for cr in &spec.custom_rules {
        builder.add_rule(&cr.domain, cr.action, cr.wildcard, NO_LIST_ID, true);
    }

    Ok(builder.build())
}

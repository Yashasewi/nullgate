//! Zero-copy memory-mapped `.ngdb` compiled rule database format.
//!
//! Binary layout (`magic = b"NGDB0001"`, little-endian, 8-byte aligned sections):
//! - Header (128 bytes):
//!   - `[0..8]`     magic (`b"NGDB0001"`)
//!   - `[8..12]`    version (`1u32`)
//!   - `[12..16]`   flags (`u32`, bit 0 = `has_single_label_rules`)
//!   - `[16..24]`   `entry_count: u64`
//!   - `[24..32]`   `rule_count: u64`
//!   - `[32..40]`   `slots_offset: u64`
//!   - `[40..48]`   `slots_len: u64` (count of `u64` elements, power of 2)
//!   - `[48..56]`   `bloom_offset: u64`
//!   - `[56..64]`   `bloom_len: u64` (count of `u64` elements, power of 2)
//!   - `[64..72]`   `arena_offset: u64` (contains inline `[exact_list_id, wild_list_id, domain]`)
//!   - `[72..80]`   `arena_len: u64` (bytes)
//!   - `[80..88]`   `meta_offset: u64`
//!   - `[88..96]`   `meta_len: u64` (bytes: serialized `list_names`)
//!   - `[96..104]`  `file_bytes: u64`
//!   - `[104..128]` reserved (`0`)

use crate::rules::{LookupResult, OwnedRuleDb, RuleDbView};
use memmap2::Mmap;
use std::fs::{self, File};
use std::io::{self, BufWriter, Write};
use std::path::{Path, PathBuf};

pub const NGDB_MAGIC: &[u8; 8] = b"NGDB0001";
pub const NGDB_VERSION: u32 = 1;
const HEADER_SIZE: usize = 128;
const FLAG_HAS_SINGLE_LABEL: u32 = 1;

#[inline]
fn align8(n: u64) -> u64 {
    (n + 7) & !7
}

fn encode_meta(list_names: &[(u16, String)]) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(&(list_names.len() as u32).to_le_bytes());
    for (id, name) in list_names {
        let nb = name.as_bytes();
        let nlen = nb.len().min(u16::MAX as usize) as u16;
        out.extend_from_slice(&id.to_le_bytes());
        out.extend_from_slice(&nlen.to_le_bytes());
        out.extend_from_slice(&nb[..nlen as usize]);
    }
    out
}

fn decode_meta(data: &[u8]) -> io::Result<Vec<(u16, String)>> {
    if data.len() < 4 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "ngdb meta section truncated",
        ));
    }
    let count = u32::from_le_bytes(data[0..4].try_into().unwrap()) as usize;
    let mut pos = 4usize;
    let mut out = Vec::with_capacity(count.min(4096));
    for _ in 0..count {
        if pos + 4 > data.len() {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "ngdb list_names entry truncated",
            ));
        }
        let id = u16::from_le_bytes(data[pos..pos + 2].try_into().unwrap());
        let nlen = u16::from_le_bytes(data[pos + 2..pos + 4].try_into().unwrap()) as usize;
        pos += 4;
        if pos + nlen > data.len() {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "ngdb list_name string truncated",
            ));
        }
        let name = String::from_utf8_lossy(&data[pos..pos + nlen]).into_owned();
        pos += nlen;
        out.push((id, name));
    }
    Ok(out)
}

/// Write an `OwnedRuleDb` atomically (`<path>.tmp` -> `sync_all` -> `rename`).
/// Returns the final `.ngdb` file size in bytes.
pub fn write_ngdb_atomic(db: &OwnedRuleDb, out_path: impl AsRef<Path>) -> io::Result<u64> {
    let out_path = out_path.as_ref();
    if let Some(parent) = out_path.parent() {
        if !parent.as_os_str().is_empty() {
            fs::create_dir_all(parent)?;
        }
    }

    let meta_bytes = encode_meta(&db.list_names);

    let slots_offset = HEADER_SIZE as u64;
    let slots_byte_len = (db.slots.len() as u64) * 8;

    let bloom_offset = align8(slots_offset + slots_byte_len);
    let bloom_byte_len = (db.bloom.len() as u64) * 8;

    let arena_offset = align8(bloom_offset + bloom_byte_len);
    let arena_byte_len = db.arena.len() as u64;

    let meta_offset = align8(arena_offset + arena_byte_len);
    let meta_byte_len = meta_bytes.len() as u64;

    let total_bytes = align8(meta_offset + meta_byte_len);

    let mut header = [0u8; HEADER_SIZE];
    header[0..8].copy_from_slice(NGDB_MAGIC);
    header[8..12].copy_from_slice(&NGDB_VERSION.to_le_bytes());
    let flags = if db.has_single_label_rules {
        FLAG_HAS_SINGLE_LABEL
    } else {
        0
    };
    header[12..16].copy_from_slice(&flags.to_le_bytes());
    header[16..24].copy_from_slice(&(db.entry_count as u64).to_le_bytes());
    header[24..32].copy_from_slice(&(db.rule_count as u64).to_le_bytes());
    header[32..40].copy_from_slice(&slots_offset.to_le_bytes());
    header[40..48].copy_from_slice(&(db.slots.len() as u64).to_le_bytes());
    header[48..56].copy_from_slice(&bloom_offset.to_le_bytes());
    header[56..64].copy_from_slice(&(db.bloom.len() as u64).to_le_bytes());
    header[64..72].copy_from_slice(&arena_offset.to_le_bytes());
    header[72..80].copy_from_slice(&arena_byte_len.to_le_bytes());
    header[80..88].copy_from_slice(&meta_offset.to_le_bytes());
    header[88..96].copy_from_slice(&meta_byte_len.to_le_bytes());
    header[96..104].copy_from_slice(&total_bytes.to_le_bytes());

    let mut tmp_os = out_path.as_os_str().to_os_string();
    tmp_os.push(format!(".tmp.{}", std::process::id()));
    let tmp_path = PathBuf::from(tmp_os);

    let write_res = (|| -> io::Result<()> {
        let file = File::create(&tmp_path)?;
        let mut w = BufWriter::with_capacity(256 * 1024, file);
        let zeros = [0u8; 8];

        w.write_all(&header)?;
        let mut pos = HEADER_SIZE as u64;

        debug_assert_eq!(pos, slots_offset);
        #[cfg(target_endian = "little")]
        {
            let raw = unsafe {
                std::slice::from_raw_parts(db.slots.as_ptr() as *const u8, db.slots.len() * 8)
            };
            w.write_all(raw)?;
        }
        #[cfg(target_endian = "big")]
        {
            for &s in &db.slots {
                w.write_all(&s.to_le_bytes())?;
            }
        }
        pos += slots_byte_len;

        if bloom_offset > pos {
            w.write_all(&zeros[..(bloom_offset - pos) as usize])?;
            pos = bloom_offset;
        }
        #[cfg(target_endian = "little")]
        {
            let raw = unsafe {
                std::slice::from_raw_parts(db.bloom.as_ptr() as *const u8, db.bloom.len() * 8)
            };
            w.write_all(raw)?;
        }
        #[cfg(target_endian = "big")]
        {
            for &b in &db.bloom {
                w.write_all(&b.to_le_bytes())?;
            }
        }
        pos += bloom_byte_len;

        if arena_offset > pos {
            w.write_all(&zeros[..(arena_offset - pos) as usize])?;
            pos = arena_offset;
        }
        w.write_all(&db.arena)?;
        pos += arena_byte_len;

        if meta_offset > pos {
            w.write_all(&zeros[..(meta_offset - pos) as usize])?;
            pos = meta_offset;
        }
        w.write_all(&meta_bytes)?;
        pos += meta_byte_len;

        if total_bytes > pos {
            w.write_all(&zeros[..(total_bytes - pos) as usize])?;
        }

        let inner = w.into_inner().map_err(|e| e.into_error())?;
        inner.sync_all()?;
        Ok(())
    })();

    if let Err(e) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }

    if let Err(e) = fs::rename(&tmp_path, out_path) {
        let _ = fs::remove_file(&tmp_path);
        return Err(e);
    }

    Ok(total_bytes)
}

/// Zero-copy read-only memory-mapped rule database.
pub struct MappedRuleDb {
    mmap: Mmap,
    slots_offset: usize,
    slots_len: usize,
    bloom_offset: usize,
    bloom_len: usize,
    arena_offset: usize,
    arena_len: usize,
    has_single_label_rules: bool,
    entry_count: usize,
    rule_count: usize,
    list_names: Vec<(u16, String)>,
}

impl std::fmt::Debug for MappedRuleDb {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("MappedRuleDb")
            .field("file_bytes", &self.mmap.len())
            .field("entry_count", &self.entry_count)
            .field("rule_count", &self.rule_count)
            .field("has_single_label_rules", &self.has_single_label_rules)
            .finish()
    }
}

impl MappedRuleDb {
    /// Open and validate a `.ngdb` file via read-only `mmap` without eagerly
    /// faulting payload pages into RSS.
    pub fn open(path: impl AsRef<Path>) -> io::Result<Self> {
        #[cfg(not(target_endian = "little"))]
        {
            return Err(io::Error::new(
                io::ErrorKind::Unsupported,
                "zero-copy MappedRuleDb requires little-endian target",
            ));
        }

        let file = File::open(path)?;
        // SAFETY: The `.ngdb` file is atomically replaced via rename and never mutated in place.
        let mmap = unsafe { Mmap::map(&file)? };

        if mmap.len() < HEADER_SIZE {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "ngdb file smaller than header",
            ));
        }

        if &mmap[0..8] != NGDB_MAGIC {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "invalid ngdb magic",
            ));
        }

        let version = u32::from_le_bytes(mmap[8..12].try_into().unwrap());
        if version != NGDB_VERSION {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                format!("unsupported ngdb version: {version}"),
            ));
        }

        let flags = u32::from_le_bytes(mmap[12..16].try_into().unwrap());
        let has_single_label_rules = (flags & FLAG_HAS_SINGLE_LABEL) != 0;

        let read_u64 = |off: usize| -> usize {
            u64::from_le_bytes(mmap[off..off + 8].try_into().unwrap()) as usize
        };

        let entry_count = read_u64(16);
        let rule_count = read_u64(24);
        let slots_offset = read_u64(32);
        let slots_len = read_u64(40);
        let bloom_offset = read_u64(48);
        let bloom_len = read_u64(56);
        let arena_offset = read_u64(64);
        let arena_len = read_u64(72);
        let meta_offset = read_u64(80);
        let meta_len = read_u64(88);

        let file_len = mmap.len();
        let base_ptr = mmap.as_ptr() as usize;

        if !slots_len.is_power_of_two() || !bloom_len.is_power_of_two() {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "ngdb table sizes invalid",
            ));
        }

        let slots_bytes = slots_len
            .checked_mul(8)
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "slots overflow"))?;
        let bloom_bytes = bloom_len
            .checked_mul(8)
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "bloom overflow"))?;

        let check_range = |off: usize, len: usize, align: usize| -> io::Result<()> {
            if (base_ptr + off) % align != 0 {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "ngdb section misaligned",
                ));
            }
            let end = off
                .checked_add(len)
                .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "range overflow"))?;
            if end > file_len {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "ngdb section out of bounds",
                ));
            }
            Ok(())
        };

        check_range(slots_offset, slots_bytes, 8)?;
        check_range(bloom_offset, bloom_bytes, 8)?;
        check_range(arena_offset, arena_len, 1)?;
        check_range(meta_offset, meta_len, 1)?;

        let list_names = decode_meta(&mmap[meta_offset..meta_offset + meta_len])?;

        Ok(Self {
            mmap,
            slots_offset,
            slots_len,
            bloom_offset,
            bloom_len,
            arena_offset,
            arena_len,
            has_single_label_rules,
            entry_count,
            rule_count,
            list_names,
        })
    }

    #[inline]
    pub fn as_view(&self) -> RuleDbView<'_> {
        let base = self.mmap.as_ptr();
        // SAFETY: Offsets, lengths, and alignments were validated in `open()`.
        let slots = unsafe {
            std::slice::from_raw_parts(base.add(self.slots_offset) as *const u64, self.slots_len)
        };
        let bloom = unsafe {
            std::slice::from_raw_parts(base.add(self.bloom_offset) as *const u64, self.bloom_len)
        };
        let arena = &self.mmap[self.arena_offset..self.arena_offset + self.arena_len];

        RuleDbView {
            slots,
            bloom,
            arena,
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
    pub fn file_bytes(&self) -> usize {
        self.mmap.len()
    }

    #[inline]
    pub fn entry_count(&self) -> usize {
        self.entry_count
    }

    #[inline]
    pub fn rule_count(&self) -> usize {
        self.rule_count
    }
}

/// Unified rule database supporting both owned in-memory and zero-copy `mmap` backends.
#[derive(Debug)]
pub enum RuleDb {
    Owned(OwnedRuleDb),
    Mapped(MappedRuleDb),
}

impl RuleDb {
    pub fn empty() -> Self {
        Self::Owned(OwnedRuleDb::empty())
    }

    pub fn open_mmap(path: impl AsRef<Path>) -> io::Result<Self> {
        Ok(Self::Mapped(MappedRuleDb::open(path)?))
    }

    #[inline]
    pub fn as_view(&self) -> RuleDbView<'_> {
        match self {
            RuleDb::Owned(db) => db.as_view(),
            RuleDb::Mapped(db) => db.as_view(),
        }
    }

    #[inline]
    pub fn lookup(&self, domain: &[u8]) -> LookupResult {
        self.as_view().lookup(domain)
    }

    #[inline]
    pub fn is_blocked(&self, domain: &[u8]) -> bool {
        self.as_view().is_blocked(domain)
    }

    #[inline]
    pub fn entry_count(&self) -> usize {
        match self {
            RuleDb::Owned(db) => db.entry_count(),
            RuleDb::Mapped(db) => db.entry_count(),
        }
    }

    #[inline]
    pub fn rule_count(&self) -> usize {
        match self {
            RuleDb::Owned(db) => db.rule_count(),
            RuleDb::Mapped(db) => db.rule_count(),
        }
    }

    #[inline]
    pub fn mmap_bytes(&self) -> usize {
        match self {
            RuleDb::Owned(db) => db.heap_bytes(),
            RuleDb::Mapped(db) => db.file_bytes(),
        }
    }

    #[inline]
    pub fn list_name(&self, id: u16) -> Option<&str> {
        self.as_view().list_name(id)
    }

    #[inline]
    pub fn list_names(&self) -> &[(u16, String)] {
        match self {
            RuleDb::Owned(db) => &db.list_names,
            RuleDb::Mapped(db) => &db.list_names,
        }
    }
}

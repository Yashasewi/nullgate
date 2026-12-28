//! Nullgate — clean-room, production-grade DNS filtering & VPN core (Apache-2.0).

pub mod analytics;
pub mod cache;
pub mod mmap_db;
pub mod packet;
pub mod proxy;
pub mod rules;
pub mod upstream;
pub mod vpn;

pub const ENGINE_VERSION: &str = concat!("nullgate-core ", env!("CARGO_PKG_VERSION"));

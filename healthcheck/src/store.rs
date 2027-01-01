//! Reads the two PKCS#12 archives produced by the internal TLS mint.

mod bags;
mod identity;
mod profile;

#[cfg(test)]
mod tests;

pub(crate) use identity::{Identity, decode};

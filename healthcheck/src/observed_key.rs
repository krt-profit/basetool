//! Records actual P-384 client signing for one non-resumable connection.

use rustls::sign::{Signer, SigningKey};
use rustls::{SignatureAlgorithm, SignatureScheme};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
#[derive(Debug)]
pub(crate) struct ObservedKey {
    pub(crate) inner: Arc<dyn SigningKey>,
    pub(crate) signed: Arc<AtomicBool>,
}

#[derive(Debug)]
struct ObservedSigner {
    inner: Box<dyn Signer>,
    signed: Arc<AtomicBool>,
}

impl SigningKey for ObservedKey {
    fn choose_scheme(&self, offered: &[SignatureScheme]) -> Option<Box<dyn Signer>> {
        let inner = self.inner.choose_scheme(offered)?;
        if inner.scheme() != SignatureScheme::ECDSA_NISTP384_SHA384 {
            return None;
        }
        Some(Box::new(ObservedSigner {
            inner,
            signed: Arc::clone(&self.signed),
        }))
    }
    fn algorithm(&self) -> SignatureAlgorithm {
        self.inner.algorithm()
    }
}

impl Signer for ObservedSigner {
    fn sign(&self, message: &[u8]) -> Result<Vec<u8>, rustls::Error> {
        let signature = self.inner.sign(message)?;
        self.signed.store(true, Ordering::Relaxed);
        Ok(signature)
    }
    fn scheme(&self) -> SignatureScheme {
        self.inner.scheme()
    }
}

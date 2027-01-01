//! Authenticates both local archives and binds the service chain to the separate truststore.

use keystore_core::Password;
use zeroize::Zeroizing;

use super::bags::{self, KeyBag};
use super::profile::{Encrypted, Envelope};
use crate::Result;
use crate::failure::Failure;

/// One service identity and its independently matched CA.
pub(crate) struct Identity {
    pub(crate) ca: Vec<u8>,
    pub(crate) leaf: Vec<u8>,
    pub(crate) private: Zeroizing<Vec<u8>>,
}

/// Reads a key safe and certificate safe paired with one CA-only certificate safe.
pub(crate) fn decode(
    service: &[u8],
    password: &str,
    trust: &[u8],
    trust_password: &str,
) -> Result<Identity> {
    if password.is_empty() || trust_password.is_empty() {
        return Err(Failure::Credentials);
    }
    let service = Envelope::parse(service)?;
    let trust = Envelope::parse(trust)?;
    let (key, certificates) = yasna::parse_der(&service.content, |reader| {
        reader.read_sequence(|safes| {
            Ok((
                KeyBag::parse(safes.next())?,
                Encrypted::certificates(safes.next())?,
            ))
        })
    })
    .map_err(|_| Failure::Credentials)?;
    let roots = yasna::parse_der(&trust.content, |reader| {
        reader.read_sequence(|safes| Encrypted::certificates(safes.next()))
    })
    .map_err(|_| Failure::Credentials)?;

    service.verify(&Password::new(password))?;
    trust.verify(&Password::new(trust_password))?;
    let ca = bags::root(&roots.decrypt(trust_password)?)?;
    let leaf = bags::leaf(&certificates.decrypt(password)?, &key.id, &ca)?;
    let private = key.key.decrypt(password)?;
    Ok(Identity { ca, leaf, private })
}

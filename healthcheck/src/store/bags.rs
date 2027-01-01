//! Accepts only the key and certificate bags carried by a minted service or CA store.

use keystore_pkcs12::BagAttributes;
use yasna::{ASN1Result, BERReader, Tag};

use super::profile::{self, Encrypted};
use crate::Result;
use crate::failure::Failure;

const SHROUDED_KEY: &[u64] = &[1, 2, 840, 113549, 1, 12, 10, 1, 2];
const CERT_BAG: &[u64] = &[1, 2, 840, 113549, 1, 12, 10, 1, 3];
const X509_CERTIFICATE: &[u64] = &[1, 2, 840, 113549, 1, 9, 22, 1];
const SERVICE_ALIAS: &str = "basetool";
const ROOT_ALIAS: &str = "ca";

fn attributes(reader: BERReader<'_, '_>) -> ASN1Result<BagAttributes> {
    let raw = reader.collect_set_of(|value| value.read_der())?;
    Ok(BagAttributes::from_raw(raw))
}

fn service_attributes(id: &[u8]) -> BagAttributes {
    let mut expected = BagAttributes::new();
    expected.set_friendly_name(SERVICE_ALIAS);
    expected.set_local_key_id(id);
    expected
}

/// A single encrypted key bound to its leaf by localKeyId.
pub(super) struct KeyBag {
    pub(super) key: Encrypted,
    pub(super) id: Vec<u8>,
}

impl KeyBag {
    /// Requires one shrouded key with the exact Java key attributes.
    pub(super) fn parse(reader: BERReader<'_, '_>) -> ASN1Result<Self> {
        let safe = profile::key_safe(reader)?;
        yasna::parse_der(&safe, |reader| {
            reader.read_sequence(|bags| {
                bags.next().read_sequence(|fields| {
                    profile::require(fields.next().read_oid()?.components() == SHROUDED_KEY)?;
                    let key = fields.next().read_tagged(Tag::context(0), Encrypted::key)?;
                    let actual = attributes(fields.next())?;
                    let id = actual.local_key_id().unwrap_or_default();
                    profile::require(!id.is_empty() && actual == service_attributes(&id))?;
                    Ok(Self { key, id })
                })
            })
        })
    }
}

/// A decoded certificate and all of its original attributes.
struct Certificate {
    der: Vec<u8>,
    attributes: BagAttributes,
}

impl Certificate {
    fn parse(reader: BERReader<'_, '_>) -> ASN1Result<Self> {
        reader.read_sequence(|fields| {
            profile::require(fields.next().read_oid()?.components() == CERT_BAG)?;
            let der = fields.next().read_tagged(Tag::context(0), |value| {
                profile::tagged_bytes(value, X509_CERTIFICATE)
            })?;
            let attributes = attributes(fields.next())?;
            Ok(Self { der, attributes })
        })
    }

    fn trust_anchor(self) -> ASN1Result<Vec<u8>> {
        let mut expected = BagAttributes::new();
        expected.set_friendly_name(ROOT_ALIAS);
        expected.set_trusted_key_usage();
        profile::require(self.attributes == expected)?;
        Ok(self.der)
    }

    fn check_issuer(&self, ca: &[u8]) -> ASN1Result<()> {
        // keytool uses the CA subject as an informational alias on the chain copy.
        let alias = self.attributes.alias().unwrap_or_default();
        let mut expected = BagAttributes::new();
        expected.set_friendly_name(&alias);
        profile::require(
            !alias.is_empty()
                && !alias.eq_ignore_ascii_case(ROOT_ALIAS)
                && !alias.eq_ignore_ascii_case(SERVICE_ALIAS)
                && self.attributes == expected
                && self.der == ca,
        )
    }
}

/// Extracts only a single Java trusted certificate from the truststore.
pub(super) fn root(plaintext: &[u8]) -> Result<Vec<u8>> {
    yasna::parse_der(plaintext, |reader| {
        reader.read_sequence(|bags| Certificate::parse(bags.next())?.trust_anchor())
    })
    .map_err(|_| Failure::Credentials)
}

/// Accepts the leaf followed by its issuer and the matching Java trust entry.
pub(super) fn leaf(plaintext: &[u8], id: &[u8], ca: &[u8]) -> Result<Vec<u8>> {
    yasna::parse_der(plaintext, |reader| {
        reader.read_sequence(|bags| {
            let leaf = Certificate::parse(bags.next())?;
            profile::require(leaf.attributes == service_attributes(id) && leaf.der != ca)?;
            Certificate::parse(bags.next())?.check_issuer(ca)?;
            profile::require(Certificate::parse(bags.next())?.trust_anchor()? == ca)?;
            Ok(leaf.der)
        })
    })
    .map_err(|_| Failure::Credentials)
}

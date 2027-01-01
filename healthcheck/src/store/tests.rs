//! Verifies the service and truststore contract with the public test PKI.

use keystore_core::{KeyStoreFormat, Password};
use keystore_pkcs12::{BagAttributes, Pkcs12Store};

use super::decode;
use super::profile::Envelope;

const BACKEND: &[u8] = include_bytes!(concat!(
    env!("CARGO_MANIFEST_DIR"),
    "/../docker/test-tls/basetool-test-backend.p12"
));
const FRONTEND: &[u8] = include_bytes!(concat!(
    env!("CARGO_MANIFEST_DIR"),
    "/../docker/test-tls/basetool-test-frontend.p12"
));
const INGEST: &[u8] = include_bytes!(concat!(
    env!("CARGO_MANIFEST_DIR"),
    "/../docker/test-tls/basetool-test-ingest.p12"
));
const TRUST: &[u8] = include_bytes!(concat!(
    env!("CARGO_MANIFEST_DIR"),
    "/../docker/test-tls/basetool-test-truststore.p12"
));
const PASSWORD: &str = "basetool-test";

#[test]
fn accepts_all_minted_service_identities() {
    for service in [BACKEND, FRONTEND, INGEST] {
        let Ok(identity) = decode(service, PASSWORD, TRUST, PASSWORD) else {
            panic!("published service and root must decode");
        };
        assert!(!identity.private.is_empty());
        assert_ne!(identity.ca, identity.leaf);
    }
}

#[test]
fn rejects_mismatched_store_roles() {
    assert!(decode(TRUST, PASSWORD, TRUST, PASSWORD).is_err());
    assert!(decode(BACKEND, PASSWORD, FRONTEND, PASSWORD).is_err());
}

#[test]
fn requires_each_password() {
    for invalid in ["", "incorrect"] {
        assert!(decode(BACKEND, invalid, TRUST, PASSWORD).is_err());
        assert!(decode(BACKEND, PASSWORD, TRUST, invalid).is_err());
    }
}

#[test]
fn rejects_modified_authenticated_data() {
    for source in [BACKEND, TRUST] {
        let mut damaged = source.to_vec();
        let middle = damaged.len() / 2;
        damaged[middle] ^= 1;
        assert!(Envelope::parse(&damaged).is_ok());
        if source == BACKEND {
            assert!(decode(&damaged, PASSWORD, TRUST, PASSWORD).is_err());
        } else {
            assert!(decode(BACKEND, PASSWORD, &damaged, PASSWORD).is_err());
        }
    }
}

#[test]
fn rejects_changed_mac_work_before_deriving_a_key() {
    let mut changed = TRUST.to_vec();
    let last = changed.last_mut().expect("nonempty fixture");
    *last ^= 1;
    assert!(Envelope::parse(&changed).is_err());
}

fn reencode(source: &[u8], password: &str, change: impl FnOnce(&mut Pkcs12Store)) -> Vec<u8> {
    let mut store =
        Pkcs12Store::parse(source, &Password::new(PASSWORD)).expect("published store must parse");
    change(&mut store);
    store
        .encode(&Password::new(password))
        .expect("fixture must encode")
}

#[test]
fn accepts_an_independent_truststore_password() {
    let separate = "independent-test-password";
    let trust = reencode(TRUST, separate, |_| {});
    assert!(decode(BACKEND, PASSWORD, &trust, separate).is_ok());
}

#[test]
fn rejects_missing_mac() {
    let unsigned = reencode(TRUST, PASSWORD, |store| store.mac = None);
    assert!(decode(BACKEND, PASSWORD, &unsigned, PASSWORD).is_err());
}

#[test]
fn rejects_even_an_identical_second_anchor() {
    let duplicate = reencode(TRUST, PASSWORD, |store| {
        let bags = &mut store.safes[0].bags;
        bags.push(bags[0].clone());
    });
    assert!(decode(BACKEND, PASSWORD, &duplicate, PASSWORD).is_err());
}

#[test]
fn requires_java_trust_usage_even_with_a_matching_issuer() {
    let untrusted = reencode(TRUST, PASSWORD, |store| {
        let mut alias_only = BagAttributes::new();
        alias_only.set_friendly_name("ca");
        *store.safes[0].bags[0].attributes_mut() = alias_only;
    });
    assert!(decode(BACKEND, PASSWORD, &untrusted, PASSWORD).is_err());
}

#[test]
fn rejects_unencrypted_or_understrength_safes_with_valid_mac() {
    let plaintext = reencode(TRUST, PASSWORD, |store| store.safes[0].scheme = None);
    assert!(decode(BACKEND, PASSWORD, &plaintext, PASSWORD).is_err());
    let understrength = reencode(TRUST, PASSWORD, |store| {
        let scheme = store.safes[0].scheme.as_mut().expect("encrypted fixture");
        scheme.iterations -= 1;
    });
    assert!(decode(BACKEND, PASSWORD, &understrength, PASSWORD).is_err());
}

#[test]
fn accepts_a_variable_issuer_name_but_rejects_reserved_aliases() {
    for (alias, allowed) in [
        ("CN=Profit Basetool internal CA,O=DAS KARTELL,C=DE", true),
        ("CA", false),
        ("BaseTool", false),
    ] {
        let service = reencode(BACKEND, PASSWORD, |store| {
            store.safes[1].bags[1]
                .attributes_mut()
                .set_friendly_name(alias);
        });
        assert_eq!(decode(&service, PASSWORD, TRUST, PASSWORD).is_ok(), allowed);
    }
}

#[test]
fn rejects_a_different_local_key_id_with_a_valid_mac() {
    let service = reencode(BACKEND, PASSWORD, |store| {
        let attributes = store.safes[1].bags[0].attributes_mut();
        let mut id = attributes.local_key_id().expect("leaf must have an ID");
        id[0] ^= 1;
        attributes.set_local_key_id(&id);
    });
    assert!(decode(&service, PASSWORD, TRUST, PASSWORD).is_err());
}

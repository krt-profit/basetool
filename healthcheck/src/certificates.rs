//! Enforces the internal certificate profile in addition to the TLS chain verifier.

use aws_lc_rs::signature::{self, UnparsedPublicKey};
use rustls::crypto::aws_lc_rs::sign;
use rustls::pki_types::{CertificateDer, PrivateKeyDer, PrivatePkcs8KeyDer};
use rustls::sign::CertifiedKey;
use x509_parser::certificate::X509Certificate;
use x509_parser::oid_registry::{
    OID_KEY_TYPE_EC_PUBLIC_KEY, OID_NIST_EC_P384, OID_SIG_ECDSA_WITH_SHA384,
};
use x509_parser::prelude::FromDer;
use x509_parser::time::ASN1Time;

use crate::Result;
use crate::failure::Failure;
use crate::store::Identity;

fn parse(bytes: &[u8], now: ASN1Time) -> Result<X509Certificate<'_>> {
    let (tail, cert) = X509Certificate::from_der(bytes).map_err(|_| Failure::Credentials)?;
    let algorithm = &cert.public_key().algorithm;
    let curve = algorithm
        .parameters
        .as_ref()
        .and_then(|param| param.as_oid().ok());
    if !tail.is_empty()
        || !cert.validity().is_valid_at(now)
        || cert.signature_algorithm != cert.signature
        || cert.signature_algorithm.algorithm != OID_SIG_ECDSA_WITH_SHA384
        || algorithm.algorithm != OID_KEY_TYPE_EC_PUBLIC_KEY
        || curve != Some(OID_NIST_EC_P384)
    {
        return Err(Failure::Credentials);
    }
    Ok(cert)
}

pub(crate) fn validate(ca: &[u8], leaf: &[u8], now: ASN1Time) -> Result<()> {
    let root = parse(ca, now)?;
    let service = parse(leaf, now)?;
    let usage = service
        .extended_key_usage()
        .map_err(|_| Failure::Credentials)?
        .ok_or(Failure::Credentials)?
        .value;
    if !root.is_ca()
        || root.subject() != root.issuer()
        || root.subject() != service.issuer()
        || !root
            .key_usage()
            .map_err(|_| Failure::Credentials)?
            .is_some_and(|ku| ku.value.key_cert_sign())
        || service.is_ca()
        || !usage.client_auth
        || !usage.server_auth
        || !service
            .key_usage()
            .map_err(|_| Failure::Credentials)?
            .is_some_and(|ku| ku.value.digital_signature())
    {
        return Err(Failure::Credentials);
    }
    let verifier = UnparsedPublicKey::new(
        &signature::ECDSA_P384_SHA384_ASN1,
        root.public_key().subject_public_key.data.as_ref(),
    );
    for cert in [&root, &service] {
        verifier
            .verify(
                cert.tbs_certificate.as_ref(),
                cert.signature_value.data.as_ref(),
            )
            .map_err(|_| Failure::Credentials)?;
    }
    Ok(())
}

pub(crate) fn pair(identity: Identity) -> Result<(CertifiedKey, CertificateDer<'static>)> {
    validate(&identity.ca, &identity.leaf, ASN1Time::now())?;
    let key = PrivateKeyDer::Pkcs8(PrivatePkcs8KeyDer::from(identity.private.as_slice()));
    let signer = sign::any_ecdsa_type(&key).map_err(|_| Failure::Credentials)?;
    let pair = CertifiedKey::new(vec![CertificateDer::from(identity.leaf)], signer);
    pair.keys_match().map_err(|_| Failure::Credentials)?;
    Ok((pair, CertificateDer::from(identity.ca)))
}

//! Bind the server to the mounted leaf during TLS verification, before client authentication.

use rustls::client::WebPkiServerVerifier;
use rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
use rustls::pki_types::{CertificateDer, ServerName, UnixTime};
use rustls::sign::CertifiedKey;
use rustls::{DigitallySignedStruct, DistinguishedName, Error, SignatureScheme};
use std::sync::Arc;

#[derive(Debug)]
pub(crate) struct Peer {
    pub(crate) web: Arc<WebPkiServerVerifier>,
    pub(crate) key: Arc<CertifiedKey>,
    pub(crate) service: ServerName<'static>,
}

impl ServerCertVerifier for Peer {
    fn verify_server_cert(
        &self,
        end: &CertificateDer<'_>,
        chain: &[CertificateDer<'_>],
        server: &ServerName<'_>,
        ocsp: &[u8],
        now: UnixTime,
    ) -> Result<ServerCertVerified, Error> {
        let valid = self.web.verify_server_cert(end, chain, server, ocsp, now)?;
        if end != self.key.end_entity_cert()? {
            return Err(Error::General("wrong service leaf".into()));
        }
        self.web
            .verify_server_cert(end, chain, &self.service, ocsp, now)?;
        Ok(valid)
    }
    fn verify_tls12_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, Error> {
        self.web.verify_tls12_signature(message, cert, dss)
    }
    fn verify_tls13_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, Error> {
        self.web.verify_tls13_signature(message, cert, dss)
    }
    fn supported_verify_schemes(&self) -> Vec<SignatureScheme> {
        self.web.supported_verify_schemes()
    }
    fn requires_raw_public_keys(&self) -> bool {
        self.web.requires_raw_public_keys()
    }
    fn root_hint_subjects(&self) -> Option<&[DistinguishedName]> {
        self.web.root_hint_subjects()
    }
}

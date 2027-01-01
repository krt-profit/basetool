//! Single-connection HTTPS readiness exchange. No redirects, retries or proxy discovery.

use std::net::Ipv4Addr;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

use bytes::Bytes;
use http::{Request, StatusCode, Version};
use rustls::client::{Resumption, WebPkiServerVerifier};
use rustls::crypto::aws_lc_rs;
use rustls::pki_types::ServerName;
use rustls::sign::SingleCertAndKey;
use rustls::{ClientConfig, NamedGroup, RootCertStore, version};
use tokio::net::TcpStream;
use tokio::task::JoinSet;
use tokio::time::{self, Instant};
use tokio_rustls::TlsConnector;
use tokio_rustls::client::TlsStream;

use crate::Result;
use crate::certificates;
use crate::failure::Failure;
use crate::observed_key::ObservedKey;
use crate::peer::Peer;
use crate::service::Service;
use crate::store::Identity;

const PHASE_BUDGET: Duration = Duration::from_secs(2);
const MAX_HEADERS: u32 = 16 * 1024;
const MAX_BODY: usize = 16 * 1024;

pub(crate) fn configuration(
    service: Service,
    identity: Identity,
    signed: Arc<AtomicBool>,
) -> Result<ClientConfig> {
    let (mut pair, ca) = certificates::pair(identity)?;
    pair.key = Arc::new(ObservedKey {
        inner: pair.key,
        signed,
    });
    let key = Arc::new(pair);
    let mut roots = RootCertStore::empty();
    roots.add(ca).map_err(|_| Failure::Credentials)?;
    let provider = Arc::new(aws_lc_rs::default_provider());
    let web = WebPkiServerVerifier::builder_with_provider(Arc::new(roots), Arc::clone(&provider))
        .build()
        .map_err(|_| Failure::Internal)?;
    let peer = Peer {
        web,
        key: Arc::clone(&key),
        service: ServerName::try_from(service.name()).map_err(|_| Failure::Internal)?,
    };
    let mut config = ClientConfig::builder_with_provider(provider)
        .with_protocol_versions(&[&version::TLS13])
        .map_err(|_| Failure::Internal)?
        .dangerous()
        .with_custom_certificate_verifier(Arc::new(peer))
        .with_client_cert_resolver(Arc::new(SingleCertAndKey::from(key)));
    config.resumption = Resumption::disabled();
    config.enable_early_data = false;
    config.alpn_protocols = vec![b"h2".to_vec()];
    Ok(config)
}

async fn connect(port: u16, config: ClientConfig) -> Result<TlsStream<TcpStream>> {
    let deadline = Instant::now() + PHASE_BUDGET;
    let tcp = TcpStream::connect((Ipv4Addr::LOCALHOST, port));
    let socket = time::timeout_at(deadline, tcp)
        .await
        .map_err(|_| Failure::ConnectTimeout)?
        .map_err(|_| Failure::Connect)?;
    let server = ServerName::try_from("localhost").map_err(|_| Failure::Internal)?;
    let tls = TlsConnector::from(Arc::new(config)).connect(server, socket);
    time::timeout_at(deadline, tls)
        .await
        .map_err(|_| Failure::TlsTimeout)?
        .map_err(|_| Failure::Tls)
}

async fn readiness(service: Service, stream: TlsStream<TcpStream>) -> Result<()> {
    let (client, connection) = h2::client::Builder::new()
        .enable_push(false)
        .max_header_list_size(MAX_HEADERS)
        .handshake::<_, Bytes>(stream)
        .await
        .map_err(|_| Failure::Http2)?;
    let mut driver = JoinSet::new();
    driver.spawn(connection);
    let mut client = client.ready().await.map_err(|_| Failure::Http2)?;
    let request = Request::get(service.url())
        .version(Version::HTTP_2)
        .body(())
        .map_err(|_| Failure::Http2)?;
    let (reply, _) = client
        .send_request(request, true)
        .map_err(|_| Failure::Http2)?;
    let response = reply.await.map_err(|_| Failure::Http2)?;
    if response.status() != StatusCode::OK {
        return Err(Failure::Status);
    }
    let mut body = response.into_body();
    let mut remaining = MAX_BODY;
    while let Some(frame) = body.data().await {
        remaining = remaining
            .checked_sub(frame.map_err(|_| Failure::Http2)?.len())
            .ok_or(Failure::Http2)?;
    }
    body.trailers().await.map_err(|_| Failure::Http2)?;
    Ok(())
}

pub(crate) async fn exchange(
    service: Service,
    port: u16,
    config: ClientConfig,
    signed: &AtomicBool,
) -> Result<()> {
    let stream = connect(port, config).await?;
    let state = stream.get_ref().1;
    let group = state
        .negotiated_key_exchange_group()
        .ok_or(Failure::Tls)?
        .name();
    if !signed.load(Ordering::Relaxed)
        || state.alpn_protocol() != Some(b"h2")
        || !matches!(group, NamedGroup::X25519MLKEM768 | NamedGroup::X25519)
    {
        return Err(Failure::Tls);
    }
    time::timeout(PHASE_BUDGET, readiness(service, stream))
        .await
        .map_err(|_| Failure::Http2Timeout)?
}

pub(crate) async fn probe(service: Service, identity: Identity) -> Result<()> {
    let signed = Arc::new(AtomicBool::new(false));
    let config = configuration(service, identity, Arc::clone(&signed))?;
    exchange(service, service.port(), config, &signed).await
}

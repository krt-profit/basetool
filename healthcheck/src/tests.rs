//! Exercises the actual TLS and HTTP/2 client against loopback listeners.

use std::net::Ipv4Addr;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

use bytes::Bytes;
use http::{Response, StatusCode};
use rustls::crypto::aws_lc_rs;
use rustls::server::WebPkiClientVerifier;
use rustls::sign::SingleCertAndKey;
use rustls::{NamedGroup, RootCertStore, ServerConfig, version};
use tokio::net::{TcpListener, TcpSocket};
use tokio::runtime::Builder;
use tokio::time;
use tokio_rustls::TlsAcceptor;
use x509_parser::time::ASN1Time;

use crate::failure::Failure;
use crate::service::Service;
use crate::store::{self, Identity};
use crate::{certificates, client, failure};

const PASSWORD: &str = "basetool-test";
const TRUST: &[u8] = include_bytes!("../../docker/test-tls/basetool-test-truststore.p12");

fn identity(service: Service) -> Identity {
    let source: &[u8] = match service {
        Service::Backend => include_bytes!("../../docker/test-tls/basetool-test-backend.p12"),
        Service::Frontend => include_bytes!("../../docker/test-tls/basetool-test-frontend.p12"),
        Service::Ingest => include_bytes!("../../docker/test-tls/basetool-test-ingest.p12"),
    };
    store::decode(source, PASSWORD, TRUST, PASSWORD).expect("minted identity")
}

#[test]
fn rejects_expired_invalid_and_mismatched_credentials() {
    let mut keys = identity(Service::Backend);
    let expired = ASN1Time::from_timestamp(32_503_680_000).expect("year 3000");
    assert!(certificates::validate(&keys.ca, &keys.leaf, expired).is_err());
    let last = keys.ca.last_mut().expect("CA signature");
    *last ^= 1;
    assert!(certificates::validate(&keys.ca, &keys.leaf, ASN1Time::now()).is_err());
    let mut other = identity(Service::Frontend);
    other.private = keys.private;
    assert!(matches!(
        certificates::pair(other),
        Err(Failure::Credentials)
    ));
}

#[derive(Clone, Copy, Debug)]
enum Case {
    Ready,
    Classical,
    WrongLeaf,
    WrongServiceName,
    NoClientRequest,
    NoHttp2,
    Redirect,
    Unavailable,
    Oversize,
    Truncated,
    Stall,
}

fn server_config(service: Service, case: Case) -> ServerConfig {
    let (key, root) = certificates::pair(identity(service)).expect("server key");
    let mut roots = RootCertStore::empty();
    roots.add(root).expect("test anchor");
    let mut provider = aws_lc_rs::default_provider();
    if matches!(case, Case::Classical) {
        provider
            .kx_groups
            .retain(|group| group.name() == NamedGroup::X25519);
    }
    let provider = Arc::new(provider);
    let verifier =
        WebPkiClientVerifier::builder_with_provider(Arc::new(roots), Arc::clone(&provider))
            .build()
            .expect("client verifier");
    let builder = ServerConfig::builder_with_provider(provider)
        .with_protocol_versions(&[&version::TLS13])
        .expect("TLS 1.3");
    let auth = match case {
        Case::NoClientRequest => builder.with_no_client_auth(),
        _ => builder.with_client_cert_verifier(verifier),
    };
    let mut config = auth.with_cert_resolver(Arc::new(SingleCertAndKey::from(Arc::new(key))));
    if !matches!(case, Case::NoHttp2) {
        config.alpn_protocols = vec![b"h2".to_vec()];
    }
    config
}

#[derive(Debug, PartialEq)]
enum Observed {
    NoRequest,
    Request,
}

async fn serve(
    socket: TcpListener,
    config: ServerConfig,
    service: Service,
    case: Case,
) -> Observed {
    let (stream, _) = socket.accept().await.expect("loopback socket");
    let Ok(stream) = TlsAcceptor::from(Arc::new(config)).accept(stream).await else {
        return Observed::NoRequest;
    };
    let tls = stream.get_ref().1;
    let group = tls
        .negotiated_key_exchange_group()
        .expect("negotiated group")
        .name();
    let expected = if matches!(case, Case::Classical) {
        NamedGroup::X25519
    } else {
        NamedGroup::X25519MLKEM768
    };
    assert_eq!(group, expected);
    let Ok(mut server) = h2::server::handshake(stream).await else {
        return Observed::NoRequest;
    };
    let Some(Ok((request, mut respond))) = server.accept().await else {
        return Observed::NoRequest;
    };
    assert_eq!(request.uri().to_string(), service.url());
    assert_eq!(request.version(), http::Version::HTTP_2);
    assert_eq!(request.method(), http::Method::GET);
    drop(request);
    if matches!(case, Case::Stall) {
        while server.accept().await.is_some() {}
        return Observed::Request;
    }
    let status = match case {
        Case::Redirect => StatusCode::FOUND,
        Case::Unavailable => StatusCode::SERVICE_UNAVAILABLE,
        _ => StatusCode::OK,
    };
    let reply = Response::builder()
        .status(status)
        .body(())
        .expect("valid response");
    let mut stream = respond.send_response(reply, false).expect("headers");
    let data = match case {
        Case::Oversize => Bytes::from(vec![b'x'; 16_385]),
        _ => Bytes::from_static(b"{}"),
    };
    stream
        .send_data(data, !matches!(case, Case::Truncated))
        .expect("response body");
    if matches!(case, Case::Truncated) {
        stream.send_reset(h2::Reason::INTERNAL_ERROR);
    }
    drop(stream);
    drop(respond);
    server.graceful_shutdown();
    while let Some(Ok(_)) = server.accept().await {}
    Observed::Request
}

async fn run(service: Service, case: Case) {
    let socket = TcpListener::bind((Ipv4Addr::LOCALHOST, 0))
        .await
        .expect("loopback listener");
    let port = socket.local_addr().expect("local address").port();
    let peer = if matches!(case, Case::WrongLeaf) {
        Service::Frontend
    } else {
        service
    };
    let tls = server_config(peer, case);
    let server = tokio::spawn(serve(socket, tls, service, case));
    let signed = Arc::new(AtomicBool::new(false));
    let requested = if matches!(case, Case::WrongServiceName) {
        Service::Frontend
    } else {
        service
    };
    let config = client::configuration(requested, identity(service), Arc::clone(&signed))
        .expect("client key");
    let result = client::exchange(requested, port, config, &signed).await;
    let expected = match case {
        Case::Ready | Case::Classical => Ok(()),
        Case::WrongLeaf | Case::WrongServiceName | Case::NoClientRequest | Case::NoHttp2 => {
            Err(Failure::Tls)
        }
        Case::Redirect | Case::Unavailable => Err(Failure::Status),
        Case::Oversize | Case::Truncated => Err(Failure::Http2),
        Case::Stall => Err(Failure::Http2Timeout),
    };
    assert_eq!(result, expected, "{case:?}");
    let mut output = Vec::new();
    failure::report(result, &mut output).expect("capture diagnostic");
    assert_eq!(output.is_empty(), expected.is_ok(), "{case:?}");
    let outcome = time::timeout(Duration::from_secs(3), server)
        .await
        .expect("bounded server")
        .expect("server completed");
    match case {
        Case::WrongLeaf | Case::WrongServiceName | Case::NoClientRequest => {
            assert!(!signed.load(Ordering::Relaxed), "{case:?}");
            assert_eq!(outcome, Observed::NoRequest);
        }
        Case::NoHttp2 => assert_eq!(outcome, Observed::NoRequest),
        _ => {
            assert!(signed.load(Ordering::Relaxed), "{case:?}");
            assert_eq!(outcome, Observed::Request);
        }
    }
}

#[test]
fn authenticates_each_service_and_allows_classical_fallback() {
    let runtime = Builder::new_current_thread()
        .enable_all()
        .build()
        .expect("runtime");
    for service in Service::ALL {
        runtime.block_on(run(service, Case::Ready));
    }
    runtime.block_on(run(Service::Backend, Case::Classical));
}

#[test]
fn refuses_other_services_missing_client_auth_and_missing_http2_before_get() {
    let runtime = Builder::new_current_thread()
        .enable_all()
        .build()
        .expect("runtime");
    for case in [
        Case::WrongLeaf,
        Case::WrongServiceName,
        Case::NoClientRequest,
        Case::NoHttp2,
    ] {
        runtime.block_on(run(Service::Backend, case));
    }
}

#[test]
fn requires_a_complete_bounded_200_response() {
    let runtime = Builder::new_current_thread()
        .enable_all()
        .build()
        .expect("runtime");
    for case in [
        Case::Redirect,
        Case::Unavailable,
        Case::Oversize,
        Case::Truncated,
        Case::Stall,
    ] {
        runtime.block_on(run(Service::Backend, case));
    }
}

#[test]
fn accepts_only_one_known_management_url() {
    for service in Service::ALL {
        let url = service.url();
        assert_eq!(
            Service::from_args([url.clone().into()].into_iter()).expect("known URL"),
            service
        );
        for bad in [
            format!("{url}?query"),
            format!("{url}#fragment"),
            url.replace("localhost", "127.0.0.1"),
            url.replace("https:", "http:"),
        ] {
            assert_eq!(
                Service::from_args([bad.into()].into_iter()),
                Err(Failure::Config)
            );
        }
        assert!(Service::from_args([url.clone().into(), url.into()].into_iter()).is_err());
    }
    assert_eq!(Service::from_args(std::iter::empty()), Err(Failure::Config));
}

#[test]
fn distinguishes_tcp_failure_from_a_stalled_tls_handshake() {
    Builder::new_current_thread()
        .enable_all()
        .build()
        .expect("runtime")
        .block_on(async {
            let service = Service::Backend;
            let signed = Arc::new(AtomicBool::new(false));
            let config = client::configuration(service, identity(service), Arc::clone(&signed))
                .expect("client key");
            let socket = TcpSocket::new_v4().expect("test socket");
            socket
                .bind((Ipv4Addr::LOCALHOST, 0).into())
                .expect("bind loopback");
            let port = socket.local_addr().expect("local address").port();
            assert_eq!(
                client::exchange(service, port, config.clone(), &signed).await,
                Err(Failure::Connect)
            );
            let _listener = socket.listen(1).expect("listen without accepting");
            assert_eq!(
                client::exchange(service, port, config, &signed).await,
                Err(Failure::TlsTimeout)
            );
            assert!(!signed.load(Ordering::Relaxed));
        });
}

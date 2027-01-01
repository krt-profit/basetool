# Application readiness

The same Rust program runs inside backend, frontend and ingest. Production Compose and
Quadlet select `/app/healthcheck` with exactly one HTTPS readiness URL. A complete HTTP/2
200 returns 0 without output. Failure returns 1. The only diagnostic is a fixed token on
stderr, available in the container health history.

| Service | Management URL |
| --- | --- |
| backend | `https://localhost:11271/actuator/health/readiness` |
| frontend | `https://localhost:18091/actuator/health/readiness` |
| ingest | `https://localhost:11272/actuator/health/readiness` |

Keep the production health command override. The image default invokes the Java
`/app/healthcheck-dev` on the application port and accepts only `SPRING_PROFILES_ACTIVE=dev`.
Sandbox load explicitly selects this development launcher on its own connectors.
Starting a bare production image with the development default fails closed.

## Failure phases

| Token | What to check |
| --- | --- |
| `config` | Arguments, allowed URL, required environment and local store locations |
| `credentials` | Local store reads, PKCS#12 integrity, certificate and key checks |
| `connect` / `connect_timeout` | Loopback TCP connection |
| `tls` / `tls_timeout` | TLS handshake, peer identity, client authentication and ALPN |
| `http2` / `http2_timeout` | HTTP/2 exchange including header and body limits |
| `status` | The readiness endpoint returned a status other than 200 |
| `total_timeout` | The independent process deadline expired |
| `internal` | The probe runtime failed |

TCP and TLS share one two-second deadline. A timeout identifies where the probe was
waiting. A pause in the server JVM can delay several phases. Compare the health timestamp
with the [backend JVM timeline](../monitoring/incident-response.md#backend-pause-diagnostics).
Never infer a phase from elapsed time alone. A process killed by the container runtime
or unable to write stderr can leave no token. No diagnostic includes a URL, path, status
number, certificate, response text or library error.

## Credentials and limits

Use the service's own `SERVER_SSL_KEY_STORE` and `SERVER_SSL_KEY_STORE_PASSWORD`, plus
the CA-only `INTERNAL_TLS_TRUSTSTORE` and `INTERNAL_TLS_TRUSTSTORE_PASSWORD`. These four
values must reach the container. Production Compose must mount the independent truststore
via `BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH`. A shared file containing a key fails.
Local paths and local `file:` resources are supported. Each regular file is limited to 64 KiB.

The [workstation mint](../scripts/workstation/mint-internal-tls.sh) supplies one
`basetool` key, its leaf, its issuer and the trusted `ca` entry. The independent root
must agree byte for byte. Both integrity checks use SHA-256. The three encrypted
payloads use PBES2, PBKDF2-HMAC-SHA256 and AES-256-CBC. Each of the five derivations
requires 10,000 iterations. Rehearse a mint change with test material first.

The client connects to IPv4 loopback, offers TLS 1.3 and HTTP/2 and verifies the
[internal identity contract](../docs/adr/0527-native-readiness-probe.md).
Headers and body are each limited to 16 KiB. Connection and request each have
two seconds within a four-second total budget. Container supervision retains its
five-second timeout. There is no network fallback or retry within the program.

## Verification and dependency updates

Run `./gradlew healthcheckCheck` with Docker. It checks the frozen graph, licences,
rustfmt, Clippy and Rust tests in the pinned Linux builder. Only the test target needs
the [published test fixtures](../docker/test-tls/README.md). The release stage builds
offline from the fetched graph. No Rust toolchain enters the runtime image.

Review Cargo changes together with `Cargo.lock`, the native licence inventory and
the application image scans. Regenerate the inventory from the repository root with
the same builder after reviewing a dependency change.

```sh
docker build --target healthcheck-source -f docker/app/Dockerfile -t healthcheck-source .
docker run --rm --network none healthcheck-source python3 /work/healthcheck-notices.py > healthcheck/oss-components.json
./gradlew healthcheckCheck :frontend:generateOssLicenses
```

The public licence list includes runtime dependencies of both Linux musl targets.
The image includes their notices, `Cargo.toml` and `Cargo.lock` under
`/app/healthcheck-licenses/`. The source implementation and the inventory are inputs
to image reuse. A change must rebuild all three applications.

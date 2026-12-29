# 3. Context and scope

## 3.1 Business context

```
                         ┌───────────────────────────────────────────────┐
   Member (browser, ────►│                                               │
    installed PWA)       │                                               │◄──── Discord
                         │              PROFIT BASETOOL                  │      (login identity +
                         │                                               │       guild/role gate,
                         │   missions · hangar · Lager · job orders ·    │       via Keycloak)
                         │   refinery · Materialbörse · Kartellbank ·    │
                         │   notifications · audit · Leitung             │◄──── UEX · SC Wiki
   Exchange clients ◄───►│                                               │      (game data)
   (desktop tools and    │                                               │
    browser extensions)  │                                               │
   Maintainer  ─────────►│                                               │
   (@greluc)             │                                               │────► SMTP relay
                         └───────────────────────────────────────────────┘      (account mails)
                                │                 │                │
                                ▼                 ▼                ▼
                        Let's Encrypt        GHCR + GitHub      Backup store
                        (certificates)       + Sigstore         (off-site
                                             (images, bundles,   backup via
                                              signatures)        restic)
```

| Neighbour | Direction | What crosses the boundary | Why it is outside |
| --- | --- | --- | --- |
| **Member, browser** | in | Interactive use of every feature, over one authenticated session | The primary actor |
| **Approved exchange clients** | both | Through `/exchange/v1`, clients sync member and org-unit data, submit drafts for review, and access bank or job-order functions within the member's authority and consent. See the [exchange contract](../specs/external-exchange.md). | The owner approves each client and its scopes in the [public list](../legal/approved-clients.md). The runtime registry enforces grants and suspensions. |
| **GitHub Pages** | out | The third-party documentation at <https://krt-profit.github.io/basetool/> (`docs/exchange/`, rendered OpenAPI reference, schemas), built by `exchange-docs.yml` and deployed from `main` only; the service document's `docsUrl` points there. A static site, no runtime unit — the schemas' permanent `$id`s stay on the ingest host (REQ-XCH-002, REQ-XCH-011) | Documentation hosting |
| **Discord** | both | OAuth2 social login, guild membership, in-guild role and nickname — all asked by the Keycloak SPI, fail-closed; the applications never call Discord | An identity the organisation already uses; the tool does not own it |
| **Keycloak** | — | *Inside* the boundary as a deployed component, but *outside* the applications: they never see a credential | See §5 |
| **UEX** | out | Commodity prices and the live game version every hour, price ranges about every six hours, item prices, the universe's locations, vehicles, refinery methods and yields, the jump points between the systems and the distances between orbits (`catalogue/internal/UexClient`), all without a token ([`trade-routes.md`](../specs/trade-routes.md), REQ-TRADE-001, -002, -010, -028, -198) | Third-party game-economy data |
| **Star Citizen wiki** | out | Versioned game reference data synchronised by the backend (`catalogue.internal.ScWikiClient`) | Third-party game data |
| **scmdb (`KrovaxCode/SCMDB_DATA`)** | out | The LIVE list of known errors in CIG's game data for the imported build, read from `raw.githubusercontent.com` before each P4K APPLY (`ScmdbDataClient`, REQ-P4K-096) | Community corrections, used with scmdb's consent |
| **SMTP relay** | out | Lettermint (EU, [processors.md](../privacy/processors.md#outbound-e-mail-relay)): Keycloak's address confirmation and password reset, and the backend's approval and rejection notices (`REQ-NOTIF-013/-014`, a no-op unless `SPRING_MAIL_HOST` is set) | Mail delivery is not something to host |
| **Let's Encrypt** | out | ACME HTTP-01 for the three public names | Certificate authority |
| **GHCR / GitHub / Sigstore** | out | Signed images, the promotable config and provider-JAR bundles, provenance and attestations; the host verifies every digest against Sigstore before applying it (`REQ-OPS-015`) | Build and distribution |
| **Backup store (`rest-server`)** | out | The nightly encrypted restic backup; append-only for the host (ADR-0496) | Off-site storage, deliberately not on the same host or provider account |

> [!note] WoltLab is not a neighbour yet
> The organisation's forum is intended to become the roster's source of truth. Nothing in the code talks to it or anticipates it today.

## 3.2 Technical context — what is reachable from the internet

Exactly **three** names resolve to the host, and all three terminate on the same edge. A kernel
redirect hands `:80`/tcp and `:443`/tcp+udp to the edge, which runs in the host's network namespace,
sees each client's own address and terminates TLS 1.2 and 1.3 for HTTP/1.1, HTTP/2 and HTTP/3
(ADR-0439, REQ-SEC-093).

| Public name | Terminates at | Reaches | Notes |
| --- | --- | --- | --- |
| `profit-base.online` | edge (nginx) | `frontend`; `keycloak` under `/auth` | The whole interactive UI, and identity on the same origin (ADR-0166). The landing page and the legal pages are the only unauthenticated content (ADR-0159). |
| `ingest.profit-base.online` | edge | `ingest` | The exchange API (`/exchange/v1`) for approved clients. The OpenAPI document and schemas are public. The registry refuses unapproved clients on member routes (`403 CLIENT_NOT_ALLOWED`). |
| `grafana.profit-base.online` | edge | `grafana` | Operator-facing, behind Grafana's own OIDC login against the same Keycloak. |

Everything else — the backend's REST API, both PostgreSQL instances, both Redis instances, Prometheus, Loki,
Tempo, Alertmanager and every exporter — is reachable only on the container network or on loopback.

**The ingest gateway is the single public API entry point, and the backend is internal-only**
(ADR-0268). `/exchange/v1/**` and the connected-apps surface on `ingest.profit-base.online` are the
whole public API of the system; the backend's `11261` connector and its `11271` management port are
reached by the frontend, the ingest gateway and the Keycloak SPI over container networks, and by
nothing else. That is why the gateway exists at all: it takes the internet-facing exposure so the
backend does not have to.

`api.profit-base.online` was the exception from 2026-08-18 until 2026-10-17 — a vhost opened for the
native Android app (ADR-0135) and removed with it (ADR-0268, #2672), together with the DNS record,
the certificate SAN and the `net-proxy-api` network. Because a closed hole emits no signal of its
own, a probe now asserts the absence: the name must carry no address record, `11261` and `11271`
must refuse a connection on the public address, and no edge hostname may answer the backend's API
(REQ-OBS-012).

> [!note] Two certificate directories exist and nothing serves them
> `edge-certs` carries a `keycloak.<domain>` directory left from when Keycloak had its own vhost
> (before ADR-0166 moved identity to `/auth` on the app origin), and since #2672 an
> `api.<domain>` one left from the retired API vhost. Both are served by nothing and renewed by
> nothing — `acme` only writes the directories `ACME_HOSTS` names; they are recorded so that
> counting five directories against three live vhosts does not read as a missing certificate.
> §11.8 carries them as known debt.

## 3.3 What is deliberately out of scope

- **Multi-tenancy across organisations.** The OrgUnit model divides *one* organisation. A second
  customer would be a second deployment, and nothing is built to make that cheap.
- **Public API access.** The exchange API (epic #2078) publishes its contract so approved clients
  can be built against it, but that is documentation of a restricted interface, not an invitation:
  it opens a narrow, capability-scoped contract to clients approved one by one in a public issue and
  PR, never the backend API (ADR-0216). The extractor's own `/v1` contract (`REQ-INGEST-010`) was
  retired with its routes on 2026-09-28.
- **Handover and location of traded goods.** The Materialbörse matches offers to requests and then
  gets out of the way; where and when members meet stays off-tool and private, on purpose.
- **Payment of any kind.** The Kartellbank is a ledger of in-game currency. No real money, no
  payment provider, nothing in scope for PCI.

### External catalogue snapshot boundary

UEX supplies trade/category data; SC Wiki supplies versioned game evidence. A Wiki run pins one
build across lists, details and statistics. Its player-relevant import scope differs from the
all-asset identity census used to protect known filtered records. Derived UEX information inside
Wiki payloads is identified as such and never becomes a second independent price authority.
Canonical rules: [REQ-DATA-032…038](../specs/data-persistence.md#req-data-032--one-wiki-snapshot-context-governs-every-request-of-a-sync-run),
[ADR-0349](../adr/0349-external-catalogue-identity-presence-and-application.md).

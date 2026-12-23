# Processors and recipients (Art. 28 GDPR)

> **Doc type:** Living document — kept in sync with `main`. Last reviewed: 2026-12-01.

Every third party that can reach personal data, what role it plays, and what has to be in place for
it. A party is a **processor** when it processes on the controller's instructions (Art. 28 — a data
processing agreement is required), an **independent controller** when it decides its own purposes
(no processing agreement; the transfer is disclosed instead), and neither when it never receives
personal data at all.

The distinction matters practically: adding a processor is a paperwork obligation, adding an
independent controller is a disclosure obligation, and getting the two the wrong way round produces
either a missing contract or a missing paragraph in the privacy policy.

---

## Processors (Art. 28 — processing agreement required)

### Hosting provider

- **Role:** processor. Operates the infrastructure the whole application runs on.
- **Reaches:** everything, by the nature of hosting.
- **Location:** Germany (EU) — no third-country transfer.
- **Named in the privacy policy:** yes, with address, in the *External hosting* section.
- **Processing agreement:** in place — **data processing agreement dated 2026-07-20 with Hetzner as
  the host of the virtual machine**. The executed copy is filed outside this repository; only its
  existence and date are recorded here.
- **Last confirmed:** 2026-09-15. On 2026-09-22 production moved to a new virtual machine (Rocky
  Linux 10, rootless Podman) **at the same provider**, so neither the processor nor the location
  changed.

### Outbound e-mail relay

- **Role:** processor. Delivers every e-mail the platform sends: Keycloak's address confirmation and
  password reset, and the backend's transactional channel (REQ-NOTIF-013).
- **Provider:** Lettermint B.V., Willemsvaart 16 B, 8019 AB Zwolle, Netherlands. SMTP relay
  `smtp.lettermint.co`; Keycloak's realm e-mail settings and the backend's `SPRING_MAIL_*` point at it.
- **Reaches:** the recipient's e-mail address, the message content (confirmation and reset links, the
  approval or refusal decision with its reason, the admin notice carrying the new registrant's
  handle) and delivery events. Kept by the provider for 28 days; its logs at most 14 days.
- **Location:** EU only (sub-processors UpCloud, Netherlands; OVH, Germany; Postmastery,
  Netherlands) — no third-country transfer.
- **Named in the privacy policy:** yes, with address, in the e-mail section and among the recipients.
- **Processing agreement:** the provider's data processing agreement is part of its terms and applies
  with the account. The accepted version is filed outside this repository.
- **Before the relay carries production mail:** the sending domain's SPF, DKIM and DMARC records are
  in place, Keycloak and the backend point at the relay, and the previous mailbox's app password is
  revoked. The `MailDroppedConfigDrift` alert covers a backend left without an SMTP host.

---

## Independent controllers (no processing agreement; disclosure instead)

### Discord

- **Role:** independent controller. Members may authenticate with a Discord account; Discord decides
  its own purposes for the data it holds.
- **Exchanged:** the authentication handshake — Discord returns the account id, username, possibly an
  e-mail address and an avatar; the guild membership and roles are read with the member's
  authorisation to verify eligibility. Of this the tool **persists only** the Discord account id and
  the guild nickname.
- **Third country:** the EU entity is the contracting party, with a US parent involved in the
  service. The transfer, and the mechanism the provider relies on, are disclosed in the privacy
  policy's Discord section.
- **Named in the privacy policy:** yes, with both entities and a link to Discord's own policy.

### Providers of approved exchange clients

- **Role:** third-party providers are independent controllers for their software's processing.
  The project records no processing on the operator's behalf or joint controllership for third-party
  client software. Members choose which client to connect. The operator defines the clients'
  approved capabilities. Providers publish their own privacy statement under the
  [approval criteria](../exchange/onboarding.md#criteria).
- **Data available to a client:** the public approval, registry grant, member consent and the
  member's permissions in the relevant unit or bank account determine access. Alongside the
  member's own data and aggregate unit totals, specific permissions allow named stock entries,
  rosters, order details with free text, assignees and bank bookings or requests. The member's
  name-withholding choice applies to the fields specified in REQ-XCH-044. The API does not expose
  account e-mail addresses. [Processing record A11](processing-activities.md#a11--connected-applications-the-exchange-api)
  lists the data and its retention by purpose.
- **Transfer:** approved clients process Basetool data on the member's device. The
  [integration terms](../exchange/onboarding.md#terms-of-the-integration) prohibit telemetry and
  onward transfer. The approval criteria set additional storage limits for bank and job-order data.
- **Public disclosure:** section 13 of the privacy notice describes the data a connected application
  can receive. The [approved-client list](../legal/approved-clients.md) identifies each provider
  and its approved capabilities. Adding a client to the list leaves the terms consent version intact
  (REQ-SEC-028). The discontinued SC Extractor is the Basetool operator's own
  software. Section 14 describes processing for members who still use an existing installation.

---

## Not recipients

Listed so the question does not get re-opened every review:

- **UEX and the Star Citizen Wiki** — outbound catalogue synchronisation. The tool *reads* game data
  from them; no personal data is sent.
- **The container registry and the CI provider** (GitHub Container Registry, GitHub Actions) —
  receive source and build artifacts, not personal data from the production database.
- **Alert delivery** — Alertmanager sends alerts by e-mail through an SMTP relay and a heartbeat to
  an external dead-man's-switch service ([Alertmanager configuration](../../monitoring/alertmanager/alertmanager.yml.tmpl)).
  The relay receives the configured
  operator address. Alert labels and annotations must omit member data (REQ-OBS-006/-007).
- **The certificate authority and the signature transparency log** — the ACME client and `cosign`
  exchange certificates and signatures, never member data.
- **The monitoring stack** (Prometheus, Loki, Tempo, Grafana, Alertmanager) — self-hosted alongside
  the application, not a third party. It does hold personal data (IP addresses in the log streams),
  which is why its retention windows are in the record of processing activities.
- **The backup store** (an append-only `rest-server`) and its copies — **operated by the
  controller on their own hardware**, confirmed 2026-12-23. No third party receives the repository,
  so there is no processing agreement to hold and nothing to name as a recipient in the privacy
  policy. The independence the off-site property requires is satisfied by separate hardware, not by a
  separate organisation (REQ-OPS-008). The blobs are client-side encrypted regardless, which is what
  makes the arrangement robust to the target ever moving.
  **If the store is ever moved to a hosted service, that service becomes a processor** and all three
  obligations in the checklist below apply.

---

## Review checklist

Run through this whenever an integration is added, changed or removed — the trigger is a new
outbound call or a new place data can leave, not a calendar date:

- [ ] Is the new party a processor, an independent controller, or neither?
- [ ] If a processor: is there an executed processing agreement, and is it filed?
- [ ] Is it named in the privacy policy's recipients section?
- [ ] Does a third-country transfer occur, and on what mechanism?
- [ ] Is it in the record of processing activities' recipients table?
- [ ] Does anything it receives need a retention window of its own?

# ADR-0228 — A login forms provider shows the device code on the consent page

- **Status:** Accepted — owner decision 2026-09-27 (option A of the second security review's M1).
- **Date:** 2026-09-27
- **Deciders:** @greluc
- **Related:** spec [`external-exchange.md`](../specs/external-exchange.md) (`REQ-XCH-005`,
  `REQ-XCH-027`) · [ADR-0217](0217-third-party-clients-are-public-device-grant-clients-in-a-db-registry.md) ·
  [ADR-0055](0055-keycloak-spi-jar-as-promotable-oci-artifact.md) ·
  [ADR-0226](0226-a-keycloak-admin-extension-ends-one-client-inside-a-shared-session.md)

## Context

An attacker can start a device login with a public client id and send a member the genuine
`verification_uri_complete` link. Keycloak's `DeviceEndpoint` then skips the page where the code is
typed, and with it the theme's RFC 8628 §5.4 warning; a member signed in through SSO sees only the
consent page (security review 2 of #2092, M1). The owner decided that the consent page carries the
same warning and shows the user code, so the member can compare it with the code on their PC, and
that clients show only the bare `verification_uri`.

Keycloak 26.7.4 gives the consent page (`login-oauth-grant.ftl`) only `OAuthGrantBean` — the session
code, the client and the requested scopes — plus the common beans. The verified code lives only in
the authentication session's client note `OAUTH2_DEVICE_VERIFIED_USER_CODE`, which no bean exposes,
so the theme alone cannot show it.

## Decision

1. **`keycloak-spi` adds a login forms provider** (`DeviceConsentLoginFormsProviderFactory`, id
   `krt-freemarker`) that extends Keycloak's `FreeMarkerLoginFormsProviderFactory`. Its provider
   renders every page as Keycloak's own does and, on the consent page, sets the template attribute
   `krtDeviceUserCode` from that client note, in the display form the client was given
   (`OAuth2DeviceUserCodeProvider.display`). Outside a device login the attribute is absent.
2. **It becomes the `login` SPI's default by its `order()` of 100, with no configuration.** Keycloak
   picks a default provider in `DefaultKeycloakSessionFactory.resolveDefaultProvider`: a configured
   `spi-login--provider` wins, otherwise the factory with the highest positive `order()`. The Quarkus
   distribution calls the same method when it augments the server (`KeycloakProcessor.checkProviders`
   in `keycloak-quarkus-server-deployment` 26.7.4), and `start` without `--optimized` augments again
   whenever the providers change. No compose file, Quadlet unit or realm setting changes, and the
   production step is the usual SPI jar update.
3. **`login-oauth-grant.ftl` shows the warning and the code** when the attribute is present, in the
   theme's warning box, with its own DE/EN messages. Without the SPI jar the page renders as before.

## Consequences

- A member who follows a code link still sees the warning and the code before „Erlauben".
- The provider extends `FreeMarkerLoginFormsProvider` in `keycloak-services` and implements the
  internal `login` SPI; Keycloak logs `KC-SERVICES0047` for it at start, as for the Discord
  providers. **Every Keycloak upgrade re-checks** that the class, its constructor, the protected
  `authenticationSession` and `attributes` fields, `createOAuthGrant`, the client note name and the
  default-provider rule are unchanged, and renders the device consent page once (the sandbox smoke
  test does it).
- Another extension that also replaces the `login` SPI would compete by `order()`; there is none.

## Alternatives considered

- **The warning without the code, theme only**, conditioned on the client's device-grant attribute.
  No Keycloak internals, but the member cannot compare codes. Rejected by the owner.
- **Selecting the provider with `KC_SPI_LOGIN__PROVIDER`.** Works too, but adds a setting to every
  stack for no gain once the order decides. Not needed.
- **Reading the code from the page URL in JavaScript.** Present only when the member was already
  signed in; a sign-in in between loses it. Rejected.

## Amendment 1 — 2026-09-28: the consent intro claims nothing the page cannot know

- **Deciders:** @greluc (owner decision in chat, 2026-09-28, option C of finding G5-L1 of the final
  security review of #2092)

The consent page's intro (`krtOauthGrantIntro`) said the application does not learn the member's
name, e-mail address or roles. It was shown for every client, and it was false for any client whose
granted scopes or own mappers carry that data — above all `basetool-sc-extractor` before the go-live
apply of its exchange-only shape, which still had `profile`, `email` and `roles` as default scopes.
The template cannot tell reliably: `oauth.clientScopesRequested` holds only the scopes shown on the
consent screen, by consent text, and neither a hidden scope such as `microprofile-jwt` (`upn`, realm
roles as `groups`) nor a client-level mapper appears in it.

**The intro now states only what the page itself shows:** „Die Anwendung erhält nur die unten
aufgeführten Rechte." / "The application receives only the rights listed below." It is true for
every client, so it stays unconditional. The message key is unchanged.

Rejected: matching the profile, e-mail and roles consent texts in the template (misses hidden scopes
and client mappers); having `krt-freemarker` compute a flag from the effective scopes and mappers
(reliable, but more Keycloak-internal surface for a sentence the page does not need); keeping the
sentence and relying on applying the extractor's shape on release day (a false statement in the
window between the two).

## Amendment 2 — 2026-12-23: the provider also repairs the expired page's language links

- **Related:** spec [`discord-integration.md`](../specs/discord-integration.md) (`REQ-SEC-071`)

A used Discord button or callback ends on Keycloak's expired page, rendered at
`/broker/discord/{login|endpoint}`. For this page alone `FreeMarkerLoginFormsProvider` (26.8.4, and
Keycloak's `main` on 2026-12-23) builds the language links from the request path plus `client_id`,
`tab_id` and `client_data`. It does so to let a login action's expired page stay in place when the
language changes. The broker endpoints need `session_code` or `state` as well, so on their paths
every language link answered `400` and logged an `ERROR`. In production these
lines came in pairs, one per language, from crawlers that follow every link of the login pages.

**`krt-freemarker` overrides `createCommonAttributes`** and, only for the expired page on a broker
path, replaces the `locale` attribute with one built from the page's action URI: the login's last
step, which the page's own continue link opens. The chosen language applies there, and the visitor
is back in the login. Login-action paths keep Keycloak's links.

An upgrade re-checks, beside the list above, that `createCommonAttributes`, the `actionUri` field,
the `locale` attribute and `LocaleBean`'s constructor are unchanged. The override goes once Keycloak
builds working links for a broker path itself.

Rejected: rewriting the links in the theme (FreeMarker cannot change the bean, and the theme has no
automated test); putting the used `session_code` or `state` back into the links (keeps the visitor
on a dead page and copies login state into more URLs); dropping the log line or answering the
incomplete request at the edge (hides the symptom, the links stay broken).

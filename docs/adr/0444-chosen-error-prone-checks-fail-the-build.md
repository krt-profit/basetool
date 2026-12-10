# ADR-0444 — Chosen Error Prone checks fail the build

- **Status:** Accepted — Amendment 1 turns on `-Werror`
- **Date:** 2026-12-10
- **Deciders:** Repository owner (@greluc) — point 2 of the review of build-enforced rules for
  agent-written Java, taken over 2026-12-10
- **Related:** spec REQ-OPS-071 ([`deployment-delivery.md`](../specs/deployment-delivery.md)) ·
  [ADR-0237](0237-error-prone-and-nullaway-check-the-nullness-annotations-at-compile-time.md)
  (Error Prone and NullAway; this ADR amends its decision 3: the listed checks run as errors) ·
  [ADR-0238](0238-a-switch-over-a-project-enum-has-no-default.md) (switches over project enums) ·
  `build-logic/src/main/kotlin/basetool.errorprone-conventions.gradle.kts`

## Context

ADR-0237 runs Error Prone's own checks at their default severities on the backend's `compileJava`.
A warning does not fail the build: there is no `-Werror`, and `basetool.java-conventions` raises
`-Xmaxwarns` to 10,000, so a finding scrolls past in a green build and the next one joins it.
Code written by an agent adds such findings unnoticed; a check is a rule only once it fails.

On 2026-12-10 the backend compiled with seven Error Prone warnings (three `InvalidParam`, two
`JdkObsolete`, one `StringSplitter`, one `ExposedPrivateType`) and one javac warning: `RestTemplate`
is deprecated for removal, and `SecurityConfig` hands one to the JWK-set decoder builder of Spring
Security, which takes nothing but a `RestOperations`.

Two checks were silenced in the code against ADR-0237 decision 3: `EqualsGetClass` on
`AbstractEntity.equals`, and `MultipleNullnessAnnotations` on `RefineryGoodDto.inputMaterial` and
`RefineryOrderDto.location`. Error Prone matches nullness annotations by simple name, so it reads
Bean Validation's `@NotNull`, a constraint on a request payload, as a nullness annotation. Both
components carry it beside JetBrains' `@Nullable`, and both are true: an import draft whose scan
matched no material or location carries `null`, and a write requires the value.

## Decision

1. **The checks of `errorChecks` fail the build** (`CheckSeverity.ERROR`): `ExposedPrivateType`,
   `InvalidParam`, `JdkObsolete`, `MissingCasesInEnumSwitch`, `ModifyCollectionInEnhancedForLoop`,
   `NonAtomicVolatileUpdate`, `StringCaseLocaleUsage` and `StringSplitter`. The code base has no
   finding of any of them.
2. **The list is a ratchet.** A check joins once the code base has no finding of it; a check leaves
   only by a new decision.
3. **`UnnecessaryDefaultInEnumSwitch` stays off.** It cannot tell a project enum from a foreign one:
   on a switch over a JDK or Spring enum that names every constant it would fail the `default`
   ADR-0238 decision 5 keeps. ADR-0238 decision 1 stays a review rule; javac checks the exhaustive
   forms of decision 2.
4. **No Error Prone check is suppressed in the code** (ADR-0237 decision 3, unchanged).
   `AbstractEntity` compares persistent classes through one helper it shares with `hashCode`, which
   leaves `EqualsGetClass` nothing to report. `MultipleNullnessAnnotations` is switched off in the
   build script: NullAway treats an element that carries `@Nullable` as nullable whatever else it
   carries, so the check adds no nullness guarantee, and its only findings are the constraint pairs
   above.
5. **`-Werror` stays off** while the `RestTemplate` warning stands. A follow-up issue moves the
   JWK-set decoder off `RestTemplate` and then turns every compile warning into an error. Carried
   out by Amendment 1.

## Consequences

- A `toLowerCase()` without a `Locale`, a non-atomic `volatile` update, a collection changed inside
  its own for-each loop or a `@param` that names no parameter fails `:backend:compileJava`, in CI
  and on the agent's own machine.
- A new Error Prone release that adds findings to a listed check blocks the version bump until they
  are fixed, as ADR-0237 already accepts for NullAway.
- Every other Error Prone check still only warns; the list grows check by check.
- A contradictory JetBrains pair (`@NotNull` beside `@Nullable`) is no longer reported by Error
  Prone; NullAway reads it as nullable.

## Alternatives considered

- **`-Werror` now** — the `RestTemplate` warning fails the build, and moving off it is a change of
  its own.
- **`-Werror` with `-Xlint:-removal`** — hides the next deprecation for removal, which is the
  warning most worth seeing before a framework bump.
- **`UnnecessaryDefaultInEnumSwitch` at `ERROR` and decision 5 of ADR-0238 dropped** — changes an
  owner decision for a check that has no finding today.
- **Keep the two suppressions and allow site-local ones** — reopens ADR-0237 decision 3, which keeps
  every switched-off check in one file.
- **Split `RefineryGoodDto` into a request and a draft type** — changes the published Exchange
  schema (`exchange-relay.openapi.json`) to silence a check that guards nothing NullAway does not.

## Implementation (2026-12-10)

- `basetool.errorprone-conventions` sets the eight checks to `ERROR` and switches
  `MultipleNullnessAnnotations` off beside `StringConcatToTextBlock` and `UnrecognisedJavadocTag`.
- The seven findings are fixed: `LoanerMatrixParser` splits with limit `-1` (its loop already
  skipped the empty items, so the result is the same); `HangarCatalogueLoaners` uses `NavigableSet`;
  `P4kSeededShipRetirement.Candidate` is package-private like the record that exposes it; three
  `@return` / `@param` texts no longer read as parameter names.
- `AbstractEntity.equals` and `hashCode` share `persistentClassOf`, with the same results as before;
  `AbstractEntityTest` pins equality by class and id, and a Hibernate proxy that equals its entity
  without being initialised.
- A full recompile (`--rerun`) reports no Error Prone finding; the `RestTemplate` warning remains.
  A planted class with `toLowerCase()`, `counter++` on a `volatile` field and `remove` inside a
  for-each loop fails `:backend:compileJava` with `StringCaseLocaleUsage`,
  `NonAtomicVolatileUpdate` and `ModifyCollectionInEnhancedForLoop` as errors.

## Amendment 1 (2026-12-10) — every warning of the backend's `compileJava` fails the build

Decision 5 is carried out: `basetool.errorprone-conventions` passes `-Werror` to the backend's
`compileJava`.

The JWK-set decoder no longer takes a `RestTemplate`. `SecurityConfig.buildDecoder` hands
`NimbusJwtDecoder.withJwkSource` a `RestClientJwkSetSource`: a Nimbus `JWKSetSource` that fetches
the set with one `GET` through a `RestClient` on the same pinned `keycloak-trust` request factory
(REQ-SEC-024, REQ-SEC-093). Nimbus's `JWKSourceBuilder` wraps it as Spring Security's own
JWK-set-URI builder wraps its source (cache on, no refresh ahead, no rate limit), so the cache
lifetime and the refetch on an unknown key id stay Nimbus's and only the fetch is ours. Spring
Security has no `RestClient` successor for its builder yet
([spring-security#19027](https://github.com/spring-projects/spring-security/issues/19027)); once it
ships, the decoder moves back to Spring Security's builder and the class goes. @greluc lifted the
backend's share of the hold in `docs/dependency-pins.md` for this (#3564), which waited for that
successor so as not to own the JWK cache and refresh path. #3564 stays open for the move back; the
ingest's decoder and the frontend's back-channel clients stay held.

- **`-Werror` covers every warning of the main sources**: javac's `deprecation`, `removal` and
  `unchecked` lint and every Error Prone check still at warning severity. A deprecated API is
  replaced, not suppressed (`docs/agents/lint-and-push.md`); `-Xlint:-removal` stays rejected.
- **The list of decision 1 stays.** A check named there stays an error if a later decision drops
  `-Werror`, and a check joins it as before.
- **The test source sets and the other modules are unchanged**: Error Prone does not run on them,
  and their warnings do not fail the build.

Consequences: a framework bump that deprecates an API the backend calls fails `:backend:compileJava`
until the call moves, and a new Error Prone release that adds a warning-level finding blocks its bump
as an error-level one does.

Implementation: `:backend:compileJava --rerun` prints no warning. A planted `new RestTemplate()`
fails it with `[removal]`, a planted `==` between two `String`s with `[ReferenceEquality]`, each
reported as "warnings found and -Werror specified". `SecurityConfigInternalJwksDecoderTest` proves
through `buildDecoder` that the pinned decoder fetches the keys once over mutual TLS 1.3 and HTTP/2,
that an upstream `503` surfaces as a key-source failure carrying the `HttpServerErrorException`
(which `IdentityProviderUnavailableFilter` answers with `503`), and that a Keycloak outside the pin
is refused before any request.

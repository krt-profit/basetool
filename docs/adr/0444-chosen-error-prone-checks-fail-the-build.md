# ADR-0444 — Chosen Error Prone checks fail the build

- **Status:** Accepted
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
   JWK-set decoder off `RestTemplate` and then turns every compile warning into an error.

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

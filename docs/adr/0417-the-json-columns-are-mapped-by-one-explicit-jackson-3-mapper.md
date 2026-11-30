# ADR-0417 — The JSON columns are mapped by one explicit Jackson 3 mapper

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** @greluc
- **Related:** spec REQ-DATA-049 · REQ-DATA-001 · REQ-SEC-058 ·
  [`V455__json_column_instants_as_iso_strings.sql`](../../backend/src/main/resources/db/migration/V455__json_column_instants_as_iso_strings.sql)

## Context

Eight backend columns hold JSON through `@JdbcTypeCode(SqlTypes.JSON)`: the Wiki evidence of game
items, blueprints and materials, the quantity provenance of stock, and the change, fragment and fact
histories of material claims and provisions. Hibernate 7.4 chose their mapper by class-path
detection: the Jackson 2 mapper when `com.fasterxml.jackson.databind` is present, else the Jackson 3
mapper, else JSON-B. The application itself maps JSON with Jackson 3; Jackson 2 reaches the backend
only transitively, through Flyway. Hibernate's Jackson 2 mapper also registers every Jackson module
it discovers on the class path.

So the stored format followed the dependency graph. When springdoc 3.2.1 stopped bringing Jackson
2's `jackson-datatype-jsr310`, every JSON write holding an `Instant` failed; the dependency sweep of
2026-11-29 declared the module as `runtimeOnly` to restore it. A later change — Flyway dropping
Jackson 2, or a module joining the class path — could switch the mapper or the format without a
failing build.

A read-only query of production on 2026-11-30 found every stored `Instant` in Jackson 2's form,
decimal epoch seconds with nine fraction digits: 12 797 `game_item.wiki_metadata.sourceUpdatedAt`,
25 009 UEX price `updatedAt` inside it, one `material_claim.changes[].recordedAt` and no
`material_provision_credit.fact_history` entry yet. The REST API writes the same instants as
ISO-8601 strings, and the member's data export (REQ-SEC-058) copies `changes` and `fact_history`
verbatim.

## Decision

1. **Hibernate gets one Jackson 3 `JsonMapper`, built in code.** `platform.internal.JsonColumnFormatConfig`
   hands a `Jackson3JsonFormatMapper` instance to `hibernate.type.json_format_mapper`. Nothing is
   detected and no module is discovered; the class path no longer takes part.
2. **The stored form is Jackson 3's own.** An `Instant` is an ISO-8601 UTC string as
   `Instant.toString()` prints it (the fraction in groups of three digits, none for a whole
   second), an enum is its name. The mapper pins these features rather than relying on defaults:
   timestamps off, enums by name not `toString()`, decimal epoch seconds read as seconds and
   nanoseconds, an explicit `null` for a primitive read as its default, and an unknown property
   refused — the last two keep the read contract the Jackson 2 mapper had.
3. **V455 converts what is stored.** One migration rewrites every numeric instant of the four
   paths above into that string, in one transaction, so each column holds one form. The mapper
   still reads decimal epoch seconds.
4. **The backend declares no Jackson 2 dependency for persistence.** The `runtimeOnly`
   `jackson-datatype-jsr310` goes.

## Consequences

- A dependency change can no longer change the stored format or break a JSON write. A Jackson
  upgrade that changes the form fails `JsonColumnFormatConfigTest`.
- The data export shows the instants of `changes` and `factChanges` in the same ISO form as the
  API.
- The column mapper is independent of Spring's primary `JsonMapper`: REST customisations such as the
  normalised-string deserializer do not reach stored data, and a change to the column format does
  not reach the API.
- The deploy runs V455 once: about 12 800 `game_item` rows are rewritten, and the one
  `material_claim` row marks its job order for the exchange fingerprint worker, whose fingerprint
  does not read `changes`.

## Alternatives considered

- **Pin the Jackson 2 mapper** (`hibernate.type.json_format_mapper=jackson` with explicit Jackson
  2 dependencies). It keeps the format, but keeps a second Jackson generation alive in the backend
  for persistence alone, and the mapper still registers whatever modules it discovers.
- **Hibernate's `jackson3` strategy.** It selects Jackson 3, but builds the mapper with Jackson 2
  defaults plus module discovery, so the class path still decides part of the format.
- **Spring's primary `JsonMapper`.** It would couple the stored format to the REST layer's
  customisations; the string normaliser would rewrite stored strings on every read.
- **Jackson 3 writing timestamps.** No migration, but the stored instants would stay unreadable
  numbers in the export and differ from the API.
- **Keep the old rows numeric.** A smaller change, but every column would hold two forms until each
  row happened to be rewritten; @greluc chose the migration.

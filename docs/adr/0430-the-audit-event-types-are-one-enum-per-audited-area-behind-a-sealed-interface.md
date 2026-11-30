# ADR-0430 — The audit event types are one enum per audited area behind a sealed interface

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-AUDIT-001 ([`audit.md`](../specs/audit.md)) · amends [ADR-0037](0037-shared-multi-domain-activity-audit-log.md) (one `AuditEventType` enum) · [ADR-0238](0238-a-switch-over-a-project-enum-has-no-default.md) · issue #3835

## Context

`AuditEventType` was one enum of 389 constants over the fifteen `AuditDomain`s, each constant
carrying its domain as a constructor argument. With a Javadoc line or more per constant the file
reached 1018 lines and passed Checkstyle only through a per-file `FileLength` cap above the default
of 1000; every new audited activity would have had to raise that cap again. A Java enum cannot be
spread over several files, so the vocabulary has to become more than one type to fit.

The names are durable data: `audit_event.event_type` stores them, the admin viewer's per-area
filters and the `admin.audit.event.<TYPE>` labels name them, the JSON export and the
`AuditEventDto.eventType` property carry them, and the frontend's tests read them as the string
enum of the committed `openapi.json`. None of these may change.

## Decision

**`AuditEventType` is a sealed interface; each `AuditDomain` declares its types in an enum of its
own, `<Area>AuditEventType`, in `audit.api`.**

- The interface declares `name()` (the stored and API value) and `domain()`, and the statics
  `values()` and `valueOf(String)`. It permits exactly the fifteen area enums
  (`InventoryAuditEventType` … `PatchChangeAuditEventType`); each enum's `domain()` returns its
  area, so a type can no longer name a domain other than its enum's. The interface is
  `@Immutable` (Error Prone): every implementation is an enum without state.
- The interface's nested holder `Vocabulary` builds the vocabulary with an exhaustive switch over
  `AuditDomain` (ADR-0238), ordered by domain and then by declaration, and indexes it by name. A
  name two areas declare fails the class initialisation and so the application start. The holder
  has no accessible member: the `api` package publishes every class it holds, and the layers of a
  module stay acyclic, so neither a package-private class in `api` nor a class in `internal` can
  hold it.
- Persistence: `AuditEventTypeConverter` stores `name()` and reads it back through `valueOf`, the
  same strings `@Enumerated(STRING)` wrote, so no migration runs and stored rows read as before.
- HTTP: `AuditEventTypeFormatter` binds the viewer's `eventType` parameter by name; an empty value
  binds no filter and an unknown name is a 400, as with the enum.
- JSON: Jackson writes the constant's name and reads it through `valueOf`.
- OpenAPI: `AuditEventTypeOpenApi` documents every `AuditEventType` property and parameter as one
  string enum of all names, in the order of `values()`.
- Callers name the area's enum (`HangarAuditEventType.HANGAR_SHIP_CREATED`); code that handles any
  type keeps the interface (`AuditRecorder.record`, `AuditEvent.eventType`, `AuditEventDto`).
- The nine cross-area `*_CATALOGUE_REASSIGNED` constants that headed the old enum moved into the
  enums of their own areas; no constant changed its name or its domain.
- The per-file `FileLength` exception for `AuditEventType` is removed; every area enum fits the
  default cap (the largest, `CatalogueAuditEventType`, holds 81 constants).

## Consequences

- **Stored names, API values, domains, the viewer's filters and the labels are unchanged.** The
  `openapi.json` enum holds the same 389 names; only the nine moved constants changed place in it.
  `AuditEventTypeTest` round-trips every type through its stored name with its domain and pins
  that each area enum holds one domain, no two areas share a name and every permitted enum is in
  the vocabulary.
- **A new event type goes into its area's enum**; the frontend's filter list, the labels and the
  REQ-AUDIT-001 coverage list follow as before.
- **A new audited area is one more enum**, named in `permits`; the registry's switch over
  `AuditDomain` in `Vocabulary` fails to compile until it lists it.
- **`EnumSet`, `EnumMap` and a `switch` over all types are no longer available on the interface**;
  none existed. A switch over one area's enum still is.
- About 280 caller files changed only the qualifier and the import.

## Alternatives considered

- **Raise the cap, or shorten the constants' Javadoc to fit.** Shortening buys about 150 lines and
  removes the documentation where the type is used; both leave the next additions with the same
  problem.
- **One enum per owning module** (`hangar.api.HangarAuditEventType` and so on). A sealed interface
  in the unnamed module must have its permitted types in its own package, and the audit module
  would depend on every domain module that depends on it. A non-sealed interface leaves the
  registry without a complete list.
- **Store the type as a plain `String` with constants per area.** Loses the closed vocabulary, the
  compile-time check of a recorded type and the typed API schema.
- **One interface with a hand-written list of all enums instead of the switch.** The exhaustive
  switch over `AuditDomain` is checked by the compiler; a list is not.

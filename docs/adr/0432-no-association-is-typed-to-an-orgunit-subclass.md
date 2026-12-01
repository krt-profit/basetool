# ADR-0432 — No association is typed to an `OrgUnit` subclass

- **Status:** Accepted
- **Date:** 2026-12-01
- **Deciders:** @greluc
- **Related:** amends [ADR-0119](0119-orgunit-polymorphic-loads-no-proxy-narrowing.md) ·
  REQ-DATA-013 (`docs/specs/data-persistence.md`) · production WARN `HHH000179` on
  `PUT /api/v1/orders/{id}/priority`

## Context

ADR-0119 removed Hibernate's proxy narrowing (`HHH000179 Narrowing proxy to class …Squadron — this
operation breaks ==`) from every *load* that asked for an `OrgUnit` row through a subclass-typed
repository. It kept the two associations typed to a subclass — `JobOrderHandover.executingSquadron`
and `JobOrderItemHandover.executingSquadron`, both `Squadron` — and fixed only how they are
written.

Resolving such an association is a subclass-typed request too. When a handover is hydrated while
the persistence context already holds an uninitialized base-typed `OrgUnit` proxy of the same row,
Hibernate has to narrow that proxy and mints a second instance for one row. The priority change
does exactly that: `JobOrderRepository.lockAllJobOrders` loads every order and registers a base
proxy for each order's responsible and requesting unit, and the refresh of the moved order after
the lock then loads its item handovers, whose executing Staffel is often another order's unit. The
same holds on any path where an `OrgUnit` proxy of the executing Staffel is in the session before
the handovers, which no load rule at the call site can prevent.

The database never held the subclass: both `executing_squadron_id` columns reference `org_unit(id)`.

## Decision

Every JPA association whose target lies in the `OrgUnit` hierarchy is typed to the root `OrgUnit`,
never to `Squadron`, `SpecialCommand`, `Bereich` or `Organisationsleitung`. The two executing-Staffel
snapshots become `OrgUnit` associations; the handover services keep writing only a Staffel, selected
by `getKind() == OrgUnitKind.SQUADRON` on the polymorphically loaded unit, and the read projection
maps the unit through `SquadronMapper.orgUnitToReferenceDto`, as it does for the order's own units.

`ArchitectureTest` fails the build on a to-one or to-many association typed to an `OrgUnit`
subclass. REQ-DATA-013 records the rule beside the polymorphic-load rule of ADR-0119.

## Consequences

- Hibernate never narrows an `OrgUnit` proxy for an association, so the WARN on the priority change
  disappears at its cause and `==` holds for every org unit of a session.
- The Java type no longer says that an executing unit is a Staffel. The two stamping sites hold
  that invariant, as they already chose the unit by kind; the column never enforced it.
- A row whose executing unit is not a Staffel, which only a direct database write could produce,
  now loads instead of failing with a wrong-class error.
- The response shape is unchanged: the DTO field stays a `SquadronReferenceDto`.

## Alternatives considered

- **`@ConcreteProxy` on `OrgUnit`** — removes narrowing everywhere, but resolves the discriminator
  with an extra SELECT for every to-one reference that is never initialized, on hot list and gate
  reads. Still rejected for the reason ADR-0119 gives.
- **Load the item handovers before the priority lock** — removes this one occurrence only; any
  other path that holds a base proxy before the handovers keeps the narrowing, and the refresh
  after the lock stays necessary.
- **Map only the id of the executing unit** — the projection then needs its own batched load of
  the unit's name and shorthand, which the association already provides.

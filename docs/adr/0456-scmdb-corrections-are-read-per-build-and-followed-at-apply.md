# ADR-0456 — scmdb corrections are read per build and followed at APPLY

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0454](0454-p4k-corrections-are-an-overlay-on-the-parsed-export.md)
  (corrections and their overlay) · [ADR-0453](0453-catalogue-upkeep-is-a-permission-the-catalogue-curator-role-carries.md)
  (`CATALOGUE_CORRECT`) · [ADR-0419](0419-the-rsi-loaner-article-is-the-only-loaner-source.md)
  (a fixed external host) · spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md)
  (`REQ-P4K-096`…`099`) · issues #3108, #3106, #3100

## Context

scmdb keeps a list of known errors in CIG's game data per build in the public repository
`KrovaxCode/SCMDB_DATA`: `data/latest.json` names the newest build of each channel and its file
`cig_data_issues-<version>.json`, which lists wrong blueprint values, wrong names and products,
wrong item types and manufacturers, duplicate pool rewards and wrong contract values. The
organisation wants these fixes in the catalogue without a curator typing each one, and the owner
holds scmdb's consent for it (#3106); the corrections model (ADR-0454) already has the source
`SCMDB`. The list is made for one
build: applied to another, an entry can name a value CIG has since moved or fixed.

## Decision

1. **The backend reads scmdb's LIVE list for the build it imports, before the APPLY.** The APPLY
   job asks `raw.githubusercontent.com` for `latest.json` and, when its LIVE channel names the
   imported build's P4 change number and the file it lists is
   `cig_data_issues-<version>.json`, that file. The host, the repository and the path are fixed;
   the client follows no redirect, reads at most 4 MiB and sends the product User-Agent. A
   curator can read the list again on demand. The read runs outside the APPLY's transaction and
   its failure never fails the APPLY.
2. **One applied set, kept until a later list replaces it.** The backend stores the last list it
   read whole (`p4k_scmdb_state`), with its version and the entries per section. When scmdb has no
   list for the build, or the read fails, the stored set stays in force; the state records the
   outcome and since when the set is not the build's, which is a metric and an alert after seven
   days. No review case opens for it: it is a condition of the source, not of a catalogue value.
3. **The APPLY follows the set onto the parsed export, before the overlay.** In the APPLY's
   transaction `ScmdbCorrections` maps each entry onto a correction address of the parsed record
   and creates, changes or lifts the `SCMDB` corrections to match; the overlay then applies them
   with the curators' ones (ADR-0454). An entity's `attachType` is the item's type and its
   `manufacturer` the manufacturer whose name or code is that text; a blueprint's label is its
   English name, its entity its product, and a slot with a property key the one modifier range of
   that property under that slot. An entry about an exported record that maps onto nothing opens a
   review case; an entry whose record the export does not list rests, like a correction. Pool and
   contract entries are stored and counted only until the catalogue models them.
4. **A curator's correction wins over scmdb's.** On the same address the curator's applies and,
   when the two values differ, a review case about the curator's correction asks whether to keep
   it or lift it so scmdb's applies.
5. **A curator can disable one scmdb correction.** A disable is keyed by the correction's address,
   carries a one-line reason and the value scmdb named, lifts the correction at once and keeps a
   later APPLY from making it again; when scmdb later names another value there, a review case
   says so. Enabling removes the disable, and the next APPLY makes the correction again. Both are
   audited with the reason's length only.

## Consequences

- scmdb's fixes reach the catalogue at the next APPLY without a curator's hand, and each one is a
  correction with scmdb's note as its English reason, visible, liftable and audited.
- A list made for another build is never applied to a new build; the panel and the alert show how
  long the catalogue runs on an older list.
- The backend now reaches a second public host; the deployment's egress has to admit
  `raw.githubusercontent.com` for the backend.
- scmdb's note is the reason as scmdb wrote it; a changed note replaces the earlier one without a
  reason history, which scmdb's own repository keeps.
- The owner holds scmdb's consent to import, apply and pass on its corrections (#3106); the consent
  is not recorded in the repository. Each correction names scmdb as its source, and the member
  route names it once it shows corrections (#3100).

## Amendment 1 (2026-12-18) — a manufacturer names a brand, a label names the produced item

Decided by the owner. On LIVE 4.10.201 eight entries stayed unmapped although the export carries
their records: six MaxOx weapons, whose record borrows Aegis's English name, and two blueprint
labels, whose blueprints carry no name of their own.

1. **An entity's `manufacturer` names a brand, grouped as the import groups them (REQ-P4K-058).**
   A canonical record names its brand by its code and by its own English name; a borrowed English
   name names no brand, and paint-logo and shop records name none. The Basetool's manufacturer row
   holding a record's GUID names that record's brand by its name, which is how scmdb's spelling of a
   borrower reaches it. A sibling stands for its brand's primary, and an item already of the named
   brand keeps its GUID, so a sibling's item gets no correction.
2. **A blueprint's label is the English name of its produced item.** A blueprint is named through
   that item (REQ-P4K-027), so the correction is the item's `name.en`. A label whose produced item
   the export does not list rests like any entry about an unlisted record; a label of a blueprint
   that produces no item maps onto nothing.

The rejected alternatives were matching a manufacturer only by code, which leaves scmdb's names of
borrowers unmapped, and giving blueprints a name of their own, which REQ-P4K-027 rules out.

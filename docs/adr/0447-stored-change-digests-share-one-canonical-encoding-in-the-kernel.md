# ADR-0447 — Stored change digests share one canonical encoding in the kernel

- **Status:** Accepted
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0406](0406-the-job-order-feed-moves-on-a-fingerprint-of-the-carried-read.md)
  (the job-order fingerprint, whose encoding this is) · spec
  [`orders-exchange.md`](../specs/orders-exchange.md) (`REQ-OXCH-003`) ·
  [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-040`) ·
  `backend/src/main/java/de/greluc/krt/profit/basetool/backend/kernel/CanonicalDigest.java`

## Context

Two modules store a SHA-256 digest of a value and compare a fresh digest against it to tell whether
the value changed:

- the exchange keeps the fingerprint of every job order's member-independent read in
  `exchange_job_order_fingerprint` (ADR-0406), and a changed fingerprint announces the order to
  every Exchange client that reads it;
- the P4K import keeps the digest of every ship type's loadout port tree in
  `ship_type_loadout_digest` (REQ-P4K-040), and an APPLY rewrites only a tree whose digest changed.

Each module had its own encoder. The exchange's walked the read's record components by
reflection, each value type-tagged and each text and list length-prefixed. The catalogue's wrote
the fields of a port one by one, with presence markers instead of type tags. Both solve the same
problem — an encoding in which no two different values meet — and both are stored formats that must
not drift. Two encoders meant two sets of edge cases to get right and two places a fix had to reach.

## Decision

1. **One encoder, in the kernel.** `kernel.CanonicalDigest.of(value)` returns the SHA-256 of a
   value's canonical encoding. Every value starts with a one-byte type tag:

   | Tag | Type | Followed by |
   | --- | --- | --- |
   | `0` | `null` | nothing |
   | `1`, `2` | `false`, `true` | nothing |
   | `3` | `Integer` | four bytes |
   | `4` | `Long` | eight bytes |
   | `5` | `Double` | its decimal text |
   | `6` | `BigDecimal` | its decimal text |
   | `7` | `String` | its text |
   | `8` | `UUID` | the most, then the least significant eight bytes |
   | `9` | `Instant` | the epoch second's eight bytes, the nano's four |
   | `10` | enum constant | its name as text |
   | `11` | `List` | its size's four bytes, then its elements |
   | `12` | record | its component count's four bytes, then its components in declaration order |

   Numbers are big-endian. A text is its UTF-8 length's four bytes and its UTF-8 bytes. A decimal
   text is the plain form without trailing zeros, so `1000.50` and `1000.5` meet. Any other type
   is refused.
2. **The job-order fingerprint keeps its bytes.** The encoding is the one ADR-0406 introduced,
   byte for byte, so no stored fingerprint moves and no order is announced again.
   `CanonicalDigestTest` spells out every tag's bytes, and `JobOrderFingerprintsTest` pins the
   fingerprints of three fixed reads.
3. **The encoding is frozen.** No tag's bytes change. A new type gets a new tag. Changing how an
   existing type is encoded is a new decision that names every stored digest it moves and what the
   move costs: every job order announced again to the Exchange clients, every loadout tree
   rewritten once.
4. **A module hands a record to the encoder.** What a digest covers is the record a module builds
   for it: the job-order read itself, or one `LoadoutTreeDigest.DigestedPort` per port, its parent
   named by place. The record is public, because the kernel reads its components by reflection.
5. **A digest of a copy guards its coverage.** Where the digested record copies the fields of
   another type, a test holds every field of that type as covered or deliberately left out
   (`LoadoutTreeDigestTest` over `ShipTypeLoadoutPort`).

## Consequences

- A third stored digest reuses the kernel encoder and its tests instead of writing its own.
- The loadout tree digest changed its bytes once with this decision: the first APPLY after it
  rewrites every tree once and stores the new digests.
- The encoder resolves a record type's accessors once (`ClassValue`) and calls them by
  reflection. Digesting a loadout tree costs some 0.2 µs more per port than a hand-written encoder,
  about 15 ms on 75,000 ports.
- A record that is not public fails at the first digest with an `IllegalStateException`, which the
  owning module's tests catch.

## Alternatives considered

- **Keep two encoders.** Rejected: two implementations of one stored-format concern, each with its
  own edge cases.
- **A typed writer in the kernel** (`text`, `optionalInteger`, … called field by field). Rejected:
  every caller must remember every field and its presence marker, while a record covers its
  components by construction and the kernel's interface stays one method.
- **Hashing a JSON rendering.** Rejected for the reason ADR-0406 gives: a serialiser upgrade that
  renders a value differently moves every stored digest.
- **Reading non-public records with `setAccessible`.** Rejected: the kernel would reach into other
  modules' private types; a public record states that it is meant to be read.

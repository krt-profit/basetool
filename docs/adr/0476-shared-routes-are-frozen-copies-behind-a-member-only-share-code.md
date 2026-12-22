# ADR-0476 — Shared routes are frozen copies behind a member-only share code

- **Status:** Accepted · amended by [ADR-0494](0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md) (one code space with
  shared loadouts, the module `sharing`, the sharing ban)
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-087…092) ·
  [ADR-0159](0159-the-basetool-has-no-anonymous-or-guest-surface.md) · #3462 · #3474

## Context

Members pass trade routes to each other in a chat: "fly this one". A route is a request, a stop
sequence and a snapshot of prices and cargo; it holds no member data once a hangar ship is replaced
by its type. Members sit in many org units, and a route found in one unit is worth as much in
another.

ADR-0159 closed every anonymous surface and rejected a login-less capability token: a credential
that outlives the surface that granted it, and needs a second gate to be safe. A share code must
not reopen that door. A share also must not depend on its source: a saved route is renamed,
updated and deleted by its member at any time.

## Decision

1. **A shared route is a frozen copy.** Sharing copies the request, the stops, the snapshot and a
   name into a row of its own, from a job result or a stored route. It carries no note, no sharer
   name and no hangar ship: each ship travels as its type with its effective drive and capacity.
   Updating or deleting the source leaves the copy as it is; every "share" is a new copy.
2. **The code is a lookup key behind sign-in.** Ten Crockford Base32 characters from `SecureRandom`
   (about 50 bits), unique. Every signed-in member who may use the route tool opens it, across all
   org units; a signed-out visitor of the link signs in first. The code grants member-tier read of
   data without member data, and nothing else: no write, no account, no access to the sharer.
3. **The code stays out of logs.** The link `/trade-routes/code/<code>` survives sign-in; every log
   and trace that records a path masks its code segment, and the frontend sends the code to the
   backend in the body only.
4. **A lookup budget of 30 a minute per member**, web and exchange together, every lookup counting.
   An unknown and a revoked code answer alike.
5. **No expiry and no count limit.** The sharer lists their shares and revokes one at once; a revoke
   deletes the row, so no cleanup job exists. Shares go with the sharer's account; a recipient's
   saved copy is their own and stays.

## Consequences

- The code is not the capability token ADR-0159 rejected: it works only for a member who is already
  signed in, it reveals nothing a member could not compute themselves, and the sharer ends it with
  one click.
- A recipient never sees a sharer's later changes; a changed route is shared anew.
- Shares accumulate until their sharer revokes them or leaves; they hold no member data, so their
  count is a storage matter only.
- The masking reaches the edge's and the frontend's access logs and the traces, not just the
  application's own log lines.

## Alternatives considered

- **A live link to the saved route:** the share would break or change under the recipient whenever
  its member edits, renames or deletes the source, and would expose the member's note.
- **Sharing only inside the sharer's org units:** the routes hold no member data and are worth as
  much to every unit; a unit route already covers a unit's own list.
- **Expiry or a count limit:** the owner chose neither; revoking covers a share that should end.
- **The code in a URL fragment:** it would never reach a server, but a signed-out recipient loses it
  on the way through sign-in and has to type it; masking the path keeps the link working.
- **Counting only failed lookups:** guessing 50 bits is hopeless either way; counting every lookup
  also bounds load.

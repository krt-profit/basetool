# ADR-0497 — The Fan Kit band shows one trademark attribution

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** @greluc
- **Related:** spec [`ui-design-system.md`](../specs/ui-design-system.md) (REQ-UI-018);
  [ADR-0296](0296-every-page-carries-the-fan-site-notice-of-the-cig-faq.md),
  [ADR-0332](0332-the-fan-site-notice-lives-on-the-home-page-not-on-every-page.md)

## Context

The Fan Kit band showed two notices of Cloud Imperium: the short trademark line of the Fan Kit
Guidelines §2b beside the logo, and the longer notice of the Fankit Agreement clause 2(g) below it.
Both attribute Star Citizen®, Roberts Space Industries® and Cloud Imperium® to Cloud Imperium Rights
LLC; the longer one adds Squadron 42®, the copyright and the non-affiliation. A reader sees the same
sentence twice.

Read by the letter, Guidelines §2 asks for the §2b line whenever the logo is shown, and neither
document offers its notice as a substitute for the other.

## Decision

1. **The band shows only the clause 2(g) notice**, verbatim. The §2b line and its message key
   `fankit.trademark` are removed.
2. **The logo stands beside the notice and is as tall as it.** On bands too narrow for that, the logo
   aligns with the top of the notice.
3. The logo, the official site link and the FAQ fan site notice stay as ADR-0296 and ADR-0332 set
   them.

## Consequences

- Every mark the §2b line named stays attributed to its owner, once.
- The band deviates from the wording of Guidelines §2/§2b. The owner accepts the risk; if CIG
  objects, the line returns and REQ-UI-018 is amended first.

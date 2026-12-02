> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-09-22.
> **Owner area:** MISSION · **Related ADRs:** none

# Mission payout preference

## Context & goal

When a member signs up to a mission they carry a per-participant **payout preference** — `PAYOUT`
(cash out their share) or `DONATE` (give it to the squadron). Historically every new participant was
initialised to `PAYOUT`, so a member who always donates had to flip the choice by hand in every
single mission. This spec governs the **personal default** a user sets once in their own profile,
which pre-fills that per-participant choice at sign-up. Tracked by issue #469.

It is the mission-side companion to the per-participant payout field introduced with mission
finances (migration `V42`); the per-mission editing flow itself is unchanged.

## Requirements

### REQ-MISSION-002 — Profile default payout preference pre-fills mission sign-up

A user may store a personal **default payout preference** (`PAYOUT` / `DONATE`) on their own
profile. When that user signs up to a mission (a registered-user `MissionParticipant` is created),
the new participant's `payoutPreference` is **seeded from the user's default**. An explicit choice at sign-up takes precedence over that default.

- A user who has expressed **no explicit choice** (default is `null`) signs up as `PAYOUT` — the
  behaviour for everyone who never touches the setting is unchanged.
- The per-mission preference stays **independently editable** through the existing payout overview
  and continues to win over the profile default; that editing flow is unchanged.
- Changing the profile default is **forward-only** — it never rewrites `payoutPreference` on
  existing participations.
- **External participants** (a named person without an account, recorded by a member — ADR-0159)
  default to `PAYOUT` when the person adding them leaves the choice open.
- A user edits **only their own** default (the value is read for the signing-up user and written for
  the authenticated member), using the version of that member's `member_payout_setting` row.
  A stale preference write returns HTTP 409. An unrelated profile edit uses its own version.

**Acceptance**

- [ ] A signed-in user can set their default payout preference (`PAYOUT` / `DONATE`) in their profile and it persists across sessions.
- [ ] A newly created participant for that user is initialised with the user's default; a user with no explicit choice (`null`) is initialised `PAYOUT`.
- [ ] Changing the profile default does not alter existing participations; the per-mission preference remains editable and overrides the default.
- [ ] An external participant defaults to `PAYOUT` unless a choice is supplied.
- [ ] A competing write based on an outdated payout-preference version returns HTTP 409.

**Enforced by:** `MissionParticipantServiceTest` (sign-up pre-fill), `MemberPayoutSettingsTest`, `MyPayoutPreferenceControllerTest` (`/me/payout-preference` GET/PUT),
`UserPayoutPreferenceValidationTest` (`@Valid` → 400 on a missing preference/version),
`ProfileControllerTest`. **Code:** `MemberPayoutSetting` in `mission.api` (table `member_payout_setting`, migration `V283`, which copied the former `app_user.default_payout_preference` of V142; `V440` dropped the old column),
`MemberPayoutSettings`, `MyPayoutPreferenceController` `/api/v1/missions/me/payout-preference`,
`MissionParticipantService#addParticipant` (called by `MissionRosterController`),
`frontend/.../ProfileController` (`POST /profile/payout-preference`) + `templates/identity/profile.html`.
**Issues:** #469.

## Out of scope

- The per-participant payout mechanics and mission-finance amounts — see
  [`whole-number-amounts.md`](whole-number-amounts.md) (`REQ-MISSION-001`).
- A squadron- or org-unit-wide payout default — deliberately rejected; donate-vs-payout is a
  personal choice, not an org policy.

## Open questions

None.

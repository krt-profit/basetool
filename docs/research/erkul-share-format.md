# Erkul share format and terms of use

Research date: 2026-12-22, for [#4317](https://github.com/krt-profit/basetool/issues/4317). It checks
the notes of 2026-10-20 in
[`ERKUL_LOADOUT_IMPORT_PLAN.md`](../ERKUL_LOADOUT_IMPORT_PLAN.md) against Erkul's shipped code.

## Answer

1. **The planned import is not permitted.** Erkul's About page says the backend services are private
   and not a public API, and that automated access and use by third-party services are not
   authorized [A]. The operator has refused every comparable request found below, the latest on
   2026-12-08. A server-side `GET api.erkul.games/shares/{id}` needs a specific yes first.
2. **The format still holds.** The client's schema is the one the plan transcribed, still
   `schemaVersion: 1`, with all 17 slot kinds. No share was fetched, so this is the client's code, not
   a live response.
3. **The open fields are now mostly clear.** `crafting` is equipment data worth importing.
   `overridesByMode` and the mode fields are calculator state.
4. **Linking is fine.** The operator suggests that organisation sites link to builds [T202].

## Evidence and limits

- *Observed* means read in the named source. *Inferred* means concluded from it.
- Code: `main-R3LVQLSV.js` and its chunks, served by `erkul.games` on 2026-12-22, about 25 sequential
  requests. `api.erkul.games` received one request, for `robots.txt`.
- After the About notice was found, no further request went to Erkul. **Neither sample share was
  requested**, and some chunks stay unread (see [Unknown](#unknown)).
- No CAPTCHA, bot check or technical block appeared.

| Key | Source |
| --- | --- |
| [A] | [About page](https://erkul.games/about), text in `chunk-VQNA7WVT.js` |
| [S] | Share schema and loadout store, `chunk-WADWRZWM.js` |
| [R] | Share page `s/:id`, `chunk-FEN6GSZ6.js` |
| [L] | Restore logic, `chunk-GUPW7POH.js` |
| [M] | `main-R3LVQLSV.js` |
| [T*n*] | Issue *n* of Erkul's [public feedback tracker](https://github.com/DavidErkul/DPSCalculator-feedbacks/issues) |

## Terms, contact and stance

All observed.

- **About page [A]:** the notice above also calls circumventing the technical protection
  unauthorized access. The site is licensed CC BY-NC-ND 4.0. No separate terms-of-service page
  appears in the sitemap or the routes.
- **The notice predates the plan:** a request of 2026-09-06 already mentions it [T367].
- **`robots.txt`** (site and API): `User-agent: *` is allowed, with `search=yes, ai-train=no,
  use=reference`. A list headed as training crawlers is disallowed, `ClaudeBot`, `anthropic-ai` and
  `Claude-Web` among them. The site also disallows `/auth/` and `/settings`. This does not override
  the About notice.
- **Contact:** the feedback form files a public issue on the tracker, where the operator replies.
  No e-mail address or Discord server was found in the code read.

| Date | Request | Operator's answer |
| --- | --- | --- |
| 2026-07-18 | Embed or API for an organisation site [T202] | No embed, no API planned; link to builds instead |
| 2026-09-06 | `cdn.erkul.games` files in SC BP Watcher [T367] | **Yes, with conditions** (below) |
| 2026-10-11 | Community builds for an organisation's tool [T396] | No; authors published them for Erkul only |
| 2026-11-16 | Data for an overlay app [T455] | No; about forty similar requests declined |
| 2026-11-22 | Public API [T463] | None, and none planned |
| 2026-12-08 | Loadout data for an organisation's private bot [T485] | No third-party service may pull data |

Two requests to import **share links** themselves were closed without a visible answer: [T29]
(2026-07-14) and [T285] (2026-07-31).

The one permission [T367] covers the CDN files only, from the player's own machine, with an
identifying user agent, visible credit, nothing bundled, and **no use of `api.erkul.games`**. It was
given to that tool, so it does not extend to the Basetool (inferred). The same answer mentions a
firewall rule against data-centre networks, so a server-side call may be blocked anyway (inferred).

## What changed since 2026-10-20

| Topic | Now |
| --- | --- |
| Reading | Unchanged: `GET /shares/{id}`, id `^[a-z0-9]{8}$`, `404` = missing, raw DEFLATE body (`deflate-raw` in `chunk-ZQK62K4V.js`), then `{ id, createdAt, payload }` [R, S] |
| Creating | The client posts only `{ payload }`; `turnstileToken` is still an optional schema field [M, S] |
| Links | The share button copies `https://erkul.games/browse?q=@<id>` instead of `/s/<id>` when the build is an unmodified community build [M] |
| `v` | Same pattern. Besides `4.10.2-LIVE.12913470` it allows `LIVE@<8 hex>`, which carries no patch number [S, L] |

Whether the `browse` link and the token are changes, or were missed in October, is unknown.

## Slot overrides

`slotOverrides` maps a port path, joined by `/`, to one override. The kind follows from the item's
category in Erkul's data (observed, [S]):

| Kind | Erkul category or meaning |
| --- | --- |
| `weapon` | `Weapon`, `AssembledWeapon` |
| `rack` | `AssembledMissileRack` |
| `missile`, `bomb` | `Missile`, `Bomb`; one override per port of the rack |
| `shield`, `powerplant`, `cooler`, `radar`, `quantumdrive`, `jumpdrive` | The category of the same name |
| `paint` | `Paint`, on the ship's paint port (`hardpoint_paint` or a port accepting paints [M]) |
| `blade` | `AssembledBlade`: a flight-controller blade [S, M] |
| `utility` | `MiningLaser`, `TractorBeam`, `SalvageHead`, `Utility` |
| `module` | `AssembledModule` |
| `mount` | **Every other category.** Resolved against gimbal mounts and turrets together |
| `empty` | The port was emptied |
| `fixed` | A bare fixed mount of `size`, without a gimbal or a gun |

Details that matter to an importer:

- **Swapping or emptying a carrier deletes the overrides below it** (observed, [S]). Overrides below a
  swapped mount, rack or module are therefore made afterwards, and their paths use the port names of
  the **new** item (inferred). Apply parents before children, with the replacement's ports.
- **`fixed`** is also what Erkul writes when a gun is removed from a top-level weapon port [M].
  Without a `size`, Erkul restores it as `empty` [S]. A gun on a fixed mount appears as a `weapon` on
  the ship's own port (inferred from the key handling in [M]).
- **Unresolvable items are dropped.** Erkul falls back to the default and shows a warning [S, L].
- **An override may equal the default**, because some editors store the picked item as is
  (inferred, [S, M]). Compare with the stock item before counting a deviation.
- **Defaults are not in the share.** A stock slot means the default of the patch in `v`, which may
  differ from today's default (inferred).

## `crafting`

`{ [portPath]: int[] }`, values 0 to 1000 (observed, [S, M]):

- Each value is the quality of one slot of the fitted item's **crafting blueprint**, in the
  blueprint's slot order. Slots without a stat modifier keep their place in the array.
- **500 is neutral** and the default for a missing value. An array of only 500 is not stored. The
  presets are 0, 500, 750, 900 and 1000. The number itself is read from the preset label; the
  constant sits in an unread chunk.
- The path may have **no entry in `slotOverrides`**: that is the stock item, crafted.
- Changing the item on a port removes the quality of that port and of everything below it.

An import needs the blueprint's slot order for each item to match. Whether Erkul's order equals the
order in our P4K data is untested.

## `overridesByMode`

Power settings, separate for `SCM` and `NAV`. Only what the user changed is stored; Erkul computes the
rest (observed, [S]). Every record is keyed by port path.

| Field | Type | Meaning |
| --- | --- | --- |
| `weaponPoolSegments` | int | Power segments for the shared weapon pool |
| `engine` | `{ segments?, poweredOn? }` | Power for the flight controller |
| `shield`, `radar`, `quantum`, `qed`, `lifeSupport` | path → `{ segments?, poweredOn? }` | Segments and on/off per component; `qed` is the quantum enforcement device (inferred) |
| `cooler` | path → int | Segments per cooler |
| `emp` | path → boolean | On or off |
| `powerStates` | path → state | `Online` or `Offline`, where the user switched a component |
| `shieldPromotions` | path → path | Pairs two shield ports; the code read only clears entries, so probably a leftover (inferred) |

Shields take no segments in `NAV`, the quantum drive none in `SCM` (observed, [S]).

## Mode fields

All are calculator settings for the whole ship (observed, [S, M]). None is equipment.

| Field | Values | Meaning |
| --- | --- | --- |
| `shipMode` | `SCM`, `NAV` | The flight mode shown, and which power settings are active |
| `gimbalMode` | `lock`, `precisionFixed`, `manualGimbal`, `precisionGimbal`, `autoGimbal` | Aiming mode. The page offers only `lock` and `autoGimbal`, the latter labelled for gimbal, auto and precision. Default `lock` |
| `beamSustainMode` | `aggressive`, `sustained` | Model for beam weapons. Default `aggressive` |
| `chargeFireMode` | `tap`, `hold` | Model for charge weapons that can also tap-fire. Default `hold` |

The five `gimbalMode` values come from the local-storage reader; the share schema refers to an enum in
an unread chunk, so their equality is inferred.

## Effect on the import design

1. **Hold the fetch slice until the operator agrees.** Ask on the tracker, naming the exact use: one
   request per link a member pastes. The record above makes a no likely.
2. **Do not plan around the refusal.** The plan's fallback, pasting JSON decoded in the browser
   console, calls the same private API from a script. The same question covers it.
3. **What works without permission:** keep an Erkul link on a loadout as a plain link, and enter
   equipment in the Basetool or receive it from VerseKit.
4. **If permission comes:** accept `/s/<id>` and answer `browse?q=@…` links with a clear message;
   import `slotOverrides` and `crafting`; ignore `overridesByMode` and the mode fields, or store them
   untouched; apply parents first; report every unmatched item; reject unknown `schemaVersion` values
   and kinds.

## Unknown

- Whether the two sample shares still exist, how long shares live, and the API's rate limits and CORS
  rules.
- A real share for each kind missing from sample 2, among them `mount`, `rack`, `missile`, `bomb`,
  `paint`, `jumpdrive`, `blade`, `utility`, `module`, `empty` and `fixed`. Their class names are
  unchecked against our catalogue.
- How rocket pods are written. Their category `RocketPod` is not in the kind list, so they would fall
  to `mount` (inferred).
- The exact formulas behind the beam, charge and gimbal modes, and the full list of power states.
  Both are in chunks that were not requested.

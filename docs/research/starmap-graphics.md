# Graphics and game textures the starmap may use

Research for [#4340](https://github.com/krt-profit/basetool/issues/4340), part of the starmap map
[#4338](https://github.com/krt-profit/basetool/issues/4338). Every external page was read on
2026-12-22. Repository references are to `main` at `210fb6286`. This is no legal advice: each part
separates what a text says, what is unclear, and what the owner has to decide.

"RSI" below is the publisher side as its terms name it (Roberts Space Industries, Cloud Imperium).

## Short answer

| Graphic | Verdict |
| --- | --- |
| Own symbols, colours and generated surfaces | **Usable now.** Needs no foreign asset and no new licence entry. |
| Textures, icons or models from the game files | **Not usable.** No RSI text read here permits it, and the project already excludes it. |
| Artwork, textures or screenshots of RSI's own ARK Starmap | **Not usable.** RSI Content without a stated permission. |
| Fan Kit files on the site | **Possible, with conditions.** Only unmodified files, with the notices. Which files fit a map is unknown. |
| Fan Kit files in the public repository | **Unclear; the texts lean against it.** See [Repository and site](#repository-and-site-are-two-questions). |
| CC0 textures and icons | **Usable**, licence-wise the simplest foreign source. |
| CC BY 4.0 textures | **Usable** with attribution. The good ones show real planets, not the game's. |
| Non-commercial or no-derivatives material | **Not usable** as part of the GPL-3.0 work. |

Recommendation: draw everything ourselves for the first version. It is the only option without an
open question, and it covers every object type.

## What RSI's terms say

### Sources

| Text | Version read | Access |
| --- | --- | --- |
| [Terms of Service](https://robertsspaceindustries.com/en/tos), section XIII | effective 2026-10-30 | public |
| [EULA](https://robertsspaceindustries.com/en/eula) | no date found on the page | public |
| [Star Citizen Fankit and Fandom FAQ](https://support.robertsspaceindustries.com/hc/en-us/articles/360006895793-Star-Citizen-Fankit-and-Fandom-FAQ) | last edited 2026-09-02 | public |
| [Fankit page](https://robertsspaceindustries.com/en/fankit) | current | public, download behind login and acceptance |
| Fankit Agreement and Guidelines | **not read** | only behind login and acceptance |

The Agreement and the Guidelines are known here only through what
[REQ-UI-018](../specs/ui-design-system.md) (lines 1281 ff.) records from the kit of 2025-11-19. The FAQ
revision is the one REQ-UI-018 was checked against, so that requirement is still current on this
point.

### What they say

- **RSI Content is defined widely.** ToS XIII.A covers artwork, graphics, the look of the game and
  the website, landscape designs, and also locations and location names. ToS XIII.B forbids copying,
  distributing, modifying or deriving from it without RSI's written consent or a permission in the
  terms.
- **Extraction is a problem of its own.** The EULA forbids reproducing, reverse engineering and
  deriving from the game material, and third-party software that mines information from the game.
- **The fan site permission is narrow.** ToS XIII.D says RSI *may*, at its discretion, allow a fan
  site to show images, graphics and marks that RSI has designated for that use. The permission is
  non-exclusive, cannot be sublicensed, can be revoked at any time, and does not extend to
  modification or derived visual art. It ends if the site charges for access or earns from
  advertising or sponsors.
- **The Fan Kit is the designated material.** The FAQ welcomes its use on fan sites, provided the
  Agreement is accepted and followed. The Fankit page lists 3D models, artwork, concept art,
  fonts, logos, music, screenshots, banners, icons and wallpapers.
- **A members' site is not "personal use".** The FAQ limits personal use to six people. Use for
  others without payment is "non-commercial" and needs a signed licence, but the FAQ states: "We are
  not currently offering any Non-Commercial licenses." Images that follow the FAQ's own guidance,
  its fan site section included, are generally exempt from that.
- **Fan sites carry a notice**, openly visible, plus a link to the official site, and no RSI brand
  or in-game name in the domain. The "Made by the Community" logo and trademark notice should
  accompany all imagery.
- **No redistribution of RSI content for download.** The FAQ's section on 3D models gives no
  permission to upload or offer RSI content on 3D-model or other content websites for sale or
  download.
- **A side effect to know:** under ToS XIII.G, user content used together with designated fan site
  content or marks is licensed to RSI, broadly and irrevocably.

### Applied to the three asset kinds

- **Textures from the game files:** excluded by the ToS and the EULA wording, whether they sit in
  the repository or only on the server. A login does not change that.
- **Icons:** the game's own map and interface icons are RSI Content like any other graphic. Fan Kit
  icons and logos fall under the Fan Kit rules.
- **Starmap artwork:** the [ARK Starmap](https://robertsspaceindustries.com/en/starmap) page shows no
  licence of its own, only the site-wide terms. Its textures, system images and interface graphics,
  and screenshots of it, are therefore RSI Content without a permission. A plain link to it copies
  nothing.

### Repository and site are two questions

- **Site for members.** The Basetool is free of charge and ad-free, so the fee and advertising limits
  of ToS XIII.D are met. Designated Fan Kit files may be shown there under the Agreement.
- **Public repository.** The permission covers showing content to the end users of the fan site and
  cannot be sublicensed. A public repository offers the file to everyone for download, and GPL-3.0
  promises recipients the right to modify and pass on, which the project cannot give for RSI files.
  A Fan Kit file in the repository would at least have to be marked as outside the GPL. Whether RSI
  tolerates it there at all is not stated in any text read here. The repository already holds the
  "Made by the Community" logo, for example
  `frontend/src/main/resources/static/images/made-by-the-community.png`; the same open question
  applies to it.
- A Fan Kit file could instead be kept out of Git and out of the published images, and supplied to
  the server at deployment. This avoids the repository question but adds an operating step.

## Which third-party sources exist

Compatibility statements come from the FSF's
[licence list](https://www.gnu.org/licenses/license-list.html). The site did not answer directly, so
the [archived copy of 2026-12-20](https://web.archive.org/web/20261220235146/https://www.gnu.org/licenses/license-list.html)
was read. It states: CC0 and CC BY 4.0 are GPL-compatible, CC BY-SA 4.0 is one-way compatible with
GPL version 3, and NC and ND licences are not free licences.

| Source | Content | Licence on its own page | In this repository |
| --- | --- | --- | --- |
| [Solar System Scope](https://www.solarsystemscope.com/textures/) | Sun, planets, Moon, stars; a few invented dwarf-planet surfaces | CC BY 4.0 | Compatible; attribution and a note of changes |
| [NASA media guidelines](https://www.nasa.gov/nasa-brand-center/images-and-media/) | real imagery and texture maps | No licence; generally not under copyright in the US. NASA asks for credit and names exceptions for third-party material and its logos | Probably usable; check each file, no NASA logo. The statement covers the US only |
| [Kenney, Planets](https://kenney.nl/assets/planets) | 50 stylised planet assets | CC0 | Compatible, no attribution needed |
| [Poly Haven](https://polyhaven.com/license) | ground and rock materials, sky images; no planets | CC0 | Compatible |
| [ambientCG](https://docs.ambientcg.com/license/) | surface materials; no planets | CC0 | Compatible |
| [game-icons.net](https://game-icons.net/about.html) | symbols | CC BY 3.0, some CC0 | Unclear: the FSF list names version 4.0 only |
| [Tabler Icons](https://github.com/tabler/tabler-icons) | line icons | MIT | Compatible, but the design system allows no icon library |
| [webgl-noise](https://github.com/stegu/webgl-noise) | noise functions for generated surfaces | MIT | Compatible, licence text ships along |
| [PixelPlanets](https://github.com/Deep-Fold/PixelPlanets) | shaders that generate pixel-art planets | MIT | Compatible; written for the Godot engine, would need porting |

- **They do not show the game's planets.** Real textures of Mars or Venus on Hurston or microTech
  would be legally clean but factually wrong. The CC0 packs are at least openly generic.
- **Fan-made maps, wikis and shared "planet textures" of Star Citizen** do not solve the problem. The
  uploader cannot license RSI's artwork, so a free licence printed on it covers the uploader's part
  only.
- Kenney's pack was not downloaded, so its look and file formats are unchecked.

## What can be drawn without any foreign asset

Everything the map needs.

- **Symbols per type.** One shape for star, planet, moon, station, landing zone, outpost, jump point,
  Lagrange point and other places, drawn as our own SVG. The design system already demands this: one
  hand-curated sprite of 24×24 line symbols, a new icon is a new symbol there, never an icon library
  (design system `README.md`, section "Button icons"). A shape per type also keeps colour from being
  the only cue. Do not trace the game's or the ARK Starmap's symbols.
- **Colours per body.** The design system already has a palette for planet identity, `--krt-planet-*`
  with a fill and a stripe tone, for the Stanton and Pyro planets, Terra and Delamar, and twelve hash
  buckets for unknown planets (`README.md`, section "Planet-system tints"). Moons, stars and stations
  have no tone yet. The tones are reserved for planet identity, which a map is; status and department
  colours must not be used for bodies.
- **Generated surfaces.** Shading, bands, noise, a rim of light and rings can come from SVG gradients,
  a 2D canvas or a WebGL shader, seeded by the object's GUID so that a body always looks the same.
  This works for the 2D and the 3D prototype.
- **Star background.** It can be generated as well, but
  [REQ-UI-003](../specs/ui-design-system.md) (line 188) requires a flat page background without a
  pattern. A star field inside the map area needs a decision with the design system.

Constraints found in the code:

- The content security policy allows images only from the own origin and `data:`
  (`SecurityHeaders.java`, line 49). Textures cannot be loaded from a foreign server, and `blob:`
  image addresses are blocked. Surfaces drawn into a canvas or by a shader load no image. That a
  WebGL map runs under the full policy was not tested.
- A 3D library is a shipped component and needs a row on the licence page.
  [three.js](https://github.com/mrdoob/three.js) is MIT.

**Remaining risk of drawing ourselves.** The ToS wording is broad enough to cover location names and
derived visual art. An abstract symbol or a generic striped sphere copies no RSI graphic. A painted
likeness of a known planet, traced from a screenshot, does get close to a derived work. Names and
positions are data, not graphics; the owner has already decided how the project uses them
([#3106](https://github.com/krt-profit/basetool/issues/3106),
[ADR-0467](../adr/0467-the-catalogue-has-an-anonymous-public-route.md)).

## What the project already requires

| Rule | Where |
| --- | --- |
| No RSI artwork outside the Fan Kit ships; Fan Kit files stay unmodified, and only where a page uses them | REQ-UI-018, [`ui-design-system.md`](../specs/ui-design-system.md) lines 1337 and 1351; [ADR-0296](../adr/0296-every-page-carries-the-fan-site-notice-of-the-cig-faq.md) |
| Logo, trademark notice and non-affiliation notice stand together; the fan site notice is on the home page | REQ-UI-018; [ADR-0332](../adr/0332-the-fan-site-notice-lives-on-the-home-page-not-on-every-page.md) |
| The import reads and stores no media from the game archive: no models, icons, textures or renders | [`p4k-catalogue.md`](../specs/p4k-catalogue.md) line 4929 |
| Game media and game texts never leave the Basetool to third parties; a starmap object's `name` is a game text | [ADR-0344](../adr/0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) with Amendment 1 |
| Precedent for Fan Kit images: unmodified PNGs, mapped by GUID, with an own-drawn fallback, never on the exchange. The mapping is still empty | REQ-P4K-022, `p4k-catalogue.md` line 1398 |
| Third-party components that are no Maven artifact get an entry in `frontend/oss-bundled-components.json`; the licence must be GPL-3.0-compatible or the part kept separate | REQ-UI-021; [ADR-0197](../adr/0197-shipped-dependencies-pass-a-gpl-compatible-licence-gate-and-are-listed-on-a-public-page.md) |
| The project's fan content statement | [`README.md`](../../README.md), "Star Citizen Fan Content" |

Two gaps matter if the map ever uses foreign graphics:

- **The gate is narrow.** `FanKitComplianceMvcTest` rejects foreign SVG files in one folder,
  `META-INF/resources/images/`. A PNG, WebP or 3D model elsewhere passes. The rule then rests on
  review alone.
- **The notices are not on every page.** The band stands on the home page, the member dashboard,
  the Impressum and the privacy page. REQ-UI-018 quotes the Agreement as wanting its notice wherever
  RSI material is located. A map page with Fan Kit images would probably have to carry the band; a map
  with only our own graphics adds no such image.

## What is unclear

1. The current wording of the Fankit Agreement and Guidelines, above all on repositories, on
   redistribution and on cropping or wrapping an image around a sphere. The recorded rule against
   distortion speaks against using a Fan Kit picture as a texture.
2. Whether the Fan Kit holds any planet or starmap image at all, and whether a newer kit than
   2025-11-19 exists.
3. Whether a page behind a login is acceptable. The FAQ forbids barriers to access, but in its
   section on video and streaming. The fan site section only speaks of the notice, the link and the
   domain.
4. Whether RSI objects to Fan Kit files in a public GPL repository.
5. How far the ToS bind beyond what copyright law forbids anyway. Statutory exceptions, German law
   included, were not examined.

## What the owner has to decide

1. **Own graphics only?** Recommended for the first version. The map then needs no new permission,
   and questions 1 to 4 above need no answer.
2. **If Fan Kit images are wanted:** sign in, read the current Agreement and Guidelines, check the
   kit for usable images, and decide where the files live (repository or deployment only) and whether
   the band moves onto the map page. Asking RSI support about the public repository would settle the
   point no published text settles.
3. **If generic textures are wanted:** allow CC0, or also CC BY 4.0 with attribution, and accept that
   they do not show the real look of a place.
4. **How close may a drawn planet come to the game?** Recommended: colour family and type only, for
   example "ice" or "gas", nothing traced.
5. **A star field in the map area:** an exception to the flat background, to be settled with the
   prototypes.
6. **The logo already in the repository:** keep it as it is, or add a line that it is not covered by
   the GPL. Independent of the map.

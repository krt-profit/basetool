# Starmap surface pack v1

This contract describes a standalone JSON document for the [starmap](specs/starmap.md).
The [reduced catalogue](specs/p4k-catalogue.md) owns identity, visibility, placement, travel
geometry and the manual surface type. A pack supplies optional visual data. Reading one never
applies a catalogue, changes its schema or grants permission to use media.

Use only invented data in tests. Real packs, their derivatives and source diagnostics stay
private under REQ-P4K-033 and [REQ-XCH-050](specs/external-exchange.md). Keep them out of
Exchange, logs, test artefacts and public reports. A valid document alone authorises no import,
display or redistribution.

## Reading the document

Read one UTF-8 JSON object. Reject duplicate keys at any depth and trailing content other than
whitespace. Member order has no meaning. Names and enumerated strings are case-sensitive.
Require the stated JSON types without coercion. Numbers must be finite and representable.
Integers use integer tokens and vectors have exactly the stated number of numeric components.

Every listed member is **required** unless marked **optional**. An optional member may be
omitted and must have its declared type when present. A **nullable** member must be present
and may contain JSON `null`. For example, compact colour alone omits `nativeColourPng`, while
absence of relief requires both `"heightPng": null` and `"heightMapping": null`.

Skip unfamiliar additive members under the same size, depth and duplicate-key limits as known
data. They cannot change the interpretation of v1, replace a required field or introduce a
new value for a closed enumeration. A change that requires new semantics needs a new version.

### Envelope

| Member | Type and meaning |
| --- | --- |
| `format` | String `p4kx-starmap-surfaces` |
| `formatVersion` | Integer `1` for compact, native and legacy packs |
| `channel` | Nullable string. Only `LIVE` is eligible for catalogue matching. Reject other channel names. |
| `build` | Nullable object with the identity below |
| `projection` | String `equirectangular-z-up-north-first-negative-x` |
| `width`, `height` | Integers `1024` and `512` for every compact channel |
| `containsEncryptedSource` | Nullable boolean. Preserve `true`, `false` and unknown (`null`) distinctly. All three stay private. Omission is invalid. |
| `bodies` | Non-empty array of body objects, possibly covering only part of one or more systems |

The keys **inside** `build` use snake case. Each value is a non-blank string.

| Pack member | Catalogue counterpart | Use |
| --- | --- | --- |
| `build_id` | `buildId` | Exact Build equality |
| `change_number` | `changeNumber` | Decimal digits compared numerically within the channel |
| `branch` | `branch` | Branch consistency |
| `version` | `version` | Display version |
| `public_patch` | `publicPatch` | Optional public patch label |

A null channel or Build leaves identity unverified. Never infer one from the other or from
the current catalogue. A present Build must have all four required strings. Bind only to a
matching active Build. A stale, future or contradictory Build cannot bind. Equal version
labels never compensate for different Build IDs.

### Body identity and orientation

Each body is one flat object. All its images and optical parameters share one binding.

| Member | Type and meaning |
| --- | --- |
| `guid` | Non-zero game GUID string in hexadecimal 8-4-4-4-12 form. Compare parsed GUIDs for uniqueness across the whole pack. |
| `system` | Non-blank string identifying the system |
| `kind` | String `planet`, `moon` or `star` |
| `rotationWxyz` | Four numbers `[w, x, y, z]` forming a unit quaternion. Reject a zero or invalid rotation. |
| `radiusMetres` | Nullable number. Positive reference radius in metres for planets and moons, `null` for stars. |
| `container`, `sources` | String and array of strings for private diagnostics only. Never resolve, fetch, execute, display or match on them. |
| `method` | String from the material table below |

Match `guid` to the active starmap record's `p4kUuid`. Verify system, kind, placement,
visibility and radius where available. Never join by array index, name or storage place.
Coverage is relative to that catalogue. An omitted body or system makes no deletion request.

All channels use the exported equirectangular projection directly. For each raster's own
dimensions `W × H` and zero-based pixel `(x, y)`, use the pixel centre
`u = (x + 0.5) / W`, `v = (y + 0.5) / H`. Longitude is `λ = 2π(u − 0.5)` and latitude is
`φ = π(0.5 − v)`. The local direction is `[cos φ cos λ, cos φ sin λ, sin φ]`.
Wrap at −X, increase longitude from +X towards +Y and clamp latitude at the poles. The first
row is north (+Z). Apply the composed local-to-system rotation once. Colour already includes
the material quarter-turn and the numeric channels their half-turn. Do not shift them again.

## Materials

Every body requires `colourPng`. The members `heightPng`, `heightMapping` and `cloudsPng`
are always present and nullable. The height pair must be both present with values or both
null. A mask is independent of relief. The following table specifies the remaining members.

| `kind` | `method` | `gasGiant` | `nativeColourPng` and `atmosphere` | Height pair and mask |
| --- | --- | --- | --- | --- |
| `planet` or `moon` | `starmapTexture` | Boolean `false` | Each optional | Pair and mask independently nullable |
| `planet` or `moon` | `starmapTexture` | Boolean `true` | Each optional | All null |
| `star` | `stellarGranulation` | Omit | Omit both | All null |
| `planet` or `moon` | `climatePalette` or `hemispherePalette` | Omit | Omit both | Pair and mask independently nullable |
| `planet` or `moon` | `cloudGradient` | Omit | Omit both | All null |

`starmapTexture` carries authored colour. A solid world can have colour alone. A gas giant
shows its cloud deck in that colour even when the profile includes layer heights. Stars use
procedural colour. The two palette methods and the cloud gradient are legacy approximations.
Keep their method identifiers and use their already projected rasters. Never infer a gas flag
from the absence of relief or apply a planetary method to a star.

### PNG channels

Each image is one standard base64 string with required padding where applicable, no whitespace
or URI prefix. Require one complete, non-interlaced PNG with valid chunk order and checksums.
For `W × H` pixels and `B` bytes per pixel, the inflated size is exactly `H × (1 + W × B)`
bytes including the filter byte on each row. Reject animation, palette, transparency, extra
channels and trailing bytes. Accept one IHDR, consecutive IDAT chunks and IEND. Only RGB may
include one optional pre-IDAT sRGB chunk with a rendering intent from 0 to 3. Reject all other
ancillary chunks. Validate every supplied image even if a device can only display compact colour.

| Member | PNG type and depth | Dimensions | Sample meaning |
| --- | --- | --- | --- |
| `colourPng` | Truecolour (2), RGB8 | 1024 × 512 | sRGB |
| `nativeColourPng` | Truecolour (2), RGB8 | Read from its own IHDR | sRGB |
| `heightPng` | Greyscale (0), unsigned 16-bit, high byte first | 1024 × 512 | Linear elevation sample |
| `cloudsPng` | Greyscale (0), unsigned 8-bit | 1024 × 512 | Linear coverage, sample divided by 255 |

Native dimensions must equal `(1024 × k, 512 × k)` for the same power of two `k > 1`.
The supported sizes are 2048 × 1024 and 4096 × 2048. Check resource limits before decoding.
No global detail flag is needed. A pack may mix bodies with and without native colour.
For an sRGB byte normalised to `c = byte / 255`, linear intensity is `c / 12.92` through
`0.04045`, otherwise `((c + 0.055) / 1.055)^2.4`. Convert colour once. Keep both numeric
channels linear.

### Height mapping

For a non-null `heightMapping`, require a non-negative number `scaleMetres`, a dimensionless
number `zeroLevel`, a nullable number `seaLevelMetres` and a boolean `frozen`.
Elevation relative to the reference sphere is
`(sample / 65535 − zeroLevel) × scaleMetres` metres. A zero scale describes a flat field.
Sea level uses the same datum. A value of zero is a sea at the datum. A null value means no
sea and requires `frozen = false`. Where the sea covers terrain, retain the terrain sample
separately from the visible water or ice level.

## Optional atmosphere

Omission supplies no optical profile. A present `atmosphere` object requires the first five
groups below. Coefficients and tint are ordered RGB triples of non-negative numbers in linear
space. The remaining fields in each group are numbers. Keep the profile independent of the
presence of a coverage image.

| Object within `atmosphere` | Members and units |
| --- | --- |
| `geometry` | `heightKm` is the non-negative height above the reference sphere in km. |
| `rayleigh` | `scaleHeightKm` in km and `betaPerKm` in km⁻¹ |
| `mie` | `scaleHeightKm` in km, `betaPerKm` in km⁻¹ and optional dimensionless `anisotropy` strictly between −1 and 1 |
| `absorption` | Non-negative `layerHeightKm` and `thicknessKm` in km and `betaPerKm` in km⁻¹ |
| `shading` | Dimensionless `inscatterTint` multiplies scattered light only. |
| `cloudLayer` (optional) | `baseKm` and `topKm` in km above the reference sphere, with `0 ≤ baseKm < topKm` |

The exporter can include `rayleigh.anisotropy` via a shared scattering record. Treat it as an
additive member within the same limits. Only `mie.anisotropy` controls the Mie phase function.

Scale heights are non-negative and must be positive for any scattering component with a
non-zero coefficient. A zero absorption thickness disables absorption. Preserve a zero cloud
base. Layer bounds alone supply no mask, and a mask alone supplies no cloud altitude. Reject
incomplete groups, malformed vectors and invalid values even when an effect is disabled.

## Synthetic checks

[SurfacePacks.json(variant)](../test-support/src/main/java/de/greluc/krt/profit/basetool/testsupport/starmap/SurfacePacks.java)
builds the fixtures in memory without an exporter or local assets. The invented catalogue
has two systems. Amber has a star, an ocean planet and a moon without a profile. Jade has a
star, a gas giant and a solid city planet without relief. Each variant keeps the same GUID
for a given body.

| Variant | Expected coverage and contents |
| --- | --- |
| `COMPACT` | All six bodies with compact colour. The ocean planet has both height and coverage. |
| `NATIVE` | Same six bodies. After removing the four `nativeColourPng` members, the entire document must equal `COMPACT`. |
| `MIXED` | All six bodies. Only the ocean planet has native colour. |
| `SINGLE_SYSTEM` | All three Amber bodies, no Jade bodies. Provenance is `true`. |
| `PARTIAL` | The ocean planet alone. Neither system is complete. |
| `ADDITIVE` | Same results as `COMPACT` after skipping the unknown envelope and body members. |
| `LEGACY` | Amber star, climate palette planet, hemisphere palette moon and Jade cloud gradient giant. Provenance is `null`. |

### Numeric reference values

The following values let a consumer check its own decoder and unit conversion. Read samples
after reversing the PNG scanline filters.

| Input | Expected result |
| --- | --- |
| Compact RGB8 at `(0, 0)` is `[255, 128, 0]` | Linear RGB `[1, 0.21586050011389926, 0]` |
| Native 4096 × 2048 RGB8 at `(0, 0)` is `[0, 128, 255]` | Linear RGB `[0, 0.21586050011389926, 1]` |
| First two height samples are `0x1234` and `0x1235` with scale 65535 m and zero level 0.25 | −11723.75 m and −11722.75 m before applying the liquid sea at 0 m (`frozen = false`) |
| First mask sample is `128` | Coverage `0.5019607843137255` |

Both current profiles add 100 km to a 600000 m sphere, giving a 700000 m outer radius. The
cloud layer spans 0 to 4000 m. Rayleigh and Mie scale heights are 8000 m and 2000 m. The
absorption layer height is 20000 m and the tint is `[1, 0.8, 0.6]`. The ocean planet supplies
Mie anisotropy 0.75 and absorption thickness 10000 m. The gas giant omits anisotropy, sets
thickness to zero and supplies layer bounds without a mask.

Use prescribed density-weighted path lengths to test optical depth independently of any
renderer integration scheme. Multiply each RGB coefficient by its path length in km, or
divide the coefficient by 1000 and multiply by the length in metres.

| Component | `betaPerKm` | Test length | Dimensionless optical depth |
| --- | --- | --- | --- |
| Rayleigh | `[0.005, 0.01, 0.02]` | 8 km | `[0.04, 0.08, 0.16]` |
| Mie | `[0.003, 0.003, 0.003]` | 2 km | `[0.006, 0.006, 0.006]` |
| Absorption | `[0.001, 0.002, 0.003]` | 10 km | `[0.01, 0.02, 0.03]` |

The summed depth is `[0.056, 0.106, 0.196]`. With zero absorption thickness the absorption
term vanishes and the sum becomes `[0.046, 0.086, 0.166]`. Zero total depth transmits one
in every channel.

### Failure cases

[SurfaceFailure](../test-support/src/main/java/de/greluc/krt/profit/basetool/testsupport/starmap/SurfaceFailure.java)
pairs each input with its expected category. Pass the original JSON to the reader so duplicate
keys survive. None of these cases permits activation. Reject the entire candidate on an error,
keep the current map and catalogue intact and report only a bounded category and field
location. Never echo source values.

| Category | Example inputs | Disposition |
| --- | --- | --- |
| `MALFORMED` | Duplicate JSON key, missing provenance, missing nullable member, null optional member, wrong type, broken image or invalid numeric vector | Reject malformed document |
| `VERSION` | Integer `formatVersion` other than 1 | Reject incompatible version |
| `SEMANTICS` | Unknown format, projection, kind or method, or an unsupported channel name | Reject unsupported interpretation |
| `COMBINATION` | Only half of a height pair is null, terrain or mask on a gas giant, planetary fields on a star | Reject contradictory body |
| `AMBIGUOUS` | A repeated GUID, even across systems or with different spelling of hexadecimal digits | Reject ambiguous identity |
| `UNVERIFIED` | Explicitly null `channel` or `build` | Diagnostic only. Never bind to a catalogue. |

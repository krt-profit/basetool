# Rendering technology for a 2D and a 3D starmap

Research for [#4341](https://github.com/krt-profit/basetool/issues/4341), part of the map
[#4338](https://github.com/krt-profit/basetool/issues/4338). State of 2026-12-22, repository at
`210fb6286`. It names one 2D and one 3D candidate for the prototype and does not choose between them.

**How to read the claims.** *Measured* means I measured it for this document. *Read* means it stands
in the linked source or file. *Inferred* means I concluded it and nobody has tried it. No library was
executed: the packages were unpacked, searched and measured only.

## Result

- **2D candidate: plain SVG with an own view transform and own Pointer Events gestures, no library.**
  Fallback for the drawing layer if a phone cannot keep up: Canvas 2D.
- **3D candidate: three.js with `OrbitControls`**, positions kept in double precision and made
  camera-relative, labels as HTML. Fallback: twgl.js.
- Neither needs a change to the Content-Security-Policy.
- The precision problem is the same everywhere and is solved in our code, not by a library: subtract
  the view's origin in JavaScript doubles before a coordinate reaches SVG, Canvas or WebGL.
- three.js is the only expensive part: about **190 KB** compressed in the last release that ships
  minified files, about **442 KB** in the current one, which no longer does.

## What the frontend really requires

Some premises of the question need correcting.

| Premise | Actual state |
| --- | --- |
| "No bundler assumed" | Stronger: a bundler is rejected by decision ([ADR-0250](../adr/0250-scripts-are-es-modules-behind-a-per-page-import-map.md)). Scripts are ES modules, resolved by an import map rendered per page. |
| "`img-src 'self' data:`" is the limit | True but not decisive. The hard limit for libraries is **Trusted Types**, enforced in production since 2026-11-10 ([ADR-0239](../adr/0239-the-browser-baseline-is-baseline-2025-and-trusted-types-follow.md)). |
| "Without inline styles" | Only style *attributes* and nonce-less `<style>` elements are blocked. `element.style.x = …` from a script is not. |
| "Blob workers" are blocked by the CSP | Not by `worker-src`, which the policy does not set. Trusted Types block them, see below. |
| An asset pipeline takes in libraries | Tooling exempts a folder `static/js/vendor/`, but the folder does not exist: the frontend ships no third-party script today. |

### The policy as the code sends it

`SecurityHeaders.java` (`frontend/src/main/java/…/frontend/kernel/security/`, line 46), with `%1$s`
the nonce and `%2$s` the form targets:

```text
default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none';
form-action %2$s; upgrade-insecure-requests;
img-src 'self' data:; font-src 'self' data:;
style-src 'self' 'nonce-%1$s'; style-src-attr 'none';
script-src 'nonce-%1$s' 'strict-dynamic'
```

In enforce mode (line 63) it continues with:

```text
require-trusted-types-for 'script'; trusted-types krt-html krt-fragment
```

What follows for a map:

- **No `worker-src`, no `child-src`, no `connect-src`.** By
  [CSP Level 3](https://www.w3.org/TR/CSP3/), section 6.8.3, `worker-src` falls back to `child-src`,
  `script-src`, `default-src`, and `connect-src` falls back to `default-src`. So data loads only from
  the own origin.
- **Workers.** Under `'strict-dynamic'` the script check allows a script-like request that is not
  parser-inserted ("Script directives pre-request check"), so the CSP alone would even let a blob worker pass (inferred).
  The `Worker` constructor, however, is a Trusted Types sink that needs a `TrustedScriptURL`
  ([HTML, workers](https://html.spec.whatwg.org/multipage/workers.html)). Neither of our two policies
  makes one, so **`new Worker("…")` throws in production**, blob or not. A worker would need a change
  to REQ-SEC-064 first. Nothing recommended here needs one.
- **`eval` and `new Function`** are blocked (no `'unsafe-eval'`); the repository never adds it
  (REQ-SEC-064, `docs/specs/security-and-access.md`).
- **`innerHTML = string`** throws under Trusted Types, even for an empty string.
- **Images from `blob:` URLs** are blocked by `img-src`. Textures painted on a canvas are not images
  in this sense and are fine (inferred).
- **The header `Permissions-Policy` also denies `fullscreen`, `gyroscope` and `accelerometer`**
  (`SecurityHeaders.java`, from line 92). A full-screen button through the Fullscreen API and tilt
  control are therefore not available; a map that fills the page area by CSS is.

Browser floor: Chrome 122, Firefox 131, Safari / iOS 18.4 (ADR-0239).

## Libraries compared

Version, licence and date are from the [npm registry](https://registry.npmjs.org/); commit dates are
from GitHub. *Transferred* is gzip level 5, which is what the edge applies
(`docker/edge/nginx.conf`, line 54), summed per file. The build minifies CSS only, so a script is
served as it is committed; a figure for unminified files is therefore a real transfer size here.

| Technique | Version, date | Licence | Transferred (measured) | Files | Maintenance | Runs under our policy (code read) |
| --- | --- | --- | --- | --- | --- | --- |
| Plain SVG or Canvas 2D | browser | none | 0 plus own code | 0 | browser | yes |
| [d3-zoom](https://github.com/d3/d3-zoom) with its 8 dependencies | 3.0.1, 2026-11-03 | ISC (d3-ease BSD-3-Clause) | 22.4 KB min, 31.6 KB source | 9 | stable; one release in 12 months | yes; `innerHTML` exists only inside `selection.html()`, which we would not call |
| [@panzoom/panzoom](https://github.com/timmywil/panzoom) | 4.6.2, 2026-04-02 | MIT | 3.9 KB min (UMD), 6.8 KB ESM | 1 | active | yes; writes through `element.style` |
| [panzoom](https://github.com/anvaka/panzoom) (anvaka) | 9.4.4, 2026-03-26 | MIT | 9.2 KB min | 1, no ESM | slow, 181 open issues | yes |
| [svg-pan-zoom](https://github.com/bumbu/svg-pan-zoom) | 3.6.2, 2024-10-20 | BSD-2-Clause | 8.3 KB min | 1, no ESM | no release for two years | **no**: `setAttribute("style", …)` and a created `<style>` element |
| [three.js](https://github.com/mrdoob/three.js), current | 0.188.0, 2026-12-21 | MIT | **442.0 KB**, source only | 2 | very active, 10 releases in 12 months | yes; no `eval`, worker, `innerHTML` or blob URL in the two core files |
| three.js, last with minified files | 0.185.1, 2026-07 | MIT | **190.4 KB** min | 2 | superseded | yes, same search |
| `OrbitControls` (and `MapControls`) | with three.js | MIT | 8.6 KB (9.8 KB), source | 1 (2) | with three.js | yes; sets `element.style` |
| [camera-controls](https://github.com/yomotsu/camera-controls) | 3.1.2, 2025-11-17 | MIT | 12.6 KB min | 1 | last commit 2026-02 | yes |
| [OGL](https://github.com/oframe/ogl) | 1.0.11, 2025-01-27 | Unlicense | 38.8 KB for a map subset, 90.4 KB whole; source | 21 / 64 | **stalled**: last commit 2025-04-13 | subset yes; the Draco and Basis loaders create workers |
| [twgl.js](https://github.com/greggman/twgl.js) | 7.0.6, 2026-12-21 | MIT | 78.0 KB, source (full module) | 1 | active | yes |
| [regl](https://github.com/regl-project/regl) | 2.1.1, 2024-11-12 | MIT | 28.7 KB min | 1, no ESM | no release for two years | **no**: generates code with `Function.apply` (`dist/regl.js`, line 6015) |

Looked at and left out: Babylon.js (75.7 MB unpacked, Apache-2.0) and PixiJS (81.1 MB unpacked,
10 dependencies) are larger than the task; Leaflet and OpenLayers are built around tiled geographic
maps.

**Licences.** MIT (Expat), ISC, the 2- and 3-clause BSD licences and the Unlicense are
GPL-compatible according to the [GNU licence list](https://www.gnu.org/licenses/license-list.html), so all candidates may ship in a
GPL-3.0-only work with their notice kept. The project's own allow-list for Maven dependencies
(`OssLicensePolicy.kt`, ADR-0197) names MIT and BSD but neither ISC nor the Unlicense; d3 or OGL would
need that decision too. The OGL package contains no separate licence file; its text
stands in the readme only.

**three.js no longer ships minified files.** They were removed in r186
([PR #33893](https://github.com/mrdoob/three.js/pull/33893)), with the advice to let a CDN minify.
Neither a CDN nor a bundler with tree-shaking is open to us, so there are three ways, to be decided
with the 3D prototype's result:

1. Pin 0.185.1 minified: 190 KB, but frozen, with no upstream fixes.
2. Ship the current source: 442 KB, always the published file, easy to review and update.
3. Minify the published file once ourselves and commit the result: small and current (probably near
   option 1 in size, not measured), but the served file is then no longer the published one, which is
   the argument ADR-0250 makes against a bundler.

Every asset has a content hash and is cached for a year, so this is a cost of the first visit per
version, on the map page only. For scale: the eleven head scripts of a page were once measured at
85 KB gzipped (`docs/specs/frontend-ajax-mutations.md`, line 2457).

## Precision

A 32-bit float has 24 significant bits. The distance between two neighbouring values (measured by
computation):

| Distance from the origin | float32 step | float64 step |
| --- | --- | --- |
| 1 million m | 0.06 m | 0.0000000001 m |
| 100 million m | 8 m | 0.00000001 m |
| 1 billion m | 64 m | 0.0000001 m |
| 10 billion m | 1,024 m | 0.000002 m |
| 100 billion m | 8,192 m | 0.00002 m |

A station a few hundred kilometres from a planet is thus still *separable* in float32 at 10 billion
metres, but it moves in steps of a kilometre once the view is zoomed to that scale. That is the
jitter. JavaScript numbers are doubles and have no problem at any of these distances.

**WebGL.** `highp` in a shader is logically an IEEE 754 single
([GLSL ES 3.20](https://registry.khronos.org/OpenGL/specs/es/3.2/GLSL_ES_Specification_3.20.html);
WebGL 2 uses 3.00). There is no double. So:

- *Camera-relative origin.* Compute `position - origin` in doubles, with the origin at the camera
  target, and upload only the difference.
- three.js already does this for the **place of an object**: `Matrix4` keeps a plain array of doubles
  and `modelViewMatrix` is multiplied on the CPU (`three.module.js`, line 18447), so a `Mesh` or
  `Sprite` with its own position is stable. It does **not** do it for coordinates **inside** a buffer:
  `Points`, lines and `InstancedMesh` store `Float32Array`s, and the instance matrix is applied in the
  shader. Those must be built relative to a near parent (an orbit around its planet, not around the
  star) or rebuilt when the origin moves.
- OGL's matrices are plain arrays too; twgl's default to `Float32Array`, so there we would do the
  subtraction ourselves.

**Depth.** With a normal 24-bit depth buffer the resolution at distance *z* is about
*z*² / (*near* × 2²⁴). For near = 100 km and *z* = 10 billion m that is about 60 million m: useless.
three.js offers `logarithmicDepthBuffer`, documented for huge differences of scale in one scene, and
`reversedDepthBuffer`, which needs the extension `EXT_clip_control`
([WebGLRenderer](https://threejs.org/docs/pages/WebGLRenderer.html)). The logarithmic variant writes
the depth per fragment, which costs fill rate on a phone (inferred). A map has a cheaper way: draw
markers, orbits and labels without depth test, and scale the scene so that only the few visible
bodies need one.

**SVG.** The specification asks for *at least* single precision and only recommends more for
transformations ([SVG 2, 4.2.1](https://www.w3.org/TR/SVG2/types.html)). In practice it is worse.
Measured in Chromium 156, five marks 10 to 700 m beside an origin at 10 billion m, one metre per pixel:

| Way of drawing | Result |
| --- | --- |
| SVG, metres in `x`, panned by a group's `transform` | the attribute is clamped to 33,554,428; all five marks fall on one point |
| SVG, metres in nested `transform`s | all five marks at pixel 0 |
| Canvas, metres in `fillRect` with a `setTransform` | nothing is drawn |
| Canvas, metres in nested transforms | all five marks at pixel 0 |
| Canvas, difference computed in JavaScript | exact: 10, 60, 110, 300, 700 |

**So neither SVG nor Canvas may be given metres.** The rule for both: compute
`screen = (metre - centre) × scale` in JavaScript and hand over pixels. This also rules out the usual
recipe of every pan-and-zoom library, which applies one transform to a group. They could only serve
as a source of gestures; their transform state would have to be re-centred by us. Firefox and Safari
were not measured; the rule makes that irrelevant.

## Number of objects

Assumption: hundreds to low thousands per system; a parallel ticket counts them. Measured in desktop
Chromium 156, all marks moving, a circle and a text label each, median of 30 frames:

| Marks on screen | SVG: attributes and layout | Canvas 2D: drawing and one read-back |
| --- | --- | --- |
| 200 | 0.7 ms | 0.7 ms |
| 1,000 | 2.7 ms | 3.3 ms |
| 3,000 | 8.9 ms | 11.6 ms |
| 10,000 | 36.4 ms | 43.4 ms |

The SVG column leaves out painting, so the two columns do not say which is faster. They show that
1,000 marks are harmless on a desktop and that 3,000 use half a 16.7 ms frame before painting. No
phone was measured. I assume one is four to six times slower, which puts the limit near 500 moving
marks; the prototype has to confirm it.

| Visible at the same time | Consequence |
| --- | --- |
| up to about 500 | SVG as it is |
| 500 to 3,000 | SVG with culling and grouping: hide what is off screen, show moons and stations only when zoomed in. A map needs this anyway, since at system scale a planet's stations lie on one pixel |
| more than 3,000 | Canvas 2D for the marks, a small set of HTML or SVG elements for focus and labels |
| far more than 10,000 | WebGL, also for 2D |

In 3D a few thousand marks are no problem as one `Points` object or `InstancedMesh` (inferred), at
the price of the buffer rule above. Up to some hundred, single sprites are simpler and stable.

## Phones

- **Touch.** The browser takes pan and pinch for itself unless `touch-action` says otherwise
  ([MDN](https://developer.mozilla.org/en-US/docs/Web/CSS/Reference/Properties/touch-action)). With
  `none` on the map area one finger no longer scrolls the page, so the map must not fill the page
  without a way past it. The repository has a precedent for hand-written Pointer Events
  ([ADR-0191](../adr/0191-touch-drags-the-crew-board-through-pointer-events.md)), which also
  rejected a vendored library for one surface.
- `OrbitControls` maps one finger to rotate and two to zoom and pan
  ([documentation](https://threejs.org/docs/pages/OrbitControls.html)) and sets `touch-action: none`
  itself. d3-zoom handles pinch and double tap.
- **Hit areas** must reach 44 px on touch classes (REQ-UI-009). In SVG that is an invisible larger
  circle per mark; in Canvas and WebGL a nearest-mark search in screen space.
- **Battery.** Not measured. The lever is the same for all: draw only when something changed, never
  in an endless `requestAnimationFrame` loop. In three.js that means rendering on the controls'
  `change` event, and capping the pixel ratio, for example at 2.
- **Lost context.** A browser may take a WebGL context away, for example when memory is short
  ([MDN](https://developer.mozilla.org/en-US/docs/Web/API/WebGL_API/WebGL_best_practices)). It comes
  back only if `webglcontextlost` is cancelled
  ([WebGL specification](https://registry.khronos.org/webgl/specs/latest/1.0/)). three.js cancels it
  and re-initialises itself on `webglcontextrestored` (`three.module.js`, from line 17391). With
  drawing on demand our code must then request a frame. OGL has no handling of it (only a `TODO` in its
  renderer), and twgl leaves it to the caller. Canvas 2D and SVG do not need it.
- **No WebGL.** three.js needs WebGL 2 (WebGL 1 was dropped in r163) and its constructor throws when
  it gets no context. A 3D map therefore needs a second representation: the place list below is the
  minimum. How many members have no WebGL 2 is unknown; the browser floor makes it rare (inferred),
  mostly blocked drivers.

## Accessibility

| | SVG | Canvas 2D | WebGL |
| --- | --- | --- | --- |
| Focus per place | native: `tabindex` or `<a>` on an element ([SVG 2](https://www.w3.org/TR/SVG2/interact.html)) | none; needs elements in the fallback content or beside it | as Canvas |
| Name for a screen reader | role, `<title>` or `aria-label` per element ([SVG-AAM](https://www.w3.org/TR/svg-aam-1.0/)) | none | none |
| Focus ring, hover, colour tokens | CSS, so the design system applies | drawn by hand; tokens read through `getComputedStyle` | as Canvas |
| Existing axe checks see the marks | yes | no | no |

The HTML standard describes the way for a canvas: focusable elements in the fallback content, one per
interactive region ([canvas](https://html.spec.whatwg.org/multipage/canvas.html)).

Whatever draws the map:

- **A place list beside the map is the text alternative**, as a real HTML list or tree following
  system, planet, moon, station, with the same search and filters. It also serves phones, keyboards
  and browsers without WebGL. Hundreds of tab stops in the map are no alternative: one tab stop with
  arrow keys inside, or the list as the keyboard path.
- **Buttons for zoom, reset and "centre on place"** are required, not a convenience: WCAG 2.2 asks for
  a single-pointer way beside multi-finger gestures (2.5.1, level A) and beside dragging
  (2.5.7, level AA) ([WCAG 2.2](https://www.w3.org/TR/WCAG22/)).
- `OrbitControls.listenToKeyEvents()` gives arrow keys for panning only; zoom and selection are ours.
- Flights of the camera respect `prefers-reduced-motion`.

## Taking a library into the frontend

The tooling already ignores `static/js/vendor/`: ESLint (`frontend/eslint.config.mjs`, line 125),
the type check (`frontend/tsconfig.json`, line 48), Prettier (`frontend/.prettierignore`), the
module and ratchet tests, and CodeQL (`.github/workflows/codeql.yml`, line 78). Still, a vendored
library does **not** work by dropping it in. Needed for three.js:

1. **Rewrite its import specifiers.** `ModuleImportMap` maps only absolute paths of the form
   `/js/….js` (line 81); a relative import is logged as a warning and left out, so the file would load
   under its unhashed address. `three.module.js` imports `./three.core.js`, and `OrbitControls.js`
   imports the bare name `three`, which a browser cannot resolve without a map entry. Both become
   `/js/vendor/<file>.js`. That is a small, documented patch per update (2 files for three.js,
   9 for d3-zoom, whose `.mjs` files must also be renamed, 21 for the OGL subset, none for twgl).
2. **Allow the import.** A domain may import only its own folder and `/js/kernel/`. The ESLint rule
   `no-restricted-imports` (line 180), `ModuleScriptsTest` (pattern at line 77) and REQ-FE-035 with
   ADR-0250 need an exception for `/js/vendor/`, best limited to one adapter module of the map.
3. **Add type declarations.** Excluding the folder does not stop the type check once a checked script
   imports from it. Measured with the repository's TypeScript and equivalent settings: the import of an
   untyped file fails (TS7006), and a `.d.ts` file beside it makes it pass. `@types/three` is 2.1 MB
   unpacked with six dependencies; a short hand-written declaration of the few classes used is enough.
4. **List the licence.** An entry in `frontend/oss-bundled-components.json` puts the library on the
   licence page (REQ-UI-021), and its licence text ships beside it. The build's licence gate reads
   Maven dependencies only, and `OssBundledComponentsTest` checks fonts and images, not scripts, so
   nothing would notice a missing entry.
5. **Watch for updates.** Dependabot reads `package.json`, the images and the workflows, not a
   committed file, so updates and security notices would be manual. A development dependency in
   `frontend/package.json` plus a check that the committed file equals the package (after the patch)
   would close that gap. Copying from `node_modules` at build time would not fit as is: the image
   build deliberately works without Node for the main sources.
6. **Write the ADR.** It would be the first third-party script in the product.

A classic (UMD) script is no shortcut: every external script except one must be a module
(`ModuleScriptsTest`).

Lint gates otherwise see only our own code. CSS for the map goes through Stylelint and the tokens as
usual. `style=""` attributes stay forbidden, while SVG presentation attributes such as `transform`
and `cx` are allowed.

## Recommendation

### 2D prototype: plain SVG, no library

- Marks are elements: focus, names, hover, tokens and hit testing come from the browser, which is most
  of the accessibility work and all of the "fully usable on a phone" selection logic.
- The one thing libraries offer, a transform on a group, is exactly what fails at these distances. With
  the projection computed by us, what remains is wheel, drag, pinch and double tap. d3-zoom would
  supply that for 22 KB and nine patched files, which is a poor trade for one page.
- It adds no third-party script, no ADR on vendoring and no type declarations.
- Condition: keep model, projection and drawing apart, so the drawing layer can be swapped for Canvas
  2D if the count or a phone demands it.

Go to **Canvas 2D** instead if a mid-range phone drops below a smooth pan with culling switched on, or
if more than about 3,000 marks must be visible at once.

### 3D prototype: three.js with `OrbitControls`

- It is the only candidate that brings double-precision object matrices, recovery from a lost context,
  touch and arrow-key controls, picking and both depth remedies, and that is actively maintained.
- It runs under the policy unchanged, as far as reading the code can show.
- OGL would be a fifth of the size but is stalled and does not recover a lost context. twgl.js is
  maintained and a single file, but has no scene, camera, controls or picking; we would write them.
  It is the fallback if the size of three.js is not acceptable. regl cannot run here.
- For the prototype use 0.185.1 minified or the current source; the choice between the three ways above
  belongs to the ADR.
- Labels as HTML elements over the canvas (own code, or `CSS2DRenderer`, 2.6 KB, which writes through
  `element.style`), and the place list as the text alternative.

### What the prototype should measure

1. Frame time while panning on a real mid-range phone, 2D and 3D, with the real number of places.
2. Both maps under the real headers with Trusted Types in `enforce`, watching for
   `securitypolicyviolation`.
3. Jitter: zoom to a station at the outermost planet and pan slowly.
4. Lost context: `renderer.forceContextLoss()`, then `forceContextRestore()`, and a phone that puts the
   browser in the background.
5. First load of the 3D page on a mobile connection.

## Not established

- The real number of objects and the largest distance per system (parallel ticket).
- Any behaviour on a phone: frame rate, battery, frequency of lost contexts.
- Precision behaviour of Firefox and Safari with raw metres (only Chromium was measured).
- That the libraries run under our policy. The finding rests on searching their code for `eval`,
  `Function`, workers, blob URLs, HTML sinks and style attributes, not on running them.
- The share of members without WebGL 2.
- The exact size of a self-minified current three.js.

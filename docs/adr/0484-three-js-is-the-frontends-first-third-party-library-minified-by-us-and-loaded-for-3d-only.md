# ADR-0484 — three.js is the frontend's first third-party library, minified by us and loaded for 3D only

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`starmap.md`](../specs/starmap.md) (REQ-MAP-028) · #4341 · #4351 ·
  [ADR-0239](0239-the-browser-baseline-is-baseline-2025-and-trusted-types-follow.md) ·
  [ADR-0250](0250-scripts-are-es-modules-behind-a-per-page-import-map.md) · REQ-UI-021 · REQ-FE-035

## Context

The 3D view of the starmap needs WebGL. The frontend ships no third-party JavaScript so far and has no
bundler; its scripts are ES modules behind an import map. three.js runs under the enforced Trusted
Types policy (measured with 0.185.1 in headless Chromium). Its current release publishes no minified
module: 442 KB compressed, against 190 KB for the last release that did.

## Decision

1. **We use the current three.js** as a `devDependency` of `frontend/package.json`, so Dependabot
   proposes its updates.
2. **We minify it ourselves.** A script builds the module and its core from `node_modules` with
   rewritten import specifiers, and the result is committed. CI builds it again and fails when the two
   differ. Its orbit controls are not part of it: all three views share the gestures of the map.
3. **It loads only when a member chooses 3D.** The page and the flat views never request it. For that
   there is one exception to the ban on `import()` (REQ-FE-035): `starmap-globe-loader.js` may load
   `/js/starmap/starmap-globe.js` and nothing else. The page's import map names the content-hashed URLs
   of that module and of what it imports, and the content security policy stays as it is. ESLint and
   `ModuleScriptsTest` refuse a second place. Owner decision.
4. **Without WebGL 2 the 3D view is not offered**, and the flat views stay complete.
5. The library is listed on the page „Open-Source-Lizenzen" and is exempt from the import boundaries
   of our own modules.

## Consequences

- A member who never opens 3D downloads nothing of it.
- An update is a dependency bump plus one script run, and CI catches a forgotten run.
- The repository holds one generated file that nobody reviews by reading. The CI comparison is what
  makes it trustworthy.
- The minifier becomes a build tool of the frontend.

## Alternatives considered

- **Pin 0.185.1, the last minified release.** No fixes any more, which is worse every month.
- **Ship the current release unminified.** 442 KB compressed on a phone for one view.
- **A smaller library such as twgl.js.** 78 KB, but camera, picking and materials would be our own
  code.
- **A bundler for the frontend.** ADR-0250 rejected it, and one library does not change that.

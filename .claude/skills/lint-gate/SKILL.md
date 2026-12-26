---
name: lint-gate
description: The full local lint gate that must be green before every push — Spotless with Prettier, Ruff and shfmt, Checkstyle, SpotBugs, the strict frontend asset linters (Stylelint, ESLint, HTMLHint) and the JS type check. Use when preparing to push, when CI fails on formatting or lint, or when auto-fixing CSS/JS findings with the Gradle Node plugin's private Node.
---

# Lint gate

The root `AGENTS.md` carries the binding rule: **before every push, `./gradlew spotlessApply`
(whole repo) plus the full frontend asset-lint gate must be green — no exceptions.** This skill is
the how-to behind that rule.

## Why `spotlessApply` alone is not enough

**Run `./gradlew spotlessApply` (whole repo) locally before *every* push — no exceptions, even for a one-line test or comment edit.** It runs every formatter of the repository (REQ-OPS-058, ADR-0390): google-java-format over **all** Java source sets (incl. `e2e`), ktfmt over the Gradle Kotlin scripts, Gson over JSON, Ruff over the Python scripts (`:ruffFormatApply`), shfmt over the shell scripts and `.githooks/*` (`:shfmtApply`), Prettier over the CSS/JS of the frontend, the Keycloak theme and `docs/exchange/assets` (`:frontend:prettierApply`), and whitespace and the final newline of YAML / Markdown / `.properties`. `./gradlew spotlessCheck` checks all of them and is what the `pre-push` hook runs. Running a narrower task (`:<module>:checkstyleMain`, `compileE2eJava`, …) is **not** a substitute and will let a formatting violation slip through to CI. Checkstyle does not help there: `checkstyleTest` and `checkstyleE2e` run only `InvalidJavadocPosition` (`config/checkstyle/javadoc_position.xml`, ADR-0222), so Spotless is the only gate on the `test` and `e2e` source sets' formatting. Spotless is wired into `check` via `isEnforceCheck = true`, and Checkstyle runs with `isIgnoreFailures = false` + `maxWarnings = 0` — any unformatted file or new Checkstyle warning fails CI immediately.

## The strict frontend gates CI runs independently

**ALL lint tasks must be green locally before *every* push — no exceptions.** Formatting (`spotlessApply`) is necessary but **not sufficient**: `:frontend:check` also depends on strict gates that are **not** covered by Spotless or Checkstyle and fail the build on any finding (`frontend/build.gradle.kts`, the `check` wiring at the end of the Node section):

| Task | Tool | Covers |
| --- | --- | --- |
| `:frontend:lintCss` | Stylelint | `static/css/**`, the page stylesheets under `static/css/pages/<domain>/` included — e.g. media-query *range* notation `(width <= Npx)` not `(max-width: Npx)`, modern `rgb(r g b / a%)` not `rgba(...)`, complex `:not(a, b)`, kebab-case id selectors. A colour token's alpha variant is `color-mix()`, not `rgb()` — that and the `--z-*` scale are checked by `ColourTokenCopyTest` / `ZIndexScaleTest` in `:frontend:test`, not by Stylelint |
| `:frontend:lintCssInline` | Stylelint (+ postcss-html for templates) | any `<style>` block that comes back into a template — with the tiny `.stylelintrc.templates.json` rule set, not the strict one |
| `:frontend:lintJs` | ESLint | `static/js/**` and the Node scripts `scripts/**/*.mjs` at ES2025 — `no-var` → `let`/`const`, `prefer-const`, `object-shorthand`, `prefer-template`, `prefer-arrow-callback`, `prefer-object-has-own`, `logical-assignment-operators` (all autofixable), `radix`, unused caught errors `_`-prefixed, any raw `fetch` / `XMLHttpRequest` outside the transport (REQ-FE-002, REQ-FE-031), `Promise.try` / `RegExp.escape` / `Float16Array` (above the browser floor, ADR-0239), any HTML or script sink outside `krt-html.js` / `krt-fetch.js` — `innerHTML =` (even `''`; use `replaceChildren()`), `insertAdjacentHTML`, `parseFromString`, `createPolicy`, `eval` — so markup goes through ``krtHtml.set(el, krtHtml`…`)`` (Trusted Types, REQ-FE-022), … |
| `:frontend:lintProbeJs` | ESLint | the e2e probe script, extracted from its Java text block |
| `:frontend:lintHtml` | HTMLHint's rule engine (`scripts/lint-html.mjs`) | `templates/**` against `.htmlhintrc`; fails on any finding or an empty template root |
| `:frontend:testLintHtml` | Node | the template lint lists every template and reports findings per file |
| `:frontend:prettierCheck` | Prettier | CSS / JS / `types/**/*.d.ts` / `scripts/**/*.mjs` formatting, plus the CSS/JS of the Keycloak theme and `docs/exchange/assets`; `spotlessCheck` runs it too |
| `:frontend:typecheckJs` | `tsc --noEmit` | every script, strict with `noImplicitAny` (REQ-FE-018, ADR-0125) |
| `:frontend:testGenApiTypes` | Node | the self-test of the OpenAPI → `.d.ts` emitter |
| `:frontend:testKrtFetchReadJs` | Node | the read path `krtFetch.get` / `getJson` (REQ-FE-031) |
| `:frontend:testEslintBans` | Node + ESLint API | the transport, baseline and Trusted Types sink bans fire on planted sources |
| `:frontend:testTrustedTypesJs` | Node | the `krtHtml` builder and the two Trusted Types policies (ADR-0239) |
| `:frontend:testClientErrorCspJs` | Node | the beacon's CSP violation report: policy name, sink, code origin (REQ-SEC-064) |
| `:frontend:checkExchangeDocs` | Python + markdownlint (pinned in `.github/tools/markdownlint`) + Node | everything under `docs/exchange/` exactly as the Exchange Docs workflow checks it, the Jekyll build aside: **no German text** (no umlaut, `ß` or `„`: write *Connected applications*, *warehouse*, *Material Exchange*), every relative link and anchor resolving, **markdownlint lines of at most 100 characters** (tables and code blocks exempt — rewrap the whole paragraph after an edit), the DPoP reference tests, the OpenAPI reference preparation. Needs Python on `PATH` (`python3`, `python` on Windows, or `-PpythonExecutable=…`). Run it after **every** edit of the developer pages: `./gradlew :frontend:checkExchangeDocs` |
| `:frontend:testTypecheckRatchet` | Node | every script (subfolders too) is listed in a domain of `typecheck-ratchet.json`; each script lives in its domain's folder; no suppression pragma; `tsconfig.json` keeps `strict`, `checkJs`, `noImplicitAny` and `useUnknownInCatchVariables` on (REQ-FE-018) |
| `:frontend:checkVendoredThree` | Node + terser | `static/js/vendor/` equals a fresh build of the `three` version in `package-lock.json`; after a bump run `:frontend:vendorThree` and commit the result (ADR-0484) |
| `ruffLint` (root) | Ruff (`ruff check --no-fix`) | every Python file `ruffFormat` owns, with Ruff's default rules and `ruff.toml` — e.g. `subprocess.run` without an explicit `check=`, `%` formatting (write an f-string), a PEP 604 union without `from __future__ import annotations` on the py39 target, `open()` outside a `with` (REQ-OPS-060) |

Before pushing, run the whole sweep and get it to **zero findings**:

```bash
./gradlew check
```

For a faster loop on a CSS/JS/template-only change, the frontend gates alone:

```bash
./gradlew :frontend:lintCss :frontend:lintCssInline :frontend:lintJs :frontend:lintProbeJs :frontend:lintHtml :frontend:prettierCheck :frontend:typecheckJs :frontend:testTypecheckRatchet
```

## Auto-fixing Python findings

`./gradlew ruffLint` lists them. Ruff's safe fixes come from the binary Gradle installed: `build/tools/ruff/ruff check --config ruff.toml --fix <file.py>` (`ruff.exe` on Windows), then `./gradlew spotlessApply` and `ruffLint` again. Review every fix Ruff calls unsafe before you keep it.

## Auto-fixing CSS / JS findings

Prettier findings: `./gradlew spotlessApply` (or `:frontend:prettierApply` alone). Stylelint/ESLint auto-fix most of theirs — the Gradle Node plugin's private Node (not on `PATH`) lives under `frontend/.gradle/nodejs/node-v<version>-<os>/`; put it on `PATH` and run `node_modules/.bin/stylelint --fix <file.css>` / `node_modules/.bin/eslint --fix <file.js>` from `frontend/`, then re-run the Gradle lint task to confirm.

Never push relying only on the tests + Spotless being green.

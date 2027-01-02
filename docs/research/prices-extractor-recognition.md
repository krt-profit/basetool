# Bringing Tallyline's terminal recognition into the SC Extractor

Research for [#4731](https://github.com/krt-profit/basetool/issues/4731), 2027-01-02. Source reading
only; no code of either project was built or run. Sources, pinned:

- **T** = [`tallyline-sc/tallyline@696c4c88`](https://github.com/tallyline-sc/tallyline/tree/696c4c88f8457e6ed5e8f480d69612e328a817ad),
  the head of draft PR [#152](https://github.com/tallyline-sc/tallyline/pull/152). The recognition is
  not on Tallyline's `main`, and Tallyline has no published release.
- **E** = [`krt-profit/basetool-sc-extractor@43b87649`](https://github.com/krt-profit/basetool-sc-extractor/tree/43b876498f202cc8406112ec5adf0a4840b46b7e),
  release v2.15.1.

## Recommendation

**Ship a small headless Tallyline executable inside the Extractor's MSI and talk to it over
stdin/stdout with a versioned JSON contract.** The Extractor keeps what it already has: intake,
review UI, sign-in and sending. Tallyline stays the only owner of the terminal reading rules.

- It is the only way that neither maintains the recognition twice nor puts a second native runtime
  into the JVM process.
- The seam nearly exists. The recognition crate is free of UI, network and storage; what is missing
  is a second composition root and the contract.
- The cost is a second `onnxruntime.dll` (20.6 MB on disk, about 7 MB compressed) plus the program.

**It is not ready to ship.** Tallyline has no end-to-end accuracy figure for a whole screenshot, and
its own plan lists automatic location and calibration as open. Terminal capture in the Extractor
waits for that baseline whichever way is chosen. Until then every field needs the member's review.

## Comparison

| | 1. Headless executable | 2. Native library (Java FFM) | 3. Kotlin port | 4. Extend the refinery pipeline |
|---|---|---|---|---|
| Seam | process, JSON | C ABI around the same crates | none, code copied | none, new Kotlin code |
| To add in Tallyline | composition root, contract, release artefact | the same, plus exported `unsafe` functions, a memory and panic contract, a loader for a foreign host | nothing, but a stable rule set to port | nothing |
| To add in the Extractor | process handling, mapping, UI | bindings, mapping, UI | 12,336 lines of recognition source plus name matching, UI | cards, headings, sides, selector, sizes, currency mark, name matching, UI |
| Second ONNX Runtime | yes, in its own process | yes, in the **same** process; the present loader refuses that | no | no |
| Added size | ~7 MB compressed + program (unmeasured); ~26 MB more if the models are not shared | the same | about none | about none |
| Signing | neither project signs; one more unsigned `.exe` | one more unsigned `.dll` | unchanged | unchanged |
| Licence | both GPL-3.0-or-later | same | same, with origin notices | no import |
| Update coupling | pinned artefact and contract version | pinned artefact and ABI version | every rule change is ported by hand | none, and no shared progress |
| Accuracy evidence that carries over | Tallyline's, same code | Tallyline's, same code | none until re-measured | none for terminals |
| A crash takes down | the helper | the app | – | – |
| Maintained twice | the contract and its fixtures | the contract and the ABI | the recognition and its tests | the whole problem, solved twice |
| **Verdict** | **recommended** | rejected | rejected | rejected as the main way |

## The seam in Tallyline today

- **`recognition`** depends only on `game`, `reference-data` and `shared-kernel`
  (T `crates/recognition/Cargo.toml`). It asks a caller for text lines through two traits,
  `TextDetector` and `ShopDetector` (T `crates/recognition/src/api.rs`).
- **`adapter-ocr`** implements both traits with PP-OCRv6 Small
  (T `crates/adapter-ocr/src/text_detector.rs:48-75`).
- **Entry points a helper needs are public:** `locate_for_review` proposes the panel outlines
  (T `crates/recognition/src/panel_proposal.rs:55`), `read_shop_preview` returns side, commodity,
  price, quantity and box sizes per card (T `crates/recognition/src/shop_preview.rs:32-43,214`),
  `TerminalResolver` and `StitchingService` cover the terminal and several captures.
- **`workflows` is not the seam.** It re-exports these functions (T `crates/workflows/src/api.rs:16-17`)
  but otherwise carries drafts, releases and the UEX queue. A helper calls `recognition` directly.
- **The wiring sits in the app.** Loading the runtime, the worker and the packaged models are private
  to `crates/app/src/location_wiring.rs:123-163,306-309`. The only headless program is a developer
  probe that reports lines, not cards, and states that it proves no accuracy
  (T `crates/app/examples/README.md:5,23`).
- **Reference data can come from elsewhere.** `ReferenceApplication` takes any `ReferenceDataCache`
  and yields the snapshot (T `crates/reference-data/src/api.rs:78-99,306`). Basetool commodities and
  terminals with their UEX ids can fill it; `GET /exchange/v1/trade-routes/catalog` already lists
  both (REQ-TXCH-007). That route needs the scope `exchange.traderoutes.plan`, which is a point for
  the exchange-contract ticket.

## Each way in detail

### 1. Headless executable

**What must be added.** Only `app` and `tools/ocr-eval` may depend on adapters, and the architecture
check rejects an unlisted crate (T `xtask/src/architecture.rs:36-45,238-264`,
`docs/plan/02-architecture.md:79,132`). A new composition root is therefore a documented change. It
needs `recognition`, `reference-data`, `adapter-ocr`, image decoding from `adapter-files` and the
loader checks from `adapter-platform`. The last two also pull in `workflows`, and `adapter-platform`
brings the HTTP client, TLS and key store (T `crates/adapter-platform/Cargo.toml`). Splitting the OCR
host checks into a crate of their own keeps the helper small and free of network code.

**Runtime.** The helper loads only an `onnxruntime.dll` that lies beside it and matches a
compiled-in SHA-256 (T `crates/adapter-ocr/src/runtime/library.rs`). Both projects use ONNX Runtime
1.32.0, but the files differ:

| `onnxruntime.dll` 1.32.0, Windows x64 | Bytes | SHA-256 |
|---|---:|---|
| Tallyline, from Microsoft's GitHub archive | 20,602,168 | `348c3d29…bc775f042` |
| Extractor, from the Maven package | 20,602,168 | `10b98ae7…a9d210e` |

So the Extractor's copy cannot serve the helper as it stands. Whether the Java binding runs on
Tallyline's file was not tested.

**Models.** Detector (9,880,512 bytes) and recogniser (21,159,378 bytes) are byte-identical in both
repositories. The dictionaries differ by one byte in length. The Extractor holds the models inside
its JAR; `PanelOcr.fromFiles` can already read them from disk
(E `src/main/kotlin/com/basetool/bpextractor/refinery/OcrModels.kt:43-55`). Shipping them once as
files serves both, if the helper accepts their folder and both use Tallyline's dictionary.

**Package size.** The v2.15.1 MSI has 178,889,351 bytes
([release](https://github.com/krt-profit/basetool-sc-extractor/releases/tag/v2.15.1)). Deflate
measured on the files gives 7.4 MB for the DLL and 26.0 MB for the two models; the MSI uses another
compressor, so these are *estimates* of the growth: about 4 % with shared models, about 19 % without,
plus the program. The program's size is unknown. For scale, a complete Tallyline development MSI,
desktop UI and the older ONNX Runtime 1.31.0 included, had 40,565,364 bytes (T `docs/prebuilt-package-verification.md:53-58`).

**Packaging.** The Extractor already places native files in the app image through
`appResourcesRootDir` (E `build.gradle.kts:103-137`); the helper goes the same way.

**Prerequisite.** Tallyline deliberately ships no Visual C++ runtime and needs version 14.44 or newer
on the PC (T `docs/adr/0009-visual-cpp-runtime-as-prerequisite.md:33-35`). The Extractor has no such
check. A clean-PC test must show whether the helper starts, and the app must explain it if not.

**Signing.** The Extractor's MSI is unsigned, gets Defender false positives, and relies on a SHA-256
and a build attestation (E `README.md:85-122`). Code signing is also an open owner decision in
Tallyline (T `docs/plan/10-supply-chain-security.md:119`). One more unsigned executable may raise
the false-positive rate; that is a judgement, not a measurement. `jpackage` documents
[no Windows signing option](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html),
so signing would be a separate step. The Extractor's attestation covers the MSI, not where the helper
came from: its build must verify Tallyline's own hash and attestation.

**Licence.** Both are GPL-3.0-or-later (T `Cargo.toml`, E `CLAUDE.md:798`), so bundling is fine either
way. The FSF regards programs that talk over pipes as
[normally separate](https://www.gnu.org/licenses/gpl-faq.html#MereAggregation). The duty that remains
is GPL-3.0 §6(d): the release must say where the matching Tallyline source is. Tallyline's notices for
ONNX Runtime, the models and its crates travel along.

### 2. Native library through the Java foreign function API

The API is part of Java since
[version 22](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/foreign/Linker.html),
and the Extractor runs on JDK 27 with native access enabled (E `build.gradle.kts:75,124`). It is
technically possible, but fights the loader:

- Tallyline refuses to start when an `onnxruntime.dll` is already mapped in the process
  (T `crates/adapter-platform/src/windows_ocr.rs:108-113`). The refinery OCR maps one.
- It then restricts the DLL search of the whole process
  (T `windows_ocr.rs:114-119`). Windows
  [cannot revert that](https://learn.microsoft.com/en-us/windows/win32/api/libloaderapi/nf-libloaderapi-setdefaultdlldirectories)
  for the life of the process, so it would also bind the JVM.
- It looks for its files beside the running executable, which would be the Java launcher.
- The workspace forbids `unsafe_code` (T `Cargo.toml:59`), and that lint
  [covers `no_mangle` exports](https://doc.rust-lang.org/rustc/lints/listing/allowed-by-default.html).
- A wrong function description can crash the JVM, says the `Linker` documentation above.

Weakening those guards for one foreign host buys only the saved process start.

### 3. Kotlin port

`recognition` has 12,336 source lines and 12,605 lines of integration tests; `reference-data`, which
holds the name matching, adds 2,812. The Extractor's whole refinery package has 5,355. Its detector
returns axis-aligned boxes (E `TextDetector.kt:16-19`) where Tallyline needs four corners and a
rectified crop, so the OCR layer changes too. The rules are still moving, and each change would be
ported and measured again. The licence allows it; the upkeep does not pay.

### 4. Extend the refinery pipeline

Reusable: the two ONNX sessions, text lines with boxes, symbol positions, and the review pattern. Not
reusable: the layout, which hangs on the refinery's headers and column distances
(E `SetupLayout.kt:63-77`), and the consistency checks, which use yields and totals that a commodity
terminal does not show.

Tallyline's own history shows what a plain approach yields. With the *same* model output, its first
price parser got 164 of 622 prices exactly, a revised one 276, and 501 only with the printed currency
mark measured in the image (T `docs/research/paddleocr-vl18-corpus.md:25-38`). This way would rediscover that.

## Accuracy evidence available today

| Figure | What it measured | What it does not show |
|---|---|---|
| 501 of 622 prices exact, 0 wrong, 121 without a result | Small OCR on 174 masked panels with **supplied** outlines; the scorer used the annotated names to find the field | card assignment, automatic location |
| 326 exact prices on 399 complete card candidates | the same lines replayed through `read_shop_preview`; 223 further complete cards got no outline | name resolution: the catalogue was empty |
| 104 exact quantities, 22 exact box-size lists, on the same 399 | as above | most zero stocks are left to review, because `O` is not taken as 0 |
| 24 exact prices on 31 rows | rows whose section heading was visible in the same capture | stitching across captures, which was outside the test |
| 268 of 268 rows, 35 of 35 orders | the Extractor on **refinery** orders with two local vision models plus OCR | anything about terminals or OCR alone |

Rows 1 to 4: T `docs/research/paddleocr-vl18-corpus.md:9-69`. That report calls the data development
data without an independent holdout. Of the 174 captures, 169 are 3840 × 2160 and 5 are 2000 × 1125
(`:124-128`), so lower resolutions and ultrawide are unmeasured. Row 5: E
`docs/refinery-extractor/PHASE0_FINDINGS.md:690-741`, which itself warns against a general claim.

Timing: a median of 5.5 s per panel in a **debug** build, including the runtime start each time
(`paddleocr-vl18-corpus.md:170-176`). A helper that stays alive for a batch avoids repeated starts.

The screenshots used are public (T `corpus/README.md:43-56`), so the Extractor can test against the
same captures. They are game content, not GPL, and stay out of installers (`:36-39`).

## What Tallyline must deliver first

1. **The recognition on `main`**, out of the draft PR, so that an artefact has a stable source.
2. **A measured baseline for whole screenshots:** automatic location, scale and tone calibration, and
   field accuracy on captures not used for tuning (Tallyline
   [#105](https://github.com/tallyline-sc/tallyline/issues/105),
   [#111](https://github.com/tallyline-sc/tallyline/issues/111),
   [#112](https://github.com/tallyline-sc/tallyline/issues/112),
   [#126](https://github.com/tallyline-sc/tallyline/issues/126)). `locate_for_review` today uses one
   uncalibrated layout (T `panel_proposal.rs:40-49,59`).
3. **The headless composition root** with the OCR host checks split from the network code.
4. **A versioned JSON contract with fixtures.** In: image, catalogue (UEX ids and names, terminals),
   optionally corrected outlines. Out: contract and reader version, proposed outlines, terminal
   candidates, side, and per card the values with their state (read, ambiguous, unread) and position.
   Never the account balance. No listening socket, no network, no files written.
5. **A released Windows artefact** with SHA-256, build attestation, notices and source link. Today's
   workflows contain no release job (T `.github/workflows/`).

The Extractor can prepare its review screen and the Basetool report against the fixtures of step 4
before steps 2 and 5 are done. Its rule "exactly these two workflows" (E `CLAUDE.md:23`) needs the
owner-approved amendment.

## Update coupling

The Extractor pins helper version and SHA-256 and refuses an unknown contract version. A layout change
in the game then needs a Tallyline release **and** an Extractor release; the existing updater
delivers the latter. Loading the helper separately would be faster, but adds a second download and
trust path, so it is not proposed.

## Still unknown

- Size and memory use of a helper executable: none has been built.
- Whether one `onnxruntime.dll` can serve both programs, and why the two official files differ.
- Whether the helper starts on a PC without the Visual C++ Redistributable.
- Accuracy from a full screenshot to a complete row, on any capture class.
- JEP 454 itself could not be read (the site refused the request); Oracle's Java 25 documentation was
  used instead.

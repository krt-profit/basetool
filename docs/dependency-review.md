# Dependency review

The required check remains `Dependency review`. An internal PR requires successful graph
generation, snapshot submission, comparison and advisory review. A fork requires manifest review.
The merge queue verifies deliberate worker skips. Push and dispatch require a submitted graph.
On failure inspect generation, submission and the comparison warnings in that order. Never
mark a missing graph as an empty dependency set.

## Recover a missing comparison

Read the base and head commit IDs on the failed comparison. Inspect the two matching
**Dependency Graph** runs. Each push to `main` keeps a separate run for its commit. A later
merge cannot supply the snapshot for an earlier base. New commits on one PR still replace
its own outdated checks.

1. If submission is still running, wait for that exact commit. If the base upload failed or
   was cancelled, rerun the original upload and its dependants while the validated artifact
   is available. If it expired, rerun the original trusted push workflow in full.
2. Check that the selected base and head now compare without snapshot warnings. Rerun the
   failed comparison and its required verdict on the unchanged PR. If a reviewed snapshot
   cannot be restored, update the branch from a verified `main` and repeat all checks.
3. When submissions finish out of order, verify the current dependency list against the
   latest protected commit. If necessary, dispatch **Dependency Graph** on current `main`
   after the older submissions finish. Preserve the detector and correlator.

## Update verification metadata

Gradle verifies the dependency graph plugin in strict mode. On an action upgrade, regenerate
the normal verification metadata as described in [CONTRIBUTING](../CONTRIBUTING.md). Also
replay the exact pinned action's graph init scripts in an isolated Gradle home against
`:ForceDependencyResolutionPlugin_resolveAllDependencies` with
`--write-verification-metadata sha256`. Compare the generated JAR and Gradle module hashes
with the reviewed upstream files, then resolve again with `--dependency-verification strict`.
Keep the existing correlator when changing job names so base and head compare the same detector.
Record any change to the expected snapshot structure in the validator and its regression cases.

# Dependency review

The required check remains `Dependency review`. An internal PR requires successful graph
generation, snapshot submission, comparison and advisory review. A fork requires manifest review.
The merge queue verifies deliberate worker skips. Push and dispatch require a submitted graph.
On failure inspect generation, submission and the comparison warnings in that order. Never
mark a missing graph as an empty dependency set.

Gradle verifies the dependency graph plugin in strict mode. On an action upgrade, regenerate
the normal verification metadata as described in [CONTRIBUTING](../CONTRIBUTING.md). Also
replay the exact pinned action's graph init scripts in an isolated Gradle home against
`:ForceDependencyResolutionPlugin_resolveAllDependencies` with
`--write-verification-metadata sha256`. Compare the generated JAR and Gradle module hashes
with the reviewed upstream files, then resolve again with `--dependency-verification strict`.
Keep the existing correlator when changing job names so base and head compare the same detector.
Record any change to the expected snapshot structure in the validator and its regression cases.

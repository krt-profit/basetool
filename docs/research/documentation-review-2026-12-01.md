# Documentation review and consolidation proposals

Review date: 2026-12-01. The baseline was Basetool `2b6ec7233` (747 tracked Markdown files)
and the German member wiki at `4945af7` (34 pages). The review covered the project handbooks,
requirements, decisions, architecture chapters, runbooks, public Exchange documentation,
test descriptions, agent instructions and archived records. For the design system, the
baseline was the submodule revision recorded by Basetool.

## What was checked

| Question | Evidence |
| --- | --- |
| Can a reader reach the cited source? | Resolved local Markdown destinations and heading anchors, including the registered design submodule. The Exchange pages have their own publication-aware link checker. Checked wiki links in the separate wiki checkout. For 328 broken changelog archive links, verified the replacement file object at the tag of the original release. |
| Do published instructions describe the implementation? | Compared ports, URLs, credentials, roles and commands with the owning application profiles, Compose definitions, Gradle tasks, controllers, authorization tests and release workflows. Compared the privacy notice with the Alertmanager receivers and the documented discontinuation of the [SC Extractor](../specs/refinery-screenshot-import.md#req-refinery-021--versekit-link-in-the-create-pages-import-bar). |
| Do API and test inventories match their sources? | Compared Exchange operations and scopes with the route registry and OpenAPI contract. Checked the JSON examples in the resource guides. Reconciled all 177 E2E test classes with the use cases, role reference and test harnesses. |
| Is the information still operational? | Distinguished historical measurements and completed cutovers from ongoing procedures. Compared the monitoring handbook with 272 distinct alert names and checked the generated Quadlet files against their inputs. Release notes and historical decisions are evidence of their own revision. |

The generated backend OpenAPI documents matched the committed contracts. The ingest contract tests
passed against the previous release, v1.27.4. The eight tracked release SBOMs matched the files in
that tag, and the JSON and XML component inventories agreed for each module.

**Terms of use.** The owner approved aligning the terms with the existing Exchange permissions.
The 2026-12-01 wording distinguishes aggregate unit totals from named details and free text that a
member and an approved client may access under specific permissions. It also describes which changes
can be undone, identifies the web interface and installed web app, and reflects the existing
members-only admission rule. Members must accept this version after deployment. See the
[security requirement](../specs/security-and-access.md#req-sec-027--approved-client-software-is-a-contractual-obligation-not-only-a-gate)
and [VerseKit's approved capabilities](../legal/approved-clients.md).
The [recipient register](../privacy/processors.md), [processing record](../privacy/processing-activities.md#a11--connected-applications-the-exchange-api)
and the personal-data export now identify shared data that approved clients can receive.
The final consent and document checks passed across backend (71 tests), frontend (70) and ingest
(26), including both languages, exact-version acceptance and refusal of a connected application's
request until the member has accepted the current terms.

These checks establish document structure and specific behaviour against the checked-out
sources. They do not certify every requirement as implemented, the state of a running host,
the outcome of a restore or the availability of every external website.

## Implementation of the five proposals — 2026-12-02

| Proposal | Result | Verification |
| --- | --- | --- |
| Remove Markdown table padding | The whitespace-only pass saved 678,115 bytes across the ADR index, spec registry and [role matrix](../../ROLES_AND_PERMISSIONS.md). | The Markdown renderer produced identical HTML for each file before the registry text was shortened. |
| Shorten the registries | The [ADR index](../adr/README.md) went from 991,102 to 85,175 bytes. It lists 432 decisions with status, successor and amendment links. The [spec registry](../specs/INDEX.md) went from 144,449 to 18,240 bytes and groups its 90 sources by topic, owner and status. Criteria and rationale live with the corresponding decisions and requirements. | The ADR numbering and registry gates pass. All 15 superseded decisions retain their successors. The registry retains the requirement renumberings and reserved ID. The Orders Exchange epic is recorded as completed. |
| Generate test and alert inventories | The [E2E index](../e2e-test/README.md) derives from 54 use cases, the role reference and the diagnostic harness list. The [alert inventory](../../monitoring/alerts.md) derives from the Prometheus and Loki rules. [Recovery notes](../../monitoring/incident-response.md) remain editable by operators. | All 177 E2E classes have one assignment. All 279 alert rules have an entry, including eight streams sharing one alert name. The repository checks both inventories for drift. |
| Shorten recurring operations | The [deployment guide](../deployment.md) keeps the active procedures, validation and rollback. Its [TLS and network archive](../archive/deployment-tls-network-cutovers.md) holds the one-time cutovers. [Dependency pins](../dependency-pins.md) links to the version owners and keeps pin reasons and removal conditions. | The deployment guide declined from 3,123 to 2,444 lines and the pin register from 157 to 91. Historical cutovers remain reachable from the active guide. |
| Consolidate member instructions | The [member wiki](https://github.com/krt-profit/basetool/wiki) centralises 29 order, stock and bank permission entries, 61 notification triggers and first-time approval. Feature pages retain the steps and role-specific exceptions. | The eight affected pages use 1,406 fewer words. All 631 internal wiki links resolve, including 248 section links. |

The five selected member-role checks passed on the seeded test stack with no skips. Four Chromium
tests exercised orders and bank workflows. The fifth used the authenticated stock API. Across the
project, 2,309 local references in or pointing to the consolidated central documents resolved.

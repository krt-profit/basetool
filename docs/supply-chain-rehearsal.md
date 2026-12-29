# Supply chain rehearsal record

## 2026-12-29 · Synthetic tabletop and clean host installation

The [incident runbook](supply-chain-response.md) was exercised by walking through one maintainer's
decisions with invented release `1.2.3` and running three selected scenarios from
[`deploy.test.sh`](../scripts/deploy.test.sh). This exercise used local disposable Linux fixtures
with empty release state, unit directory and provider tree on a simulated provisioned host.
The real `deploy.sh` ran against simulated registry, signature, container and service commands.
All approvals, escalations and publication decisions below were simulated.

| Event | Decision and evidence preserved | Technical observation |
| --- | --- | --- |
| Registry stops resolving a required image | Hold publication, retain the previous digests and record the failing lookup. Require provider recovery and fresh verification. | The candidate referenced an unavailable Keycloak image. Installation stopped before pinning the backend. A separate interrupted pull put the previous config and pin back and reported failure. |
| An input has changed under the same version | Keep both hashes, quarantine consumers and reject a lock update. Compare a clean copy with the retained manifest. | Changing the synthetic deployment script made the host manifest check refuse installation. Restoring the original bytes cleared this discrepancy. |
| The signing identity changes | Suspend the writer, keep the claimed identity and workflow revision, review access and require an independently trusted signer. | The signature stub rejected the unexpected identity. No release was recorded. |
| Release evidence is missing | Flag the missing subject, preserve the other records and refuse promotion. Require a verified archive or a fresh candidate. | Removing the ingest image's source revision stopped installation. This exercises the host's revision check. The release archive itself is checked separately. |

In each refusal the scenario checked the nonzero exit, reported reason, absent release record,
absent backend, frontend, ingest and Keycloak pins, and untouched services. With the reviewed
synthetic inputs restored, the installation used the explicit version, invoked verification for
all six expected digests, installed the database and application units, pinned the backend and
Keycloak, staged the provider JAR and recorded the complete digest set. The deployment hold
stayed in place for data recovery. A separate installation also exercised the five-digest format.

**Decision.** The simulated candidate reached stopped installation. Keep publication on hold in this
scenario until policy, provenance, restore and health evidence are available. No real access, setting,
release, timer, service or host changed.

### Gaps and next checks

| Gap | Owner and exit condition |
| --- | --- |
| Simulated signature and registry responses cannot establish live identity, alert delivery or package origin. | Repository owner checks policy drift and alert recovery under [#4583](https://github.com/krt-profit/basetool/issues/4583) and [#4584](https://github.com/krt-profit/basetool/issues/4584) before relying on those monitors. |
| A source label alone cannot prove offline recovery of all release evidence. | Release owner independently restores a retained release and verifies its evidence offline under [#4585](https://github.com/krt-profit/basetool/issues/4585). |
| The fixture starts after OS provisioning and stops before restoring databases or starting services. | Operator verifies the [restore drill](backup.md) and rehearses provisioning, restore, rotations and health on an isolated replacement before production use. Real host actions need separate authorisation. |

The repository owner repeats the tabletop and installation **by 2027-03-29**, or earlier after
a relevant change. Log what failed, what was exercised and the next date even when all checks pass.

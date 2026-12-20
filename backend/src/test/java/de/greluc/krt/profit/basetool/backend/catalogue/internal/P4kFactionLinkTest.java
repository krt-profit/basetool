/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * A faction reputation links to the one UEX faction of its name; several or none go to review, and
 * a manual link survives every APPLY (REQ-P4K-110). The fixture's faction reputations are the
 * Bounty Hunters Guild, the United Wayfarers Club and the Civilian Defense Force.
 */
@SpringBootTest
@Transactional
class P4kFactionLinkTest {

  private static final UUID GUILD = UUID.fromString("6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97");
  private static final UUID DEFENSE_FORCE = UUID.fromString("c618bb17-61cb-462c-8b51-8d4dfcb527de");
  private static final String DEFENSE_FORCE_NAME = "Civilian Defense Force";

  /** UEX ids far above the live ones, so a test row never meets a synced faction. */
  private static final AtomicInteger UEX_IDS = new AtomicInteger(990_000);

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private FactionRepository uexFactionRepository;
  @Autowired private FactionReputationRepository reputationRepository;
  @Autowired private FactionLinkAdminService adminService;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private AuditService auditService;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void aReputationWhoseNameMatchesOneUexFaction_isLinked() {
    Faction defenseForce = uexFaction(DEFENSE_FORCE_NAME);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    FactionReputation reputation = reputation(DEFENSE_FORCE);
    assertThat(reputation.getUexFactionId()).isEqualTo(defenseForce.getId());
    assertThat(reputation.isUexFactionLinkManual()).isFalse();
    assertThat(openCase(DEFENSE_FORCE, P4kReviewReason.FACTION_LINK_NOT_FOUND)).isFalse();
  }

  @Test
  void twoUexFactionsOfTheName_openAnAmbiguousCase_andLinkNothing() {
    uexFaction(DEFENSE_FORCE_NAME);
    uexFaction("Civilian-Defense Force");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(reputation(DEFENSE_FORCE).getUexFactionId()).isNull();
    assertThat(openCase(DEFENSE_FORCE, P4kReviewReason.FACTION_LINK_AMBIGUOUS)).isTrue();
  }

  @Test
  void noMatchWhileAUexFactionIsFree_opensANotFoundCase() {
    uexFaction("Krt Unlinked Syndicate");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(reputation(GUILD).getUexFactionId()).isNull();
    assertThat(openCase(GUILD, P4kReviewReason.FACTION_LINK_NOT_FOUND)).isTrue();
  }

  @Test
  void noMatchWhileEveryUexFactionIsLinked_opensNoCase() {
    uexFactionRepository.deleteAllInBatch();
    uexFaction(DEFENSE_FORCE_NAME);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(openCase(GUILD, P4kReviewReason.FACTION_LINK_NOT_FOUND)).isFalse();
  }

  @Test
  void aCaseALaterRunNoLongerFinds_isClosedAsResolved() {
    uexFaction("Krt Unlinked Syndicate");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(openCase(GUILD, P4kReviewReason.FACTION_LINK_NOT_FOUND)).isTrue();
    uexFaction("Bounty Hunters Guild");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(resolution(GUILD, P4kReviewReason.FACTION_LINK_NOT_FOUND))
        .isEqualTo(P4kReviewResolution.RESOLVED);
    assertThat(reputation(GUILD).getUexFactionId()).isNotNull();
  }

  @Test
  void aManualLink_survivesTheNextApply_andIsAudited() {
    Faction defenseForce = uexFaction(DEFENSE_FORCE_NAME);
    Faction other = uexFaction("Krt Unlinked Syndicate");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    UUID id = reputation(DEFENSE_FORCE).getId();
    adminService.changeLink(id, StarmapLinkAction.SET, other.getId(), defenseForce.getId(), false);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    FactionReputation reputation = reputation(DEFENSE_FORCE);
    assertThat(reputation.getUexFactionId()).isEqualTo(other.getId());
    assertThat(reputation.isUexFactionLinkManual()).isTrue();
    assertThat(
            auditService
                .getEvents(
                    AuditDomain.CATALOGUE,
                    null,
                    null,
                    null,
                    CatalogueAuditEventType.CATALOGUE_FACTION_LINK_SET,
                    null,
                    PageRequest.of(0, 50))
                .getContent())
        .filteredOn(e -> id.equals(e.subjectId()))
        .singleElement()
        .satisfies(e -> assertThat(e.details()).contains(other.getId().toString()));
  }

  @Test
  void aManualClear_survivesTheNextApply() {
    Faction defenseForce = uexFaction(DEFENSE_FORCE_NAME);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    UUID id = reputation(DEFENSE_FORCE).getId();
    adminService.changeLink(id, StarmapLinkAction.CLEAR, null, defenseForce.getId(), false);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(reputation(DEFENSE_FORCE).getUexFactionId()).isNull();
    assertThat(reputation(DEFENSE_FORCE).isUexFactionLinkManual()).isTrue();
  }

  @Test
  void aReleasedLink_isDecidedByTheNextApply_andAStaleEchoIsAConflict() {
    Faction defenseForce = uexFaction(DEFENSE_FORCE_NAME);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    UUID id = reputation(DEFENSE_FORCE).getId();
    adminService.changeLink(id, StarmapLinkAction.CLEAR, null, defenseForce.getId(), false);

    assertThatThrownBy(() ->
            adminService.changeLink(
                id, StarmapLinkAction.RELEASE, null, defenseForce.getId(), true))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    adminService.changeLink(id, StarmapLinkAction.RELEASE, null, null, true);
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(reputation(DEFENSE_FORCE).getUexFactionId()).isEqualTo(defenseForce.getId());
    assertThat(reputation(DEFENSE_FORCE).isUexFactionLinkManual()).isFalse();
  }

  @Test
  void aPreview_reportsTheLinkTheApplyWrites_andWritesNothing() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    uexFaction(DEFENSE_FORCE_NAME);

    List<P4kImportChange> previewed =
        runs.previewWithReport(P4kTestCatalogues.fixtureBytes()).changes();

    assertThat(reputation(DEFENSE_FORCE).getUexFactionId()).isNull();
    List<P4kImportChange> applied =
        P4kImportRuns.report(
            changeRepository, runs.apply(P4kTestCatalogues.fixtureBytes(), false).runId());
    assertThat(P4kImportRuns.lines(applied, P4kKind.FACTION_REPUTATION))
        .contains("CHANGED FactionReputation_CDF uex_faction_id")
        .containsExactlyInAnyOrderElementsOf(
            P4kImportRuns.lines(previewed, P4kKind.FACTION_REPUTATION));
  }

  /**
   * Stores a UEX faction.
   *
   * @param name its UEX name
   * @return the faction
   */
  private @NotNull Faction uexFaction(@NotNull String name) {
    Faction faction = new Faction();
    faction.setIdFaction(UEX_IDS.incrementAndGet());
    faction.setName(name);
    return uexFactionRepository.saveAndFlush(faction);
  }

  /**
   * Reads a faction reputation as stored.
   *
   * @param guid its P4K GUID
   * @return the faction reputation
   */
  private @NotNull FactionReputation reputation(@NotNull UUID guid) {
    entityManager.flush();
    entityManager.clear();
    return reputationRepository.findAll().stream()
        .filter(row -> guid.equals(row.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Whether a faction reputation has an open case of a reason.
   *
   * @param guid the faction reputation's GUID
   * @param reason the reason
   * @return {@code true} when the case exists and is open
   */
  private boolean openCase(@NotNull UUID guid, @NotNull P4kReviewReason reason) {
    return caseRepository
        .findByKindAndGuidAndReason(P4kKind.FACTION_REPUTATION, guid, reason)
        .filter(c -> c.getStatus() == P4kReviewStatus.OPEN)
        .isPresent();
  }

  /**
   * Reads the resolution of a faction reputation's case of a reason.
   *
   * @param guid the faction reputation's GUID
   * @param reason the reason
   * @return the resolution, or {@code null} while the case is open
   */
  private @Nullable P4kReviewResolution resolution(
      @NotNull UUID guid, @NotNull P4kReviewReason reason) {
    return caseRepository
        .findByKindAndGuidAndReason(P4kKind.FACTION_REPUTATION, guid, reason)
        .orElseThrow()
        .getResolution();
  }
}

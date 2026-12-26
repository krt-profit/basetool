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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The stats, fire modes and facts of an item share the mass guard of the value tables, in a preview
 * like in an APPLY (REQ-P4K-012), and what stays without the export's confirmation loses its
 * attestation (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kItemValueGuardImportTest {

  /** The fixture's SMG with two fire modes. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  private static final String DURABILITY = "configurations.durability";
  private static final String SHIELD_GENERATORS = "configurations.shieldGenerators";
  private static final String COMBAT_BASES = "projections.weaponCombatBases";
  private static final String OWNER = "ownerGuid";
  private static final String HELD = P4kSweepOutcome.SKIPPED_MASS_GUARD.name();

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemStatRepository statRepository;
  @Autowired private GameItemWeaponModeRepository modeRepository;
  @Autowired private GameItemFactValueRepository factRepository;
  @Autowired private AuditService auditService;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void aStatPastTheMassGuard_stays_isReported_andLosesItsAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(origin(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH)).isNotNull();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, DURABILITY, OWNER, P4kTestCatalogues.SHIELD.toString());

    assertHeld(root, "itemStats", "1");

    assertThat(stat(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH).getBaseValue())
        .isEqualTo(210.0);
    assertThat(origin(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH)).isNull();
    assertThat(origin(shield, BlueprintStatProperty.SHIELD_MAX_HEALTH)).isNotNull();
  }

  @Test
  void theOverride_removesTheStat_andIsAudited() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(root, DURABILITY, OWNER, P4kTestCatalogues.SHIELD.toString());

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false, true).runId();

    assertThat(stats(shield))
        .extracting(GameItemStat::getProperty)
        .doesNotContain(BlueprintStatProperty.HEALTH_MAX_HEALTH);
    assertThat(overrides(runId))
        .singleElement()
        .asString()
        .startsWith("kind=ITEM dataset=itemStats count=1 ");
  }

  @Test
  void fireModesPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    for (JsonNode row : P4kReducedRecords.rows(root, COMBAT_BASES)) {
      ((ObjectNode) row).put(OWNER, UUID.randomUUID().toString());
    }

    assertHeld(root, "weaponModes", "2");

    assertThat(modeRepository.findByGameItemIdOrderByPosition(smg.getId()))
        .hasSize(2)
        .extracting(GameItemWeaponMode::getP4kValueOrigin)
        .containsOnlyNulls();
  }

  @Test
  void theFireModesOfAStampedWeapon_doNotKeepTheHold() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    for (JsonNode row : P4kReducedRecords.rows(root, COMBAT_BASES)) {
      ((ObjectNode) row).put(OWNER, UUID.randomUUID().toString());
    }
    runs.apply(P4kTestCatalogues.bytes(root), false);
    gameItemRepository.findById(smg.getId()).orElseThrow().setP4kDeletedAt(Instant.EPOCH);
    ObjectNode later = P4kTestCatalogues.tree();
    P4kReducedRecords.unlistItem(later, SMG);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(later), false).runId();

    assertThat(
            P4kImportRuns.skippedSweeps(
                P4kImportRuns.report(changeRepository, runId), P4kKind.ITEM, "weaponModes"))
        .isEmpty();
    assertThat(modeRepository.findByGameItemIdOrderByPosition(smg.getId())).hasSize(2);
  }

  @Test
  void theFireModesOfAStampedWeaponTheExportDoesNotList_loseTheirAttestation() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(modes(smg)).extracting(GameItemWeaponMode::getP4kValueOrigin).doesNotContainNull();
    stamp(smg);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.unlistItem(root, SMG);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(modes(smg))
        .hasSize(2)
        .extracting(GameItemWeaponMode::getP4kValueOrigin)
        .containsOnlyNulls();
    assertThat(attestations(smg)).isNotEqualTo(P4kValueOrigins.NONE);
  }

  @Test
  void aStampedWeaponListedAgainButHeldForReview_takesTheModesTheExportStates() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final List<Integer> before = modes(smg).stream().map(GameItemWeaponMode::getModeIndex).toList();
    final List<Double> statsBefore = stats(smg).stream().map(GameItemStat::getBaseValue).toList();
    assertThat(stats(smg)).extracting(GameItemStat::getP4kValueOrigin).doesNotContainNull();
    stamp(smg);
    gameItemRepository
        .findById(smg.getId())
        .orElseThrow()
        .setSourceSystems(GameItemSourceSystem.P4K);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.item(root, SMG).put("playability", "mission");
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> preview = runs.previewWithReport(catalogue).changes();
    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(modes(smg)).extracting(GameItemWeaponMode::getModeIndex).isEqualTo(before);
    assertThat(modes(smg)).extracting(GameItemWeaponMode::getP4kValueOrigin).doesNotContainNull();
    assertThat(stats(smg))
        .isNotEmpty()
        .extracting(GameItemStat::getP4kValueOrigin)
        .containsOnlyNulls();
    assertThat(stats(smg))
        .extracting(GameItemStat::getBaseValue)
        .containsExactlyInAnyOrderElementsOf(statsBefore);
    assertThat(gameItemRepository.findById(smg.getId()).orElseThrow().getP4kDeletedAt())
        .isEqualTo(Instant.EPOCH);
    List<P4kImportChange> applied = P4kImportRuns.report(changeRepository, runId);
    assertThat(applied)
        .filteredOn(change -> SMG.equals(change.getGuid()))
        .extracting(P4kImportChange::getFieldName)
        .contains(P4kReviewReason.SEEDED_NOT_CREATABLE.name());
    assertThat(P4kImportRuns.lines(applied, P4kKind.ITEM))
        .isEqualTo(P4kImportRuns.lines(preview, P4kKind.ITEM));
  }

  @Test
  void aStampedItemListedAgainButHeldForReview_keepsItsStatsAndFacts_withoutTheirAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final List<Double> statsBefore =
        stats(shield).stream().map(GameItemStat::getBaseValue).toList();
    final List<GameItemFact> factsBefore =
        facts(shield).stream().map(GameItemFactValue::getFact).toList();
    stamp(shield);
    gameItemRepository
        .findById(shield.getId())
        .orElseThrow()
        .setSourceSystems(GameItemSourceSystem.P4K);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.item(root, P4kTestCatalogues.SHIELD).put("playability", "mission");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stats(shield))
        .extracting(GameItemStat::getBaseValue)
        .containsExactlyInAnyOrderElementsOf(statsBefore);
    assertThat(stats(shield)).extracting(GameItemStat::getP4kValueOrigin).containsOnlyNulls();
    assertThat(facts(shield))
        .extracting(GameItemFactValue::getFact)
        .containsExactlyInAnyOrderElementsOf(factsBefore);
    assertThat(facts(shield)).extracting(GameItemFactValue::getP4kValueOrigin).containsOnlyNulls();
  }

  @Test
  void factsPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<GameItemFact> before = shieldFacts(shield);
    assertThat(before).isNotEmpty();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(root, SHIELD_GENERATORS, OWNER, P4kTestCatalogues.SHIELD.toString())
        .put(OWNER, UUID.randomUUID().toString());

    assertHeld(root, "itemFacts", String.valueOf(before.size()));

    assertThat(shieldFacts(shield)).containsExactlyInAnyOrderElementsOf(before);
    assertThat(facts(shield))
        .filteredOn(fact -> before.contains(fact.getFact()))
        .extracting(GameItemFactValue::getP4kValueOrigin)
        .containsOnlyNulls();
  }

  @Test
  void aStatTheExportCannotRead_losesItsAttestation_untilAnExportConfirmsIt() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final P4kValueOrigin attested = origin(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(root, DURABILITY, OWNER, P4kTestCatalogues.SHIELD.toString())
        .set("health", P4kCells.withState("unreadable"));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stat(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH).getBaseValue())
        .isEqualTo(210.0);
    assertThat(origin(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH)).isNull();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(origin(shield, BlueprintStatProperty.HEALTH_MAX_HEALTH)).isEqualTo(attested);
  }

  @Test
  void anItemTheExportDoesNotList_keepsItsStatsModesAndFacts_withoutAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.unlistItem(root, P4kTestCatalogues.SHIELD);
    P4kReducedRecords.unlistItem(root, SMG);
    P4kReducedRecords.partial(root, P4kReducedRecords.ITEMS);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stats(shield))
        .isNotEmpty()
        .extracting(GameItemStat::getP4kValueOrigin)
        .containsOnlyNulls();
    assertThat(facts(shield))
        .isNotEmpty()
        .extracting(GameItemFactValue::getP4kValueOrigin)
        .containsOnlyNulls();
    assertThat(modeRepository.findByGameItemIdOrderByPosition(smg.getId()))
        .hasSize(2)
        .extracting(GameItemWeaponMode::getP4kValueOrigin)
        .containsOnlyNulls();
  }

  /**
   * Previews and applies a catalogue and checks that both report the rows the guard keeps.
   *
   * @param root the catalogue tree
   * @param table the table's name in the report
   * @param toRemove the rows the guard keeps
   */
  private void assertHeld(
      @NotNull ObjectNode root, @NotNull String table, @NotNull String toRemove) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<Tuple> preview =
        P4kImportRuns.skippedSweeps(
            runs.previewWithReport(catalogue).changes(), P4kKind.ITEM, table);
    UUID runId = runs.apply(catalogue, false).runId();
    entityManager.flush();
    entityManager.clear();

    assertThat(preview).containsExactly(tuple(HELD, toRemove));
    assertThat(
            P4kImportRuns.skippedSweeps(
                P4kImportRuns.report(changeRepository, runId), P4kKind.ITEM, table))
        .isEqualTo(preview);
  }

  @NotNull
  private List<String> overrides(@NotNull UUID runId) {
    return auditService
        .getEvents(
            AuditDomain.CATALOGUE,
            null,
            null,
            null,
            CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN,
            null,
            PageRequest.of(0, 50))
        .getContent()
        .stream()
        .filter(event -> runId.equals(event.subjectId()))
        .map(AuditEventDto::details)
        .toList();
  }

  private void stamp(@NotNull GameItem item) {
    gameItemRepository.findById(item.getId()).orElseThrow().setP4kDeletedAt(Instant.EPOCH);
  }

  @NotNull
  private P4kValueOrigins attestations(@NotNull GameItem item) {
    return gameItemRepository.findById(item.getId()).orElseThrow().getP4kValueOrigins();
  }

  @NotNull
  private List<GameItemWeaponMode> modes(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return modeRepository.findByGameItemIdOrderByPosition(item.getId());
  }

  @NotNull
  private List<GameItemStat> stats(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return statRepository.findByGameItemId(item.getId());
  }

  @NotNull
  private GameItemStat stat(@NotNull GameItem item, @NotNull BlueprintStatProperty property) {
    return stats(item).stream()
        .filter(stat -> stat.getProperty() == property)
        .findFirst()
        .orElseThrow();
  }

  private P4kValueOrigin origin(@NotNull GameItem item, @NotNull BlueprintStatProperty property) {
    return stat(item, property).getP4kValueOrigin();
  }

  @NotNull
  private List<GameItemFactValue> facts(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return factRepository.findByGameItemIdIn(List.of(item.getId()));
  }

  @NotNull
  private List<GameItemFact> shieldFacts(@NotNull GameItem item) {
    return facts(item).stream()
        .map(GameItemFactValue::getFact)
        .filter(fact -> fact.getGroup() == GameItemFactGroup.SHIELD)
        .toList();
  }

  @NotNull
  private GameItem item(@NotNull UUID guid, @NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }
}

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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGrid;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemCargoGridRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFlightControllerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMissileRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControlRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemResourceOutputRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSignatureRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDraw;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemUnstatedDrawRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the values a ship loadout adds up, one row per item and table, and follows
 * the catalogue while it lists every item's component (REQ-P4K-119).
 */
@SpringBootTest
@Transactional
class P4kLoadoutValueImportTest {

  /** A {@code player} laser cannon of the reduced fixture. */
  private static final UUID CANNON = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A {@code player} salvage head of the reduced fixture. */
  private static final UUID SALVAGE_HEAD = UUID.fromString("f8aabcb1-83b9-4b08-8846-acc77082cd4d");

  /** The dataset that states what a bomb deals. */
  private static final String BOMBS = "configurations.bombs";

  /** The dataset that states whether the pilot fires a turret. */
  private static final String TURRETS = "configurations.turretHealth";

  /** The table of the draws without an amount. */
  private static final String DRAW_TABLE = "game_item_unstated_draw";

  /** The dataset that states what a component draws and generates. */
  private static final String RESOURCES = "configurations.resourceComponents";

  @Autowired private AuditService auditService;
  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemCargoGridRepository cargoGrids;
  @Autowired private GameItemMissileRepository missiles;
  @Autowired private GameItemResourceOutputRepository outputs;
  @Autowired private GameItemSignatureRepository signatures;
  @Autowired private GameItemPilotControlRepository pilotControls;
  @Autowired private GameItemUnstatedDrawRepository unstatedDraws;
  @Autowired private GameItemFlightControllerRepository controllers;
  @Autowired private P4kLoadoutValueReconciler reconciler;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesACargoGridsCapacityAndFlag_withTheirOrigin() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(root, CANNON, P4kCells.number(46), P4kCells.cell("false"));

    apply(root);

    GameItemCargoGrid stored = cargoGrid(CANNON);
    assertThat(stored.getValues()).isEqualTo(new CargoGridValues(46.0, false, null));
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anApply_storesAMissilesExplosion_andWhatAComponentGeneratesAndEmits() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, "configurations.explosives").add(P4kValueRows.missile(CANNON));
    P4kReducedRecords.rows(root, "configurations.resourceComponents")
        .add(P4kValueRows.generator(SALVAGE_HEAD));

    apply(root);

    assertThat(missiles.findById(itemId(CANNON)).orElseThrow().getValues())
        .isEqualTo(
            new MissileValues(new DamageByType(100.0, 0.0, null, null, null, null), 2.0, 3.5));
    assertThat(outputs.findById(itemId(SALVAGE_HEAD)).orElseThrow().getValues())
        .isEqualTo(new ResourceOutputValues(20.0, ResourceFlowUnit.POWER_SEGMENT, null, null));
    assertThat(signatures.findById(itemId(SALVAGE_HEAD)).orElseThrow().getValues())
        .isEqualTo(new SignatureValues(700.0, 700.0, null, null));
  }

  @Test
  void anApply_storesABombsExplosion_likeAMissiles() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, BOMBS).add(P4kValueRows.bomb(CANNON, P4kCells.number(900)));

    apply(root);

    GameItemMissile stored = missiles.findById(itemId(CANNON)).orElseThrow();
    assertThat(stored.getValues())
        .isEqualTo(new MissileValues(new DamageByType(900.0, 0.0, 0.0, 0.0, 0.0, 0.0), 2.0, 3.5));
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aBombDamageTheCatalogueCannotRead_isReported_inAPreviewToo_andKeepsTheStoredRow() {
    apply(withBomb(P4kCells.number(900)));
    byte[] unread = P4kTestCatalogues.bytes(withBomb(P4kCells.UNREADABLE));

    List<P4kImportChange> preview = runs.previewWithReport(unread).changes();
    UUID runId = runs.apply(unread, true).runId();

    String field = "missiles.configuration.value.explosionParams.damage.value.physical";
    for (List<P4kImportChange> report :
        List.of(preview, P4kImportRuns.report(changeRepository, runId))) {
      assertThat(report)
          .filteredOn(change -> field.equals(change.getFieldName()))
          .singleElement()
          .satisfies(change -> {
            assertThat(change.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
            assertThat(change.getGuid()).isEqualTo(CANNON);
          });
    }
    GameItemMissile kept = missiles.findById(itemId(CANNON)).orElseThrow();
    assertThat(kept.getValues().damage().physical()).isEqualTo(900.0);
    assertThat(kept.getP4kValueOrigin()).isNull();
  }

  @Test
  void aCatalogueWithoutTheBombs_removesNoMissileAndNoBomb() {
    ObjectNode first = withBomb(P4kCells.number(900));
    P4kReducedRecords.rows(first, "configurations.explosives")
        .add(P4kValueRows.missile(SALVAGE_HEAD));
    apply(first);
    ObjectNode older = P4kTestCatalogues.reducedTree();
    ((ObjectNode) older.path("catalog").path("configurations")).remove("bombs");

    applyOverridingTheMassGuard(older);

    assertThat(missiles.findById(itemId(CANNON))).isPresent();
    assertThat(missiles.findById(itemId(SALVAGE_HEAD))).isPresent();
  }

  @NotNull
  private static ObjectNode withBomb(@NotNull String physical) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, BOMBS).add(P4kValueRows.bomb(CANNON, physical));
    return root;
  }

  @Test
  void anApply_storesThatAnItemDrawsPowerWithoutAStatedAmount() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, RESOURCES).add(P4kValueRows.idleConsumer(CANNON));

    apply(root);

    assertThat(unstatedDraws.findById(itemId(CANNON)).orElseThrow().getValues())
        .isEqualTo(new UnstatedDrawValues(true, false));
    assertThat(unstatedDraws.findById(itemId(SALVAGE_HEAD)).orElseThrow().getValues())
        .isEqualTo(new UnstatedDrawValues(false, false));
  }

  @ParameterizedTest
  @CsvSource({
    "states, states",
    "kind, states.deltas.kind",
    "resource, states.deltas.consumption.resource"
  })
  void anItemWhoseFirstDrawsCannotBeTold_mayDrawBoth_unattested_andTheRunSaysSo(
      @NotNull String unreadable, @NotNull String path) {
    ObjectNode root = withoutReadableDraw(unreadable);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();
    entityManager.clear();

    assertDraw(new UnstatedDrawValues(true, true), null);
    assertUnreadDraw(runId, path);
    List<String> written = rowVersions().get(DRAW_TABLE);

    apply(root);

    assertThat(rowVersions().get(DRAW_TABLE)).isEqualTo(written);
  }

  @ParameterizedTest
  @CsvSource({
    "states, states",
    "kind, states.deltas.kind",
    "resource, states.deltas.consumption.resource",
    "amount, states.deltas.consumption.resourceAmountPerSecond.units"
  })
  void anUnreadableDraw_keepsWhatIsStored_unattested_untilTheCatalogueTellsItAgain(
      @NotNull String unreadable, @NotNull String path) {
    ObjectNode readable = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(readable, RESOURCES).add(onlineConsumer());
    apply(readable);
    entityManager.clear();
    assertDraw(new UnstatedDrawValues(false, false), P4kValueOrigin.UNENCRYPTED);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(withoutReadableDraw(unreadable)), true).runId();
    entityManager.clear();

    assertDraw(new UnstatedDrawValues(false, false), null);
    assertUnreadDraw(runId, path);

    apply(readable);
    entityManager.clear();

    assertDraw(new UnstatedDrawValues(false, false), P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aHoldOfTheDraws_endsWithARunThatJudgesEveryStoredRow_andStaysWithOneThatDoesNot() {
    apply(withoutTheCannonsDraw());
    ObjectNode shrunken = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(shrunken, RESOURCES)
        .removeAll()
        .add(P4kValueRows.idleConsumer(new UUID(0, 1)));
    ObjectNode unread = withoutTheCannonsDraw();
    P4kReducedRecords.row(unread, RESOURCES, "ownerGuid", SALVAGE_HEAD.toString()).put("states", 5);

    assertThat(runs.apply(P4kTestCatalogues.bytes(shrunken), true).sweeps())
        .filteredOn(sweep -> P4kCatalogue.UNSTATED_DRAW.equals(sweep.dataset()))
        .extracting(P4kImportResultDto.Sweep::outcome)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(heldTables(unread)).contains(P4kCatalogue.UNSTATED_DRAW);
    assertThat(unstatedDraws.findById(itemId(CANNON))).isEmpty();

    assertThat(heldTables(withoutReadableDraw("states")))
        .doesNotContain(P4kCatalogue.UNSTATED_DRAW);
    assertDraw(new UnstatedDrawValues(true, true), null);
  }

  /** The catalogue without the component of the cannon, which then has no row. */
  private static @NotNull ObjectNode withoutTheCannonsDraw() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, RESOURCES)
        .removeIf(row -> CANNON.toString().equals(row.at("/ownerGuid/value").asString()));
    return root;
  }

  private @NotNull List<String> heldTables(@NotNull ObjectNode root) {
    return runs.apply(P4kTestCatalogues.bytes(root), true).standingHolds().stream()
        .map(P4kImportResultDto.Hold::dataset)
        .toList();
  }

  private void assertDraw(@NotNull UnstatedDrawValues values, @Nullable P4kValueOrigin origin) {
    GameItemUnstatedDraw stored = unstatedDraws.findById(itemId(CANNON)).orElseThrow();
    assertThat(stored.getValues()).isEqualTo(values);
    assertThat(stored.getP4kValueOrigin()).isEqualTo(origin);
  }

  private void assertUnreadDraw(@NotNull UUID runId, @NotNull String path) {
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> ("unstatedDraw." + path).equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
          assertThat(change.getGuid()).isEqualTo(CANNON);
        });
  }

  /** The cannon with a component that states what it draws while online. */
  @NotNull
  private static ObjectNode onlineConsumer() {
    ObjectNode component = P4kValueRows.idleConsumer(CANNON);
    ((ObjectNode) component.at("/states/value/0/name")).put("value", "Online");
    return component;
  }

  /**
   * Breaks the draw of the cannon.
   *
   * @param part what cannot be read
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withoutReadableDraw(@NotNull String part) {
    ObjectNode component = onlineConsumer();
    ObjectNode delta = (ObjectNode) component.at("/states/value/0/deltas/value/0");
    switch (part) {
      case "states" -> component.put("states", 5);
      case "kind" -> delta.put("kind", "drain");
      case "resource" ->
          ((ObjectNode) delta.at("/consumption/value/resource")).put("value", "Plasma");
      case "amount" ->
          ((ObjectNode) delta.at("/consumption/value/resourceAmountPerSecond/value"))
              .put("units", "much");
      default -> throw new IllegalArgumentException(part);
    }
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, RESOURCES).add(component);
    return root;
  }

  @Test
  void anApply_storesTheLimitsOfAFlightController() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, "configurations.ifcs").add(P4kValueRows.controller(CANNON));

    apply(root);

    assertThat(controllers.findById(itemId(CANNON)).orElseThrow().getValues())
        .isEqualTo(new FlightValues(212.0, 1200.0, 450.0, 240.0, 38.0, 110.0, 32.0));
  }

  @Test
  void anApply_storesWhetherThePilotFiresATurret_andNoRowForOneThatDoesNotSay() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ArrayNode turrets = P4kReducedRecords.rows(root, "configurations.turretHealth");
    turrets.add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    turrets.add(P4kValueRows.turret(SALVAGE_HEAD, P4kCells.ABSENT));

    apply(root);

    assertThat(pilotControls.findById(itemId(CANNON)).orElseThrow().getValues())
        .isEqualTo(new PilotControlValues(false));
    assertThat(pilotControls.findById(itemId(SALVAGE_HEAD))).isEmpty();
  }

  @Test
  void theFixturesPowerPlantAndCooler_generateWhatTheirBlueprintStatsState() {
    apply(P4kTestCatalogues.reducedTree());

    assertThat(outputs.findAll())
        .isNotEmpty()
        .allSatisfy(row ->
            assertThat(row.getValues().powerUnit() == null)
                .isNotEqualTo(row.getValues().coolantUnit() == null));
  }

  @Test
  void aSecondApply_updatesAChangedValue_andDropsTheRowOfAnItemWithoutTheComponent() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    P4kValueRows.grid(first, SALVAGE_HEAD, P4kCells.number(8), P4kCells.cell("true"));
    apply(first);
    assertThat(cargoGrid(SALVAGE_HEAD).getValues().containerScu()).isNull();
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.number(0), P4kCells.cell("false"));

    applyOverridingTheMassGuard(second);

    assertThat(cargoGrid(CANNON).getValues().capacityScu()).isZero();
    assertThat(cargoGrid(SALVAGE_HEAD)).isNull();
  }

  @Test
  void anUnreadableValue_isReported_andKeepsTheStoredRow_withoutAttestation() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    apply(first);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.UNREADABLE, P4kCells.ABSENT);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> "cargoGrids.capacity.scu".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getKind()).isEqualTo(P4kKind.ITEM);
          assertThat(change.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
          assertThat(change.getGuid()).isEqualTo(CANNON);
        });
    assertThat(cargoGrid(CANNON).getValues().capacityScu()).isEqualTo(46.0);
    assertThat(cargoGrid(CANNON).getP4kValueOrigin()).isNull();

    apply(first);

    assertThat(cargoGrid(CANNON).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aFacilityWithAnUnreadableKind_isReported_andKeepsTheStoredGrid() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    apply(first);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    gridRow(second).put("kind", 5);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> CANNON.equals(change.getGuid()))
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .contains(tuple("cargoGrids.kind", "unreadable"));
    assertThat(cargoGrid(CANNON).getValues().capacityScu()).isEqualTo(46.0);
  }

  @Test
  void anUnreadableMiningMark_isReported_andKeepsTheStoredGrid() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("true"));
    apply(first);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.number(50), P4kCells.UNREADABLE);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> "cargoGrids.miningOnly".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> assertThat(change.getGuid()).isEqualTo(CANNON));
    assertThat(cargoGrid(CANNON).getValues().miningOnly()).isTrue();
    assertThat(cargoGrid(CANNON).getValues().capacityScu()).isEqualTo(46.0);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "minPermittedItemSize",
        "maxPermittedItemSize",
        "interiorDimensions",
        "miningOnly"
      })
  void aValueOfAGridInAnotherForm_isReported_andKeepsTheStoredGrid(@NotNull String field) {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("true"));
    apply(first);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.number(50), P4kCells.cell("true"));
    gridRow(second).put(field, "wide");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> CANNON.equals(change.getGuid()))
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .contains(tuple("cargoGrids." + field, "unreadable"));
    assertThat(cargoGrid(CANNON).getValues()).isEqualTo(new CargoGridValues(46.0, true, null));
    assertThat(cargoGrid(CANNON).getP4kValueOrigin()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"interiorDimensions", "miningOnly", "capacity"})
  void aFieldAGridsRowLacks_keepsTheStoredGrid_unreported(@NotNull String field) {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("true"));
    apply(first);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(second, CANNON, P4kCells.number(50), P4kCells.cell("true"));
    gridRow(second).remove(field);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .extracting(P4kImportChange::getFieldName)
        .noneMatch(name -> name != null && name.startsWith("cargoGrids."));
    assertThat(cargoGrid(CANNON).getValues()).isEqualTo(new CargoGridValues(46.0, true, null));
  }

  @Test
  void aSecondApplyWithoutAChange_leavesTheRowsOfEveryTableAlone() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(root, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    P4kReducedRecords.rows(root, "configurations.explosives").add(P4kValueRows.missile(CANNON));
    P4kReducedRecords.rows(root, "configurations.resourceComponents")
        .add(P4kValueRows.generator(SALVAGE_HEAD));
    P4kReducedRecords.rows(root, "configurations.ifcs").add(P4kValueRows.controller(CANNON));
    P4kReducedRecords.rows(root, TURRETS).add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    P4kReducedRecords.rows(root, RESOURCES).add(P4kValueRows.idleConsumer(CANNON));
    apply(root);
    Map<String, List<String>> before = rowVersions();
    assertThat(before.values()).noneMatch(List::isEmpty);

    apply(root);

    assertThat(rowVersions()).isEqualTo(before);
  }

  /**
   * Reads the physical place of every row of the value tables, which any write to a row changes.
   *
   * @return the places by table, in item order
   */
  @NotNull
  private Map<String, List<String>> rowVersions() {
    Map<String, List<String>> places = new TreeMap<>();
    for (String table :
        List.of(
            "game_item_cargo_grid",
            "game_item_missile",
            "game_item_resource_output",
            "game_item_signature",
            "game_item_flight_controller",
            "game_item_pilot_control",
            DRAW_TABLE)) {
      List<?> rows =
          entityManager
              .createNativeQuery(
                  "SELECT CAST(ctid AS text) FROM " + table + " ORDER BY game_item_id")
              .getResultList();
      places.put(table, rows.stream().map(String::valueOf).toList());
    }
    return places;
  }

  @Test
  void aPartialDataset_andAPreview_keepTheStoredRows_andOnlyAnApplyWithdrawsTheirOrigin() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kValueRows.grid(first, CANNON, P4kCells.number(46), P4kCells.cell("false"));
    apply(first);
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.partial(partial, P4kReducedRecords.FACILITIES);
    ObjectNode empty = P4kTestCatalogues.reducedTree();

    runs.preview(P4kTestCatalogues.bytes(empty));
    entityManager.flush();
    entityManager.clear();
    assertThat(cargoGrid(CANNON).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    entityManager.clear();
    apply(partial);

    assertThat(cargoGrid(CANNON).getValues().capacityScu()).isEqualTo(46.0);
    assertThat(cargoGrid(CANNON).getP4kValueOrigin()).isNull();
  }

  @Test
  void anUnstatedDraw_theCatalogueNoLongerConfirms_staysWithoutItsOrigin() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(first, RESOURCES).add(P4kValueRows.idleConsumer(CANNON));
    apply(first);
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.partial(partial, RESOURCES);

    apply(partial);

    GameItemUnstatedDraw kept = unstatedDraws.findById(itemId(CANNON)).orElseThrow();
    assertThat(kept.getValues()).isEqualTo(new UnstatedDrawValues(true, false));
    assertThat(kept.getP4kValueOrigin()).isNull();
  }

  @Test
  void anEmptyDataset_removesNothing_andThePreviewAndTheReportSaySo() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(first, TURRETS).add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    apply(first);
    ObjectNode empty = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(empty, TURRETS).removeAll();
    P4kReducedRecords.available(empty, TURRETS, "absent");

    List<P4kImportChange> preview =
        runs.previewWithReport(P4kTestCatalogues.bytes(empty)).changes();
    UUID runId = runs.apply(P4kTestCatalogues.bytes(empty), true).runId();

    assertThat(pilotControls.findById(itemId(CANNON))).isPresent();
    assertHeldBack(preview, P4kSweepOutcome.SKIPPED_EMPTY, "1", "0");
    assertHeldBack(
        P4kImportRuns.report(changeRepository, runId), P4kSweepOutcome.SKIPPED_EMPTY, "1", "0");
  }

  @Test
  void aPartialDataset_isReportedAsPartial() {
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.partial(partial, TURRETS);

    assertHeldBack(
        runs.previewWithReport(P4kTestCatalogues.bytes(partial)).changes(),
        P4kSweepOutcome.SKIPPED_PARTIAL,
        "0",
        "0");
  }

  @Test
  void aDatasetThatShrinksPastTheMassGuard_removesNothing_butStillUpdatesTheOtherRows() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    ArrayNode turrets = P4kReducedRecords.rows(first, TURRETS);
    turrets.add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    turrets.add(P4kValueRows.turret(SALVAGE_HEAD, P4kCells.cell("false")));
    apply(first);
    ObjectNode shrunken = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(shrunken, TURRETS)
        .add(P4kValueRows.turret(CANNON, P4kCells.cell("true")));

    List<P4kImportChange> preview =
        runs.previewWithReport(P4kTestCatalogues.bytes(shrunken)).changes();
    UUID runId = runs.apply(P4kTestCatalogues.bytes(shrunken), true).runId();

    assertThat(pilotControls.findById(itemId(CANNON)).orElseThrow().getValues())
        .isEqualTo(new PilotControlValues(true));
    assertThat(pilotControls.findById(itemId(CANNON)).orElseThrow().getP4kValueOrigin())
        .isNotNull();
    assertThat(pilotControls.findById(itemId(SALVAGE_HEAD)).orElseThrow().getP4kValueOrigin())
        .isNull();
    assertHeldBack(preview, P4kSweepOutcome.SKIPPED_MASS_GUARD, "2", "1");
    assertHeldBack(
        P4kImportRuns.report(changeRepository, runId),
        P4kSweepOutcome.SKIPPED_MASS_GUARD,
        "2",
        "1");
  }

  @Test
  void theAdminsOverride_removesTheRowsPastTheMassGuard_andIsAudited() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    ArrayNode turrets = P4kReducedRecords.rows(first, TURRETS);
    turrets.add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    turrets.add(P4kValueRows.turret(SALVAGE_HEAD, P4kCells.cell("false")));
    apply(first);
    ObjectNode shrunken = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(shrunken, TURRETS)
        .add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(shrunken), true, true).runId();

    assertThat(pilotControls.findById(itemId(SALVAGE_HEAD))).isEmpty();
    assertThat(
            auditService
                .getEvents(
                    AuditDomain.CATALOGUE,
                    null,
                    null,
                    null,
                    CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN,
                    null,
                    PageRequest.of(0, 50))
                .getContent())
        .filteredOn(event -> runId.equals(event.subjectId()))
        .extracting(AuditEventDto::details)
        .containsExactly("kind=ITEM dataset=pilotControl count=1 sharePercent=50.0");
  }

  /**
   * Asserts the one report row that says the rows of the pilot-control table were held back.
   *
   * @param changes the report
   * @param outcome why
   * @param known the stored rows
   * @param toRemove the rows a complete dataset would remove
   */
  private static void assertHeldBack(
      @NotNull List<P4kImportChange> changes,
      @NotNull P4kSweepOutcome outcome,
      @NotNull String known,
      @NotNull String toRemove) {
    assertThat(changes)
        .filteredOn(change ->
            change.getChangeType() == P4kChangeType.SWEEP_SKIPPED
                && P4kCatalogue.PILOT_CONTROL.equals(change.getClassName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getKind()).isEqualTo(P4kKind.ITEM);
          assertThat(change.getFieldName()).isEqualTo(outcome.name());
          assertThat(change.getOldValue()).isEqualTo(known);
          assertThat(change.getNewValue()).isEqualTo(toRemove);
        });
  }

  @Test
  void aMerge_givesTheRowToASurvivorWithoutOne_andKeepsASurvivorsOwn() {
    GameItem retired = saved("Krt Retired Grid");
    GameItem survivor = saved("Krt Surviving Grid");
    GameItem holder = saved("Krt Holding Grid");
    cargoGrids.save(row(retired, 10));
    cargoGrids.save(row(holder, 20));

    assertThat(reconciler.reassign(retired.getId(), survivor.getId())).isEqualTo(1);
    assertThat(reconciler.reassign(retired.getId(), holder.getId())).isZero();
    entityManager.flush();
    entityManager.clear();

    assertThat(cargoGrids.findById(survivor.getId()).orElseThrow().getValues())
        .isEqualTo(new CargoGridValues(10.0, false, List.of(1.0)));
    assertThat(cargoGrids.findById(holder.getId()).orElseThrow().getValues().capacityScu())
        .isEqualTo(20.0);
  }

  /**
   * Applies a catalogue and clears the persistence context.
   *
   * @param root the catalogue
   */
  private void apply(@NotNull ObjectNode root) {
    runs.apply(P4kTestCatalogues.bytes(root), true);
    entityManager.flush();
    entityManager.clear();
  }

  /**
   * Applies a catalogue past the mass guard and clears the persistence context.
   *
   * @param root the catalogue
   */
  private void applyOverridingTheMassGuard(@NotNull ObjectNode root) {
    runs.apply(P4kTestCatalogues.bytes(root), true, true);
    entityManager.flush();
    entityManager.clear();
  }

  @NotNull
  private static ObjectNode gridRow(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(
        root, P4kReducedRecords.FACILITIES, "ownerGuid", CANNON.toString());
  }

  @Nullable
  private GameItemCargoGrid cargoGrid(@NotNull UUID guid) {
    return cargoGrids.findById(itemId(guid)).orElse(null);
  }

  @NotNull
  private UUID itemId(@NotNull UUID guid) {
    return gameItemRepository.findByP4kUuid(guid).orElseThrow().getId();
  }

  @NotNull
  private GameItem saved(@NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    return gameItemRepository.save(item);
  }

  @NotNull
  private static GameItemCargoGrid row(@NotNull GameItem item, double capacity) {
    return new GameItemCargoGrid(
        item.getId(),
        new CargoGridValues(capacity, false, List.of(1.0)),
        P4kValueOrigin.UNENCRYPTED);
  }
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaser;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaserRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores each mining laser's values while the catalogue lists every item's mining
 * laser (REQ-P4K-105).
 */
@SpringBootTest
@Transactional
class P4kMiningLaserImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The dataset of the mining lasers. */
  private static final String LASERS = "configurations.miningLasers";

  /** A {@code player} laser cannon of the reduced fixture, given a mining laser component. */
  private static final UUID LASER = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A {@code player} salvage head of the reduced fixture. */
  private static final UUID SALVAGE_HEAD = UUID.fromString("f8aabcb1-83b9-4b08-8846-acc77082cd4d");

  /** A modifier or filter cell with no value. */
  private static final String ABSENT =
      "{'state':'absent','value':null,'containsEncryptedSource':false}";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemMiningLaserRepository laserRepository;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEachLasersValues_withTheirOrigin() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    laser(root, LASER, modifier("-30"), modifier("40"));

    runs.apply(P4kTestCatalogues.bytes(root), true);

    GameItemMiningLaser stored = stored(LASER).orElseThrow();
    assertThat(stored.getThrottleMinimum()).isEqualTo(0.1);
    assertThat(stored.getResistance()).isEqualTo(-30.0);
    assertThat(stored.getInertFilter()).isEqualTo(40.0);
    assertThat(stored.getInstability()).isNull();
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aSecondApply_updatesChangedValues_andDropsTheRowOfAnItemWithoutALaser() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    laser(first, LASER, modifier("-30"), modifier("40"));
    laser(first, SALVAGE_HEAD, modifier("-10"), ABSENT);
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    laser(second, LASER, modifier("-25"), modifier("40"));

    runs.apply(P4kTestCatalogues.bytes(second), true, true);

    assertThat(stored(LASER).orElseThrow().getResistance()).isEqualTo(-25.0);
    assertThat(stored(SALVAGE_HEAD)).isEmpty();
  }

  @Test
  void anUnreadableValue_isReported_andKeepsTheStoredRow() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    laser(first, LASER, modifier("-30"), modifier("40"));
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode second = P4kTestCatalogues.reducedTree();
    laser(
        second,
        LASER,
        cell(
            "{'sourceType':"
                + cell("'FloatModifierAdditive'")
                + ",'value':"
                + cell("{'type':'f32','finite':-20.0}")
                + "}"),
        modifier("50"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change ->
            change.getFieldName() != null
                && change.getFieldName().startsWith(P4kMiningLaserReconciler.FIELD_PREFIX))
        .extracting(
            P4kImportChange::getKind,
            P4kImportChange::getChangeType,
            P4kImportChange::getFieldName,
            P4kImportChange::getNewValue)
        .containsExactly(
            tuple(
                P4kKind.ITEM,
                P4kChangeType.UNKNOWN_VALUE,
                "miningLasers.miningLaserModifiers.resistanceModifier",
                P4kMiningLaserReconciler.UNREADABLE));
    GameItemMiningLaser kept = stored(LASER).orElseThrow();
    assertThat(kept.getResistance()).isEqualTo(-30.0);
    assertThat(kept.getInertFilter()).isEqualTo(40.0);
  }

  @Test
  void rowsPastTheMassGuard_areKept_andReported() {
    GameItem unlisted = saved("Krt Guarded Item");
    laserRepository.save(row(unlisted, -10.0));
    byte[] catalogue = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(laserRepository.findById(unlisted.getId())).isPresent();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change ->
            change.getChangeType() == P4kChangeType.SWEEP_SKIPPED
                && P4kCatalogue.MINING_LASERS.equals(change.getClassName()))
        .extracting(P4kImportChange::getFieldName)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD.name());
  }

  @Test
  void aCompleteItemKind_dropsTheRowOfAnItemItNoLongerLists() {
    GameItem unlisted = saved("Krt Unlisted Mining Laser");
    GameItemMiningLaser row = new GameItemMiningLaser();
    row.setGameItemId(unlisted.getId());
    row.setResistance(-10.0);
    laserRepository.save(row);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    laser(root, LASER, modifier("-30"), ABSENT);

    runs.apply(P4kTestCatalogues.bytes(root), true, true);

    assertThat(laserRepository.findById(unlisted.getId())).isEmpty();
  }

  @Test
  void aCatalogueThatDoesNotListEveryLaser_keepsTheStoredRows() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    laser(first, LASER, modifier("-30"), ABSENT);
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode partial = P4kTestCatalogues.reducedTree();
    laser(partial, LASER, modifier("-20"), ABSENT);
    P4kReducedRecords.partial(partial, LASERS);

    runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(stored(LASER).orElseThrow().getResistance()).isEqualTo(-30.0);
  }

  @Test
  void aCatalogueWithoutTheLasers_writesNothing() {
    ObjectNode first = P4kTestCatalogues.reducedTree();
    laser(first, LASER, modifier("-30"), ABSENT);
    runs.apply(P4kTestCatalogues.bytes(first), true);

    ObjectNode without = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.withoutDataset(without, LASERS);
    runs.apply(P4kTestCatalogues.bytes(without), true);

    assertThat(stored(LASER).orElseThrow().getResistance()).isEqualTo(-30.0);
  }

  @Test
  void aPreview_writesNoLaser() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    laser(root, LASER, modifier("-30"), ABSENT);

    runs.preview(P4kTestCatalogues.bytes(root));

    assertThat(laserRepository.findAll()).isEmpty();
  }

  @Test
  void anItemMerge_movesTheRowOntoASurvivorWithoutOne_andKeepsASurvivorsOwn() {
    GameItem retired = saved("Krt Retired Laser");
    GameItem survivor = saved("Krt Surviving Laser");
    GameItem holder = saved("Krt Holding Laser");
    laserRepository.save(row(retired, -10.0));
    laserRepository.save(row(holder, -20.0));
    laserRepository.flush();

    int moved = reassignments.miningLaser(retired.getId(), survivor.getId());
    int kept = reassignments.miningLaser(survivor.getId(), holder.getId());
    entityManager.clear();

    assertThat(moved).isEqualTo(1);
    assertThat(kept).isZero();
    assertThat(laserRepository.findById(retired.getId())).isEmpty();
    assertThat(laserRepository.findById(survivor.getId()).orElseThrow().getResistance())
        .isEqualTo(-10.0);
    assertThat(laserRepository.findById(holder.getId()).orElseThrow().getResistance())
        .isEqualTo(-20.0);
  }

  /**
   * Builds a stored row with a resistance.
   *
   * @param item the item
   * @param resistance the resistance change in percent
   * @return the row
   */
  @NotNull
  private static GameItemMiningLaser row(@NotNull GameItem item, double resistance) {
    GameItemMiningLaser row = new GameItemMiningLaser();
    row.setGameItemId(item.getId());
    row.setResistance(resistance);
    return row;
  }

  /**
   * Reads the stored values of a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the row, if any
   */
  @NotNull
  private Optional<GameItemMiningLaser> stored(@NotNull UUID guid) {
    return laserRepository.findById(gameItemRepository.findByP4kUuid(guid).orElseThrow().getId());
  }

  /**
   * Saves an item no catalogue lists.
   *
   * @param name the name
   * @return the saved item
   */
  @NotNull
  private GameItem saved(@NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    return gameItemRepository.save(item);
  }

  /**
   * Adds a mining laser component with the throttle minimum 0.1 to an item, every other modifier
   * absent.
   *
   * @param root the envelope
   * @param owner the item's GUID
   * @param resistance the resistance modifier's cell
   * @param filter the filter modifier's cell
   */
  private static void laser(
      @NotNull ObjectNode root,
      @NotNull UUID owner,
      @NotNull String resistance,
      @NotNull String filter) {
    P4kReducedRecords.rows(root, LASERS)
        .add(
            json(
                "{'ownerGuid':"
                    + cell("'" + owner + "'")
                    + ",'ownerRecordIndex':"
                    + cell("1")
                    + ",'componentOrdinal':"
                    + cell("1")
                    + ",'throttleMinimum':"
                    + cell("{'type':'f32','finite':0.1}")
                    + ",'miningLaserModifiers':"
                    + cell(
                        "{'laserInstability':"
                            + ABSENT
                            + ",'optimalChargeWindowSizeModifier':"
                            + ABSENT
                            + ",'resistanceModifier':"
                            + resistance
                            + ",'shatterdamageModifier':"
                            + ABSENT
                            + ",'clusterFactorModifier':"
                            + ABSENT
                            + ",'optimalChargeWindowRateModifier':"
                            + ABSENT
                            + ",'catastrophicChargeWindowRateModifier':"
                            + ABSENT
                            + "}")
                    + ",'filterParams':"
                    + cell("{'filterModifier':" + filter + "}")
                    + "}"));
  }

  /**
   * Builds a present multiplicative modifier.
   *
   * @param percent the change in percent
   * @return the modifier's cell
   */
  @NotNull
  private static String modifier(@NotNull String percent) {
    return cell(
        "{'sourceType':"
            + cell("'FloatModifierMultiplicative'")
            + ",'value':"
            + cell("{'type':'f32','finite':" + percent + "}")
            + "}");
  }

  /**
   * Wraps a value in a present, unencrypted cell.
   *
   * @param value the value's JSON, with single quotes
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String cell(@NotNull String value) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':false}";
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}

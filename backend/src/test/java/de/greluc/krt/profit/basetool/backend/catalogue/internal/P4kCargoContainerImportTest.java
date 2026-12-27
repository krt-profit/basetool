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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the container sizes a ship's freight grids take, derived from the grids it
 * mounts and the space the catalogue's cargo items take (REQ-P4K-104). The fixture's cooler,
 * special item and shield stand in for containers of 1, 2 and 32 SCU.
 */
@SpringBootTest
@Transactional
class P4kCargoContainerImportTest {

  /** The physical owner of the Titan's cargo grids. */
  private static final UUID GRID_OWNER = UUID.fromString("94fc5f4a-241b-4100-a685-949848c60f1a");

  /** The occupancy of a 1 SCU container in metres. */
  private static final double[] ONE_SCU = {1.25, 1.25, 1.25};

  /** The occupancy of a 2 SCU container in metres. */
  private static final double[] TWO_SCU = {1.25, 2.5, 1.25};

  /** The occupancy of a 32 SCU container in metres. */
  private static final double[] THIRTY_TWO_SCU = {2.5, 10.0, 2.5};

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheSizesTheGridsTake_inAnyOrientation_withTheirOrigin() {
    ShipType titan = titan();
    ObjectNode root = withContainers();
    P4kReducedRecords.cargoGrid(
        root,
        GRID_OWNER,
        1,
        ONE_SCU,
        new double[] {2.5, 2.5, 10.0},
        new double[] {6.25, 10.0, 3.75});
    mount(root, "freight", 1, 1);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ShipType stored = reload(titan);
    assertThat(stored.getCargoContainerScu()).containsExactly(1.0, 2.0, 32.0);
    assertThat(
            stored
                .getP4kValueOrigins()
                .originOf("cargo_container_scu", stored.getCargoContainerScu()))
        .isEqualTo(UNENCRYPTED);
  }

  @Test
  void aGridsSmallestPermittedSize_andAMiningOnlyGrid_leaveOutTheContainersTheyRefuse() {
    ShipType titan = titan();
    ObjectNode root = withContainers();
    P4kReducedRecords.cargoGrid(
        root, GRID_OWNER, 1, THIRTY_TWO_SCU, THIRTY_TWO_SCU, new double[] {10.0, 10.0, 7.5});
    ObjectNode mining =
        P4kReducedRecords.cargoGrid(
            root, GRID_OWNER, 2, ONE_SCU, THIRTY_TWO_SCU, new double[] {10.0, 10.0, 7.5});
    mining
        .putObject("miningOnly")
        .put("state", "present")
        .put("value", true)
        .put("containsEncryptedSource", false);
    mount(root, "freight", 1, 1);
    mount(root, "freight", 2, 2, 0);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(32.0);
  }

  @Test
  void aGridTheCatalogueCannotJudge_keepsTheStoredSizes() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode unjudged = withSmallGrid();
    grid(unjudged)
        .putObject("miningOnly")
        .put("state", "absent")
        .putNull("value")
        .put("containsEncryptedSource", false);

    runs.apply(P4kTestCatalogues.bytes(unjudged), false);

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
  }

  @Test
  void aLimitInAnotherForm_andAMountNobodyCanRead_keepTheStoredSizes_andAreReported() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode limit = withSmallGrid();
    ((ObjectNode) grid(limit).at("/maxPermittedItemSize/value/y/value")).put("finite", "wide");
    ObjectNode mount = withSmallGrid();
    P4kReducedRecords.row(
            mount,
            P4kReducedRecords.FACILITY_MOUNTS,
            "shipGuid",
            P4kTestCatalogues.PLAYER_SHIP.toString())
        .put("configurations", 5);
    ObjectNode space = withSmallGrid();
    P4kReducedRecords.attachment(space, P4kTestCatalogues.SHIELD)
        .put("inventoryOccupancyVolume", 5);

    for (ObjectNode wrong : List.of(limit, mount, space)) {
      assertThat(sizesReported(wrong)).isTrue();
      assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"loadoutRecordIndex", "portOrdinals"})
  void aGridWhosePlaceNobodyCanRead_keepsTheSizesOfItsShip_andIsReported(@NotNull String part) {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode root = withLargeGrid();
    ObjectNode mount =
        P4kReducedRecords.row(
            root,
            P4kReducedRecords.FACILITY_MOUNTS,
            "shipGuid",
            P4kTestCatalogues.PLAYER_SHIP.toString());
    ((ObjectNode) mount.at("/source/position/value")).put(part, "somewhere");

    assertThat(sizesReported(root)).isTrue();
    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
  }

  @Test
  void aGridWhoseShipNobodyCanTell_keepsEverySize_andIsReportedOnceForTheFile() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode root = withLargeGrid();
    P4kReducedRecords.row(
            root,
            P4kReducedRecords.FACILITY_MOUNTS,
            "shipGuid",
            P4kTestCatalogues.PLAYER_SHIP.toString())
        .put("shipRecordIndex", "nobody");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filteredOn(change ->
            "cargo_container_scu".equals(change.getFieldName())
                || P4kReducedRecords.FACILITY_MOUNTS.equals(change.getClassName()))
        .singleElement()
        .satisfies(change -> assertThat(change.getGuid()).isNull());
  }

  @Test
  void aLimitTheRowLacks_andAnUnlistedFacility_keepTheStoredSizes_unreported() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode lacking = withSmallGrid();
    grid(lacking).remove("maxPermittedItemSize");
    ObjectNode unlisted = withSmallGrid();
    P4kReducedRecords.mountFacility(unlisted, P4kTestCatalogues.PLAYER_SHIP, GRID_OWNER, 7, 1);

    for (ObjectNode open : List.of(lacking, unlisted)) {
      assertThat(sizesReported(open)).isFalse();
      assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
    }
  }

  @Test
  void aShipWithoutAGrid_storesNoSizes_whileACatalogueWithoutContainersStatesNone() {
    ShipType titan = titan();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(reload(titan).getCargoContainerScu()).isNull();

    runs.apply(P4kTestCatalogues.bytes(withContainers()), false);
    assertThat(reload(titan).getCargoContainerScu()).isEmpty();
  }

  @Test
  void aPartialGridDataset_statesNoSizes() {
    ShipType titan = titan();
    ObjectNode root = withSmallGrid();
    P4kReducedRecords.partial(root, P4kReducedRecords.FACILITIES);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(reload(titan).getCargoContainerScu()).isNull();
  }

  @Test
  void aWorkbenchGrid_givesNoSize_evenWhileTheTotalsAreIncomplete() {
    ShipType titan = titan();
    ObjectNode root = withSmallGrid();
    P4kReducedRecords.cargoGrid(
        root, GRID_OWNER, 2, ONE_SCU, THIRTY_TWO_SCU, new double[] {10.0, 10.0, 7.5});
    mount(root, "crafting", 2, 2, 0);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
  }

  @Test
  void aFreightGridWithoutAPlacement_withTwo_orOfUnreadablePurpose_keepsTheStoredSizes() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode unplaced = withLargeGrid();
    P4kReducedRecords.cargoMount(unplaced, P4kTestCatalogues.PLAYER_SHIP, "freight", 2, 0);
    ObjectNode placedTwice = withLargeGrid();
    P4kReducedRecords.mountFacility(placedTwice, P4kTestCatalogues.PLAYER_SHIP, GRID_OWNER, 1, 1);
    ObjectNode unreadable = withLargeGrid();
    P4kReducedRecords.cargoMount(unreadable, P4kTestCatalogues.PLAYER_SHIP, null, 2, 0);

    for (ObjectNode root : List.of(unplaced, placedTwice, unreadable)) {
      runs.apply(P4kTestCatalogues.bytes(root), false);

      assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
    }
  }

  @Test
  void anUnresolvedLoadout_keepsTheStoredSizes_unlessTheFreightIsComplete() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode open = withLargeGrid();
    ObjectNode cargo = P4kReducedRecords.cargo(open, P4kTestCatalogues.PLAYER_SHIP);
    cargo.put("unresolvedLoadout", true);

    runs.apply(P4kTestCatalogues.bytes(open), false);
    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);

    ((ObjectNode) cargo.get("freight")).put("scu", 8.0).put("complete", true);
    runs.apply(P4kTestCatalogues.bytes(open), false);
    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0, 2.0, 32.0);
  }

  @Test
  void aCatalogueWithoutPurposes_keepsTheStoredSizes() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(withSmallGrid()), false);
    ObjectNode root = withLargeGrid();
    P4kReducedRecords.cargo(root, P4kTestCatalogues.PLAYER_SHIP)
        .get("mounts")
        .forEach(mount -> ((ObjectNode) mount).remove("purpose"));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
  }

  @Test
  void twoShipsOfOneRecordNumber_keepTheirSizes_andAGoneShipIsStillStamped() {
    ShipType titan = titan();
    ShipType gone = new ShipType();
    gone.setName("Krt Gone Ship");
    gone.setP4kUuid(UUID.randomUUID());
    shipTypeRepository.saveAndFlush(gone);
    ObjectNode listed = withSmallGrid();
    P4kReducedRecords.copyShip(
        listed, P4kTestCatalogues.PLAYER_SHIP, gone.getP4kUuid(), "KRTR_Gone");
    P4kReducedRecords.row(
            listed, "projections.shipBaseFacts", "shipGuid", gone.getP4kUuid().toString())
        .remove("shipRecordIndex");
    runs.apply(P4kTestCatalogues.bytes(listed), false);
    ObjectNode root = withLargeGrid();
    P4kReducedRecords.copyShip(root, P4kTestCatalogues.PLAYER_SHIP, UUID.randomUUID(), "KRTR_Copy");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false, true).runId();

    assertThat(reload(titan).getCargoContainerScu()).containsExactly(1.0);
    assertThat(reload(gone).getP4kDeletedAt()).isNotNull();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .anySatisfy(change ->
            assertThat(change.getFieldName() + " " + change.getNewValue() + change.getOldValue())
                .contains("shipRecordIndex"));
  }

  @NotNull
  private static ObjectNode grid(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(
        root, P4kReducedRecords.FACILITIES, "ownerGuid", GRID_OWNER.toString());
  }

  /** Applies a catalogue and tells whether it reports the Titan's sizes as unreadable. */
  private boolean sizesReported(@NotNull ObjectNode root) {
    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();
    return P4kImportRuns.report(changeRepository, runId).stream()
        .filter(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filter(change -> P4kTestCatalogues.PLAYER_SHIP.equals(change.getGuid()))
        .anyMatch(change -> "cargo_container_scu".equals(change.getFieldName()));
  }

  /**
   * Builds the fixture catalogue whose cooler, special item and shield take the space of a 1, 2 and
   * 32 SCU container and whose Titan mounts no cargo grid.
   *
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withContainers() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.cargoByPurpose(root, P4kTestCatalogues.PLAYER_SHIP, null, null, null, 8.0);
    P4kReducedRecords.occupancy(root, P4kTestCatalogues.COOLER, 1, ONE_SCU);
    P4kReducedRecords.occupancy(root, P4kTestCatalogues.SPECIAL_ITEM, 2, TWO_SCU);
    P4kReducedRecords.occupancy(root, P4kTestCatalogues.SHIELD, 32, THIRTY_TWO_SCU);
    return root;
  }

  /**
   * Builds {@link #withContainers()} with one grid on the Titan that takes only 1 SCU containers.
   *
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withSmallGrid() {
    ObjectNode root = withContainers();
    P4kReducedRecords.cargoGrid(
        root, GRID_OWNER, 1, ONE_SCU, ONE_SCU, new double[] {2.5, 2.5, 2.5});
    mount(root, "freight", 1, 1);
    return root;
  }

  /**
   * Builds {@link #withContainers()} with one grid on the Titan that takes every container.
   *
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withLargeGrid() {
    ObjectNode root = withContainers();
    P4kReducedRecords.cargoGrid(
        root, GRID_OWNER, 1, ONE_SCU, THIRTY_TWO_SCU, new double[] {10.0, 10.0, 7.5});
    mount(root, "freight", 1, 1);
    return root;
  }

  /**
   * Mounts one of the grids on the Titan, listed by its cargo and by its placements.
   *
   * @param root the envelope
   * @param purpose the grid's purpose
   * @param ordinal the grid component's ordinal
   * @param port the positions down to the port
   */
  private static void mount(
      @NotNull ObjectNode root, @NotNull String purpose, int ordinal, int... port) {
    P4kReducedRecords.cargoMount(root, P4kTestCatalogues.PLAYER_SHIP, purpose, port);
    P4kReducedRecords.mountFacility(root, P4kTestCatalogues.PLAYER_SHIP, GRID_OWNER, ordinal, port);
  }

  /**
   * Saves the ship type the fixture's Titan matches.
   *
   * @return the saved ship type
   */
  @NotNull
  private ShipType titan() {
    ShipType ship = new ShipType();
    ship.setName("Aegis Avenger Titan");
    ship.setP4kUuid(P4kTestCatalogues.PLAYER_SHIP);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    return shipTypeRepository.saveAndFlush(ship);
  }

  /**
   * Reads a ship type back from the database.
   *
   * @param ship the ship type
   * @return the stored row
   */
  @NotNull
  private ShipType reload(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(ship.getId()).orElseThrow();
  }
}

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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueDetailsDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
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
 * The P4K import stores each fuel tank's capacity while the catalogue lists every fuel tank's
 * containers, and a ship's fuel capacity is the sum of its default loadout's tanks (REQ-P4K-031,
 * REQ-P4K-100).
 */
@SpringBootTest
@Transactional
class P4kFuelCapacityImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The dataset of the resource containers. */
  private static final String CONTAINERS = "configurations.resourceContainers";

  /** A {@code player} laser cannon of the reduced fixture, turned into a hydrogen fuel tank. */
  private static final UUID TANK = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A {@code player} salvage head of the reduced fixture. */
  private static final UUID SALVAGE_HEAD = UUID.fromString("f8aabcb1-83b9-4b08-8846-acc77082cd4d");

  /** The fixture ship whose loadout mounts a hydrogen fuel tank on {@value #TANK_PORT}. */
  private static final UUID SHIP = UUID.fromString("41ff82e7-ce4e-4dbc-ad7c-7ef52fbe569c");

  /** The ship's fuel tank port. */
  private static final String TANK_PORT = "hardpoint_fuel_tank";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemFuelCapacityRepository capacityRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ItemCatalogueDetailsService detailsService;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEachTanksCapacity_andTheShipsFuelSum() {
    ObjectNode root = tankInShip();
    container(root, TANK, "7.2");
    container(root, TANK, "7.1");

    runs.apply(P4kTestCatalogues.bytes(root), true);

    GameItemFuelCapacity stored = capacity(TANK).orElseThrow();
    assertThat(stored.getCapacityScu()).isEqualTo(14.3);
    assertThat(stored.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    ShipType ship = shipTypeRepository.findByP4kUuid(SHIP).orElseThrow();
    assertThat(ship.getFuelHydrogen()).isEqualTo(14.3);
    assertThat(ship.getFuelQuantum()).isNull();
    assertThat(ship.getP4kValueOrigins().originOf("fuel_hydrogen", ship.getFuelHydrogen()))
        .isNotNull();
    ItemCatalogueDetailsDto details = detailsService.get(item(TANK).getId());
    assertThat(details.fuelCapacityScu()).isEqualTo(14.3);
  }

  @Test
  void aSecondApply_updatesAChangedCapacity_andDropsTheRowOfAnItemWithoutContainers() {
    ObjectNode first = tankInShip();
    container(first, TANK, "14.3");
    container(first, SALVAGE_HEAD, "2");
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode second = tankInShip();
    container(second, TANK, "20");

    runs.apply(P4kTestCatalogues.bytes(second), true, true);

    assertThat(capacity(TANK).orElseThrow().getCapacityScu()).isEqualTo(20.0);
    assertThat(capacity(SALVAGE_HEAD)).isEmpty();
    assertThat(shipTypeRepository.findByP4kUuid(SHIP).orElseThrow().getFuelHydrogen())
        .isEqualTo(20.0);
  }

  @Test
  void anUnreadableCapacity_isReported_andKeepsTheStoredOne_andTheShipsFuel() {
    ObjectNode first = tankInShip();
    container(first, TANK, "14.3");
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode second = tankInShip();
    container(second, TANK, "0");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(second), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kFuelCapacityReconciler.FIELD.equals(change.getFieldName()))
        .extracting(
            P4kImportChange::getKind, P4kImportChange::getChangeType, P4kImportChange::getNewValue)
        .containsExactly(
            tuple(P4kKind.ITEM, P4kChangeType.UNKNOWN_VALUE, P4kFuelCapacityReconciler.UNREADABLE));
    assertThat(capacity(TANK).orElseThrow().getCapacityScu()).isEqualTo(14.3);
    assertThat(shipTypeRepository.findByP4kUuid(SHIP).orElseThrow().getFuelHydrogen())
        .isEqualTo(14.3);
  }

  @Test
  void rowsPastTheMassGuard_areKept_andReported() {
    GameItem unlisted = saved("Krt Guarded Item");
    capacityRepository.save(new GameItemFuelCapacity(unlisted.getId(), 3.0, null));
    byte[] catalogue = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(capacityRepository.findById(unlisted.getId())).isPresent();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change ->
            change.getChangeType() == P4kChangeType.SWEEP_SKIPPED
                && P4kCatalogue.FUEL_TANKS.equals(change.getClassName()))
        .extracting(P4kImportChange::getFieldName)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD.name());
  }

  @Test
  void aCompleteItemKind_dropsTheCapacityOfAnItemItNoLongerLists() {
    GameItem unlisted = saved("Krt Unlisted Fuel Tank");
    capacityRepository.save(new GameItemFuelCapacity(unlisted.getId(), 3.0, null));
    ObjectNode root = tankInShip();
    container(root, TANK, "14.3");

    runs.apply(P4kTestCatalogues.bytes(root), true, true);

    assertThat(capacityRepository.findById(unlisted.getId())).isEmpty();
  }

  @Test
  void aCatalogueThatDoesNotListEveryTank_keepsTheStoredCapacities_andStatesNoShipFuel() {
    ObjectNode first = tankInShip();
    container(first, TANK, "14.3");
    runs.apply(P4kTestCatalogues.bytes(first), true);
    ObjectNode partial = tankInShip();
    container(partial, TANK, "20");
    P4kReducedRecords.partial(partial, CONTAINERS);

    runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(capacity(TANK).orElseThrow().getCapacityScu()).isEqualTo(14.3);
    assertThat(shipTypeRepository.findByP4kUuid(SHIP).orElseThrow().getFuelHydrogen())
        .isEqualTo(14.3);
  }

  @Test
  void aCatalogueWithoutTheContainers_writesNoCapacity() {
    runs.apply(P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE), true);

    assertThat(capacity(TANK)).isEmpty();
    assertThat(shipTypeRepository.findByP4kUuid(SHIP).orElseThrow().getFuelHydrogen()).isNull();
  }

  @Test
  void anItemMerge_movesTheCapacityOntoASurvivorWithoutOne_andKeepsASurvivorsOwn() {
    GameItem retired = saved("Krt Retired Tank");
    GameItem survivor = saved("Krt Surviving Tank");
    GameItem holder = saved("Krt Holding Tank");
    capacityRepository.save(new GameItemFuelCapacity(retired.getId(), 3.0, null));
    capacityRepository.save(new GameItemFuelCapacity(holder.getId(), 5.0, null));
    capacityRepository.flush();

    int moved = reassignments.fuelCapacity(retired.getId(), survivor.getId());
    int kept = reassignments.fuelCapacity(survivor.getId(), holder.getId());
    entityManager.clear();

    assertThat(moved).isEqualTo(1);
    assertThat(kept).isZero();
    assertThat(capacityRepository.findById(retired.getId())).isEmpty();
    assertThat(capacityRepository.findById(survivor.getId()).orElseThrow().getCapacityScu())
        .isEqualTo(3.0);
    assertThat(capacityRepository.findById(holder.getId()).orElseThrow().getCapacityScu())
        .isEqualTo(5.0);
  }

  @Test
  void aPreview_writesNoCapacity() {
    ObjectNode root = tankInShip();
    container(root, TANK, "14.3");

    runs.preview(P4kTestCatalogues.bytes(root));

    assertThat(capacityRepository.findAll()).isEmpty();
  }

  /**
   * Reads the stored capacity of a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the row, if any
   */
  @NotNull
  private Optional<GameItemFuelCapacity> capacity(@NotNull UUID guid) {
    return capacityRepository.findById(item(guid).getId());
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
   * Finds a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the item
   */
  @NotNull
  private GameItem item(@NotNull UUID guid) {
    return gameItemRepository.findByP4kUuid(guid).orElseThrow();
  }

  /**
   * Builds the reduced fixture with {@link #TANK} a hydrogen fuel tank on the ship's tank port.
   *
   * @return the envelope
   */
  @NotNull
  private static ObjectNode tankInShip() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    setHeld(P4kReducedRecords.attachment(root, TANK), "itemType", "FuelTank");
    setHeld(
        P4kReducedRecords.port(P4kReducedRecords.loadout(root, SHIP), TANK_PORT),
        "itemGuid",
        TANK.toString());
    return root;
  }

  /**
   * Adds a container in SCU to an item.
   *
   * @param root the envelope
   * @param owner the item's GUID
   * @param scu the capacity in SCU as JSON
   */
  private static void container(
      @NotNull ObjectNode root, @NotNull UUID owner, @NotNull String scu) {
    P4kReducedRecords.rows(root, CONTAINERS)
        .add(
            json(
                "{'ownerGuid':'"
                    + owner
                    + "','ownerRecordIndex':1,'componentOrdinal':0,'capacity':"
                    + cell(
                        "{'sourceType':"
                            + cell("'SStandardCargoUnit'")
                            + ",'kind':'standardCargoUnit','standardCargoUnits':"
                            + cell("{'type':'f32','finite':" + scu + "}")
                            + "}")
                    + ",'inclusiveResources':"
                    + cell("[]")
                    + ",'inclusiveGroups':"
                    + cell("null")
                    + "}"));
  }

  /**
   * Replaces the value a field holds, inside its cell when it has one.
   *
   * @param holder the object holding the field
   * @param field the field
   * @param text the new text
   */
  private static void setHeld(
      @NotNull ObjectNode holder, @NotNull String field, @NotNull String text) {
    JsonNode current = holder.get(field);
    if (current instanceof ObjectNode cell && cell.has("containsEncryptedSource")) {
      cell.put("state", "present").put("value", text);
    } else {
      holder.put(field, text);
    }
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

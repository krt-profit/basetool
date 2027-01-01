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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import jakarta.persistence.EntityManager;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** One read answers with the drive and the cargo of up to ten hangar ships (REQ-LOADOUT-044). */
@SpringBootTest
@Transactional
class ShipOutfitServiceTest {

  private static final String DRIVE = "drive";
  private static final String FRONT = "front_module";
  private static final String REAR = "rear_module";
  private static final String MIDDLE = "middle_module";
  private static final double FACTORY_SPEED = 100_000_000;
  private static final double OTHER_SPEED = 200_000_000;

  @Autowired private ShipOutfitReader outfits;
  @Autowired private ShipDrives drives;
  @Autowired private StoredLoadouts stored;
  @Autowired private OutfitResolver resolver;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ActiveLoadoutService active;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private PartValueFixtures values;
  private User member;
  private UUID ship;
  private UUID factoryDrive;
  private UUID otherDrive;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Outfit" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    values = new PartValueFixtures(entityManager);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type).getId();
    factoryDrive = drive("Factory drive", FACTORY_SPEED);
    otherDrive = drive("Other drive", OTHER_SPEED);
    parts.shipPort(null, DRIVE, "QuantumDrive", 1, factoryDrive);
  }

  @Test
  void withoutAMark_theDefaultLoadoutCounts() {
    loadout(ship, "Unmarked", entry(DRIVE, otherDrive));

    ShipOutfit outfit = read(ship, new LoadoutChoice.Active());

    assertThat(outfit.loadoutId()).isNull();
    assertThat(outfit.chosenGone()).isFalse();
    assertThat(speed(outfit)).isEqualTo(FACTORY_SPEED);
    assertThat(known(outfit).source()).isEqualTo(DriveSource.FACTORY);
    assertThat(outfit.cargo()).isEqualTo(new OutfitCargo.AsType());
    assertThat(outfit.standIns()).isEmpty();
  }

  @Test
  void eachChoice_countsItsLoadout() {
    UUID marked = activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    UUID other = loadout(ship, "Other");

    assertThat(read(ship, new LoadoutChoice.Active()))
        .extracting(ShipOutfit::loadoutId, ShipOutfitServiceTest::speed)
        .containsExactly(marked, OTHER_SPEED);
    assertThat(read(ship, new LoadoutChoice.Stored(other)))
        .extracting(ShipOutfit::loadoutId, ShipOutfitServiceTest::speed)
        .containsExactly(other, FACTORY_SPEED);
    assertThat(read(ship, new LoadoutChoice.Default()))
        .extracting(ShipOutfit::loadoutId, ShipOutfitServiceTest::speed)
        .containsExactly(null, FACTORY_SPEED);
  }

  @Test
  void aChosenLoadoutTheShipDoesNotHave_isGone_andTheActiveOneCounts() {
    UUID marked = activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    UUID second = hangar.ship(member, parts.type).getId();
    UUID foreign = activated(loadout(second, "Elsewhere"));

    for (UUID chosen : List.of(foreign, UUID.randomUUID())) {
      Map<UUID, ShipOutfit> batch =
          outfits.read(
              Map.of(ship, new LoadoutChoice.Stored(chosen), second, new LoadoutChoice.Active()));
      assertThat(batch.get(second).loadoutId()).isEqualTo(foreign);
      ShipOutfit outfit = batch.get(ship);

      assertThat(outfit.chosenGone()).isTrue();
      assertThat(outfit.loadoutId()).isEqualTo(marked);
      assertThat(speed(outfit)).isEqualTo(OTHER_SPEED);
    }
  }

  @Test
  void onlyAMembersOwnMarkedShipsFlyWithAStoredLoadout() {
    activated(loadout(ship, "Marked"));
    UUID unmarked = hangar.ship(member, parts.type).getId();
    loadout(unmarked, "Never marked");
    UUID stranger = hangar.user("stranger").getId();

    assertThat(stored.withActiveLoadout(Set.of(ship, unmarked, UUID.randomUUID()), member.getId()))
        .containsExactly(ship);
    assertThat(stored.withActiveLoadout(Set.of(ship), stranger)).isEmpty();
    assertThat(stored.withActiveLoadout(Set.of(), member.getId())).isEmpty();
  }

  @Test
  void theShipOfAMembersLoadoutIsTold_andAForeignOneIsAbsentLikeAMissingOne() {
    UUID mine = loadout(ship, "Mine");
    UUID second = hangar.ship(member, parts.type).getId();
    UUID elsewhere = loadout(second, "Elsewhere");
    UUID foreign = foreignLoadout();

    assertThat(stored.shipsOf(Set.of(mine, elsewhere, foreign, UUID.randomUUID()), member.getId()))
        .containsOnly(Map.entry(mine, ship), Map.entry(elsewhere, second));
    assertThat(stored.shipsOf(Set.of(), member.getId())).isEmpty();
  }

  @Test
  void anotherMembersLoadoutAnswersLikeOneThatDoesNotExist() {
    UUID marked = activated(loadout(ship, "Marked"));
    UUID foreign = foreignLoadout();

    ShipOutfit answer = outfits.read(Map.of(ship, new LoadoutChoice.Stored(foreign))).get(ship);

    assertThat(answer)
        .isEqualTo(
            outfits.read(Map.of(ship, new LoadoutChoice.Stored(UUID.randomUUID()))).get(ship));
    assertThat(answer.chosenGone()).isTrue();
    assertThat(answer.loadoutId()).isEqualTo(marked);
  }

  @Test
  void aDormantLoadout_chosenOrActive_answersLikeTheDefaultOne() {
    UUID marked = activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    ShipOutfit factory = read(ship, new LoadoutChoice.Default());
    hangar.markConcept(parts.type);
    entityManager.flush();

    assertThat(read(ship, new LoadoutChoice.Active())).isEqualTo(factory);
    assertThat(read(ship, new LoadoutChoice.Stored(marked))).isEqualTo(factory);
  }

  @Test
  void anEmptyDriveSlot_fliesWithTheFactoryDrive_whichIsNamedAsStandingIn() {
    activated(loadout(ship, "Empty", entry(DRIVE, null), entry(SHIELD, null)));

    ShipOutfit outfit = read(ship, new LoadoutChoice.Active());

    assertThat(speed(outfit)).isEqualTo(FACTORY_SPEED);
    assertThat(known(outfit).estimates()).contains(DriveEstimate.EMPTY_LOADOUT_SLOT);
    assertThat(outfit.standIns())
        .containsExactly(
            new StandInPart(DRIVE, LoadoutSlotKind.QUANTUM_DRIVE, StandInReason.EMPTY_DRIVE_SLOT));
  }

  @Test
  void aPartThatNoLongerHolds_isNamedWithItsSlotItsKindAndTheReason() {
    activated(loadout(ship, "Stale", entry(DRIVE, otherDrive), entry(SHIELD, parts.otherShield)));
    parts.retire(otherDrive);
    parts.changePort(SHIELD, 3, parts.shield);

    ShipOutfit outfit = read(ship, new LoadoutChoice.Active());

    assertThat(speed(outfit)).isEqualTo(FACTORY_SPEED);
    assertThat(known(outfit).estimates()).contains(DriveEstimate.STALE_LOADOUT_ENTRY);
    assertThat(outfit.standIns())
        .containsExactlyInAnyOrder(
            new StandInPart(DRIVE, LoadoutSlotKind.QUANTUM_DRIVE, StandInReason.PART_RETIRED),
            new StandInPart(SHIELD, LoadoutSlotKind.SHIELD, StandInReason.PART_DOES_NOT_FIT));
  }

  @Test
  void aCraftedDrive_fliesAtItsCraftedSpeed() {
    new RecipeFixtures(context)
        .recipe(otherDrive, 1, null, BlueprintStatProperty.QUANTUM_SPEED.getPropertyKey());
    activated(
        loadout(
            ship,
            "Crafted",
            new SlotEntryRequest(
                DRIVE,
                otherDrive,
                Acquisition.CRAFTED,
                null,
                List.of(RecipeFixtures.quality(0, 1000)))));

    ShipOutfit outfit = read(ship, new LoadoutChoice.Active());

    assertThat(known(outfit).crafted()).isTrue();
    assertThat(speed(outfit)).isGreaterThan(OTHER_SPEED);
  }

  @Test
  void theTravelModel_readsTheSameDriveOfAnActiveLoadout() {
    activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    UUID empty = hangar.ship(member, parts.type).getId();
    activated(loadout(empty, "Empty", entry(DRIVE, null)));
    UUID bare = hangar.ship(member, parts.type).getId();

    for (UUID flown : List.of(ship, empty, bare)) {
      assertThat(drives.effectiveOf(List.of(new ShipDriveQuery(parts.type.getId(), flown, null))))
          .containsExactly(read(flown, new LoadoutChoice.Active()).drive());
    }
  }

  @Test
  void aRetiredDriveInAStoredLoadout_fliesWithTheFactoryDrive_andIsNamed() {
    activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    parts.retire(otherDrive);

    ShipDrive.Known flown =
        (ShipDrive.Known)
            drives
                .effectiveOf(List.of(new ShipDriveQuery(parts.type.getId(), ship, null)))
                .getFirst();

    assertThat(flown.source()).isEqualTo(DriveSource.FACTORY);
    assertThat(flown.values().driveSpeed()).isEqualTo(FACTORY_SPEED);
    assertThat(flown.estimates()).containsExactly(DriveEstimate.STALE_LOADOUT_ENTRY);
    assertThat(read(ship, new LoadoutChoice.Active()).standIns())
        .containsExactly(
            new StandInPart(DRIVE, LoadoutSlotKind.QUANTUM_DRIVE, StandInReason.PART_RETIRED));
  }

  @Test
  void freightGridsFollowTheDefaultOrTheSelectedModules() {
    stockModule(FRONT, 36.0, List.of(1.0, 4.0), CargoPurpose.FREIGHT);
    stockModule(REAR, 38.0, List.of(1.0, 8.0), CargoPurpose.FREIGHT);
    stockModule(MIDDLE, 8.0, List.of(2.0), CargoPurpose.CRAFTING);
    UUID bare = parts.moduleWithoutGrid("Bare module");
    FreightGrid front = new FreightGrid(36.0, List.of(1.0, 4.0));
    FreightGrid rear = new FreightGrid(38.0, List.of(1.0, 8.0));
    ShipOutfit changed =
        read(ship, new LoadoutChoice.Stored(loadout(ship, "Cargo", entry(REAR, bare))));

    assertThat(changed.freightGrids()).containsExactly(front);
    UUID type = parts.type.getId();
    assertThat(outfits.factoryGrids(Set.of(type)).get(type)).containsExactlyInAnyOrder(front, rear);
  }

  @Test
  void aRemovedCargoModule_leavesTheSumOfTheOthers_andUnchangedGridsAnswerAsTheType() {
    stockModule(FRONT, 36.0, List.of(1.0, 2.0, 4.0), CargoPurpose.FREIGHT);
    UUID rear = stockModule(REAR, 38.0, List.of(1.0, 8.0), CargoPurpose.FREIGHT);
    stockModule(MIDDLE, 5.0, List.of(16.0), CargoPurpose.FREIGHT);
    UUID bare = parts.moduleWithoutGrid("Bare module");
    OutfitCargo both = new OutfitCargo.Amount(74.0, List.of(1.0, 2.0, 4.0, 8.0));

    assertThat(cargo(entry(MIDDLE, bare))).isEqualTo(both);
    assertThat(cargo(entry(MIDDLE, bare), entry(REAR, rear))).isEqualTo(both);
    assertThat(cargo(entry(SHIELD, parts.otherShield))).isEqualTo(new OutfitCargo.AsType());
  }

  @Test
  void onlyTheFreightHoldCounts_andAModuleOfTheMember_whoseGridHasNoStatedUse_isUnknown() {
    stockModule(FRONT, 2.0, List.of(1.0), CargoPurpose.CRAFTING);
    stockModule(REAR, 12.0, List.of(1.0), CargoPurpose.FREIGHT);
    stockModule(MIDDLE, 32.0, List.of(), CargoPurpose.MINING);
    UUID bare = parts.moduleWithoutGrid("Bare module");
    UUID ore = cargoModule("Ore pod", 32.0, true, List.of());
    UUID crates = cargoModule("Crates", 8.0, false, List.of(1.0));
    OutfitCargo hold = new OutfitCargo.Amount(12.0, List.of(1.0));

    assertThat(cargo(entry(MIDDLE, bare))).isEqualTo(hold);
    assertThat(cargo(entry(MIDDLE, ore))).isEqualTo(hold);
    assertThat(cargo(entry(MIDDLE, crates))).isEqualTo(new OutfitCargo.Unknown());
    assertThat(cargo(entry(REAR, bare))).isEqualTo(new OutfitCargo.Amount(0.0, List.of()));
  }

  @Test
  void aGridThatDoesNotStateItsContainers_leavesTheSizesOpen() {
    stockModule(FRONT, 36.0, List.of(1.0), CargoPurpose.FREIGHT);
    stockModule(REAR, 12.0, List.of(1.0), CargoPurpose.FREIGHT);
    stockModule(MIDDLE, 8.0, null, CargoPurpose.FREIGHT);

    assertThat(cargo(entry(FRONT, parts.moduleWithoutGrid("Bare module"))))
        .isEqualTo(new OutfitCargo.Amount(20.0, null));
  }

  @Test
  void aModuleWhosePortsTheCatalogueDoesNotState_makesTheCargoUnknown() {
    parts.shipPort(null, FRONT, "Module", 1, parts.moduleWithoutGrid("Bare module"));
    UUID unstated = parts.item("Unstated module", "Module", 1);

    assertThat(cargo(entry(FRONT, unstated))).isEqualTo(new OutfitCargo.Unknown());
    assertThat(cargo(entry(FRONT, parts.moduleWithoutGrid("Other module"))))
        .isEqualTo(new OutfitCargo.AsType());
  }

  @Test
  void aFactoryGridTheCatalogueDoesNotKnow_makesAChangedCargoUnknown() {
    stockModule(FRONT, 36.0, List.of(1.0), CargoPurpose.FREIGHT);
    parts.unknownPart(parts.shipPort(null, "hold", "Cargo", 1, null));

    assertThat(cargo(entry(FRONT, parts.moduleWithoutGrid("Bare module"))))
        .isEqualTo(new OutfitCargo.Unknown());
    assertThat(cargo(entry(SHIELD, parts.otherShield))).isEqualTo(new OutfitCargo.AsType());
  }

  @Test
  void factoryOutfits_needOnlyTheHangarQuery() throws Exception {
    loadout(ship, "Unmarked", entry(DRIVE, otherDrive));
    UUID marked = hangar.ship(member, parts.type).getId();
    activated(loadout(marked, "Marked", entry(DRIVE, otherDrive)));
    Map<UUID, LoadoutChoice> ten = new HashMap<>();
    ten.put(ship, new LoadoutChoice.Active());
    ten.put(marked, new LoadoutChoice.Default());
    while (ten.size() < ShipOutfitReader.MAX_SHIPS) {
      ten.put(hangar.ship(member, parts.type).getId(), new LoadoutChoice.Active());
    }

    assertFactoryResolution(Map.of(ship, new LoadoutChoice.Active()));
    assertFactoryResolution(ten);
  }

  @Test
  void aMissingStoredLoadoutOnAnUnmarkedShip_fallsBackToFactory() {
    UUID missingShip = UUID.randomUUID();
    LoadoutChoice missing = new LoadoutChoice.Stored(UUID.randomUUID());

    assertThat(outfits.read(Map.of(ship, missing, missingShip, missing)))
        .containsOnlyKeys(ship)
        .extractingByKey(ship)
        .extracting(ShipOutfit::loadoutId, ShipOutfit::chosenGone, ShipOutfitServiceTest::speed)
        .containsExactly(null, true, FACTORY_SPEED);
  }

  @Test
  void tenShips_costNoMoreQueriesThanOne() throws Exception {
    Map<UUID, LoadoutChoice> ten = new HashMap<>();
    for (int number = 0; number < ShipOutfitReader.MAX_SHIPS; number++) {
      UUID flown = hangar.ship(member, parts.type).getId();
      UUID gun = parts.turretWith("Turret " + number, 2, "a", "b");
      ten.put(
          flown,
          new LoadoutChoice.Stored(
              loadout(flown, "Fit", entry(DRIVE, otherDrive), entry(NOSE, gun))));
    }
    UUID first = ten.keySet().iterator().next();
    Map<UUID, LoadoutChoice> one = Map.of(first, ten.get(first));
    queries(one);

    assertThat(queries(ten)).isEqualTo(queries(one));
    assertThat(outfits.read(ten)).hasSize(ShipOutfitReader.MAX_SHIPS);
  }

  @Test
  void theTravelModel_readsTheValuesOfTheDriveOnly() {
    activated(loadout(ship, "Marked", entry(DRIVE, otherDrive)));
    entityManager.flush();
    entityManager.clear();

    assertThat(resolver.resolve(Map.of(ship, new LoadoutChoice.Active()), DriveSlot::isDrive))
        .singleElement()
        .satisfies(resolved ->
            assertThat(resolved.parts())
                .extracting(part -> part.slot().path())
                .containsExactly(DRIVE));
  }

  @Test
  void moreThanTenShips_areRefused_andAShipTheHangarDoesNotHold_isLeftOut() {
    Map<UUID, LoadoutChoice> eleven = new HashMap<>();
    for (int number = 0; number <= ShipOutfitReader.MAX_SHIPS; number++) {
      eleven.put(UUID.randomUUID(), new LoadoutChoice.Active());
    }

    assertThatThrownBy(() -> outfits.read(eleven)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> outfits.cargoOf(eleven)).isInstanceOf(IllegalArgumentException.class);
    assertThat(
            outfits.read(
                Map.of(
                    ship,
                    new LoadoutChoice.Active(),
                    UUID.randomUUID(),
                    new LoadoutChoice.Active())))
        .containsOnlyKeys(ship);
    assertThat(outfits.read(Map.of())).isEmpty();
  }

  @Test
  void theAnswer_holdsNoNameNoteAcquisitionOrLink() {
    assertThat(Arrays.stream(ShipOutfit.class.getRecordComponents()).map(RecordComponent::getName))
        .containsExactly("loadoutId", "chosenGone", "drive", "cargo", "standIns", "freightGrids");
    assertThat(Arrays.stream(FreightGrid.class.getRecordComponents()).map(RecordComponent::getName))
        .containsExactly("capacityScu", "containerScu");
    assertThat(Arrays.stream(StandInPart.class.getRecordComponents()).map(RecordComponent::getName))
        .containsExactly("slot", "kind", "reason");
  }

  private void assertFactoryResolution(@NotNull Map<UUID, LoadoutChoice> choices) throws Exception {
    entityManager.flush();
    entityManager.clear();
    StatementCounter.Measured<List<ResolvedOutfit>> read =
        StatementCounter.measured(() -> resolver.resolve(choices, DriveSlot::isDrive));

    assertThat(read.statements()).isOne();
    assertThat(read.result())
        .extracting(outfit -> outfit.ship().shipId())
        .containsExactlyInAnyOrderElementsOf(choices.keySet());
    assertThat(read.result())
        .allSatisfy(outfit -> {
          assertThat(outfit.loadoutId()).isNull();
          assertThat(outfit.chosenGone()).isFalse();
          assertThat(outfit.parts()).isEmpty();
        });
  }

  private long queries(@NotNull Map<UUID, LoadoutChoice> choices) throws Exception {
    entityManager.flush();
    entityManager.clear();
    return StatementCounter.preparedBy(() -> outfits.read(choices));
  }

  private @NotNull ShipOutfit read(@NotNull UUID flown, @NotNull LoadoutChoice choice) {
    entityManager.flush();
    entityManager.clear();
    return outfits.read(Map.of(flown, choice)).get(flown);
  }

  private @NotNull OutfitCargo cargo(@NotNull SlotEntryRequest... entries) {
    UUID flown = hangar.ship(member, parts.type).getId();
    LoadoutChoice storedOutfit = new LoadoutChoice.Stored(loadout(flown, "Cargo", entries));
    OutfitCargo cargo = read(flown, storedOutfit).cargo();
    assertThat(outfits.cargoOf(Map.of(flown, storedOutfit)))
        .containsExactlyEntriesOf(Map.of(flown, cargo));
    return cargo;
  }

  private static @NotNull ShipDrive.Known known(@NotNull ShipOutfit outfit) {
    return (ShipDrive.Known) outfit.drive();
  }

  private static double speed(@NotNull ShipOutfit outfit) {
    return known(outfit).values().driveSpeed();
  }

  private @NotNull UUID loadout(
      @NotNull UUID onShip, @NotNull String name, @NotNull SlotEntryRequest... entries) {
    entityManager.flush();
    UUID id = loadouts.create(member.getId(), onShip, new LoadoutCreateRequest(name, null)).id();
    equipment.save(
        member.getId(), id, new LoadoutEquipmentRequest(0L, List.of(entries), null, List.of()));
    return id;
  }

  private @NotNull UUID foreignLoadout() {
    User other = hangar.member("other");
    UUID onShip = hangar.ship(other, parts.type).getId();
    entityManager.flush();
    return loadouts.create(other.getId(), onShip, new LoadoutCreateRequest("Foreign", null)).id();
  }

  private @NotNull UUID activated(@NotNull UUID loadout) {
    UUID onShip = entityManager.find(Loadout.class, loadout).getShipId();
    active.change(member.getId(), onShip, new ActiveLoadoutRequest(loadout, 0L));
    return loadout;
  }

  private @NotNull UUID drive(@NotNull String name, double speed) {
    UUID drive = parts.item(name, "QuantumDrive", 1);
    values.quantumDrive(drive, speed);
    return drive;
  }

  private @NotNull UUID stockModule(
      @NotNull String slot,
      double scu,
      @Nullable List<Double> containers,
      @NotNull CargoPurpose purpose) {
    UUID module = parts.item("Stock " + slot, "Module", 1);
    UUID grid = parts.item("Stock grid " + slot, "CargoGrid", 1);
    values.grid(grid, scu, false, containers);
    UUID port = parts.shipPort(null, slot, "Module", 1, module);
    parts.cargoPurpose(parts.shipPort(port, "grid", "CargoGrid", 1, grid), purpose);
    return module;
  }

  private @NotNull UUID cargoModule(
      @NotNull String name,
      double scu,
      @Nullable Boolean miningOnly,
      @Nullable List<Double> containers) {
    UUID module = parts.item(name, "Module", 1);
    UUID grid = parts.item(name + " grid", "CargoGrid", 1);
    values.grid(grid, scu, miningOnly, containers);
    parts.itemPortHolding(module, "grid", "CargoGrid", grid);
    return module;
  }
}

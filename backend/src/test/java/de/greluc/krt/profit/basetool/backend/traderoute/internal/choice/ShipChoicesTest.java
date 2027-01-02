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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.NoHoldReason;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.OwnShipChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.RouteLoadoutSummary;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipLoadoutChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipOutfitChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.ShipTypeChoice;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The ships a member can plan a route with (REQ-TRADE-017, REQ-TRADE-018). */
@ExtendWith(MockitoExtension.class)
class ShipChoicesTest {

  private static final UUID MEMBER = UUID.randomUUID();
  private static final ShipDrive KNOWN = TestDrives.known(TestDrives.TS_2);
  private static final ShipDrive ESTIMATED =
      new ShipDrive.Known(
          TestDrives.TS_2,
          null,
          DriveSource.FACTORY,
          false,
          Set.of(DriveEstimate.SUBSTITUTE_VALUES),
          null);

  @Mock private ShipTypeRepository shipTypes;
  @Mock private QuantumDriveCatalogue quantumDrives;
  @Mock private ShipDrives shipDrives;
  @Mock private MemberShips memberShips;
  @Mock private ShipOutfitReader outfits;
  @Mock private StoredLoadouts storedLoadouts;
  private ShipChoices choices;

  private final List<ShipType> capable = new ArrayList<>();
  private final List<MemberShip> hangar = new ArrayList<>();
  private final Map<UUID, Map<LoadoutChoice, ShipOutfit>> flownWith = new HashMap<>();
  private final Map<UUID, ShipDrive> factory = new HashMap<>();

  @BeforeEach
  void setUp() {
    choices =
        new ShipChoices(
            shipTypes,
            quantumDrives,
            shipDrives,
            memberShips,
            new HangarOutfits(outfits),
            storedLoadouts);
    when(quantumDrives.capableShipTypes()).thenReturn(Set.of(MEMBER));
    when(shipTypes.findAllById(Set.of(MEMBER))).thenReturn(capable);
    when(memberShips.shipsOf(MEMBER)).thenReturn(hangar);
    lenient()
        .when(outfits.read(any()))
        .thenAnswer(call -> {
          Map<UUID, LoadoutChoice> asked = call.getArgument(0);
          return asked.entrySet().stream()
              .collect(
                  Collectors.toMap(
                      Map.Entry::getKey,
                      ship -> flownWith.get(ship.getKey()).get(ship.getValue())));
        });
    when(shipDrives.effectiveOf(any()))
        .thenAnswer(call ->
            call.<List<ShipDriveQuery>>getArgument(0).stream()
                .map(query -> factory.getOrDefault(query.shipTypeId(), KNOWN))
                .toList());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aTypeIsOfferedWithItsHoldAndHowWellItsDriveIsKnown(boolean summary) {
    ShipType hull = type("Hull A", "64.9");
    ShipType drake = type("caterpillar", "576");
    ShipType gladius = type("Gladius", "0");
    ShipType withdrawn = type("Withdrawn", "10");
    withdrawn.setHidden(true);
    ShipType rover = type("Rover", "1");
    rover.setVehicleKind(ShipVehicleKind.GROUND_VEHICLE);
    factory.put(drake.getId(), ESTIMATED);
    factory.put(hull.getId(), new ShipDrive.Unknown());

    assertThat(choices.list(MEMBER, summary).types())
        .containsExactly(
            new ShipTypeChoice(drake.getId(), "caterpillar", null, 576, DriveKnowledge.ESTIMATED),
            new ShipTypeChoice(hull.getId(), "Hull A", null, 64, DriveKnowledge.UNKNOWN));
    assertThat(capable).contains(gladius, withdrawn, rover);
    verifyNoInteractions(storedLoadouts, outfits);
  }

  @Test
  void aHangarShipIsOfferedByTheHoldOfItsLoadoutAndNotItsTypes() {
    ShipType retaliator = type("Retaliator", "0");
    UUID modules = UUID.randomUUID();
    ShipOutfit active =
        new ShipOutfit(
            modules, false, KNOWN, new OutfitCargo.Amount(74, List.of(1.0, 8.0)), List.of());
    UUID withModules = ship(retaliator, "Bomber", active);
    flownWith.get(withModules).put(new LoadoutChoice.Stored(modules), active);
    UUID bare = ship(retaliator, null, new OutfitCargo.Amount(0, List.of()), KNOWN);
    UUID factoryFit = ship(retaliator, "Stock", new OutfitCargo.AsType(), ESTIMATED);
    ship(type("Hull A", "64"), "Hauler", new OutfitCargo.Unknown(), KNOWN);
    UUID bombs = UUID.randomUUID();
    flownWith
        .get(withModules)
        .put(
            new LoadoutChoice.Stored(bombs),
            outfit(new OutfitCargo.Amount(0, List.of()), new ShipDrive.Unknown()));
    flownWith
        .get(withModules)
        .put(new LoadoutChoice.Default(), outfit(new OutfitCargo.Unknown(), ESTIMATED));
    when(storedLoadouts.ofShips(flownWith.keySet(), MEMBER))
        .thenReturn(
            List.of(
                new StoredLoadout(bombs, withModules, "Bombs"),
                new StoredLoadout(modules, withModules, "Modules")));

    List<OwnShipChoice> own = choices.list(MEMBER, false).own();

    assertThat(own)
        .extracting(OwnShipChoice::name)
        .containsExactly("Bomber", "Hauler", null, "Stock");
    assertThat(own.get(0))
        .isEqualTo(
            new OwnShipChoice(
                withModules,
                retaliator.getId(),
                "Bomber",
                "Retaliator",
                null,
                new ShipOutfitChoice(74, false, null, DriveKnowledge.KNOWN),
                new ShipOutfitChoice(
                    0, false, NoHoldReason.CARGO_UNKNOWN, DriveKnowledge.ESTIMATED),
                List.of(
                    new ShipLoadoutChoice(
                        bombs,
                        "Bombs",
                        new ShipOutfitChoice(
                            0, false, NoHoldReason.NO_CARGO_IN_LOADOUT, DriveKnowledge.UNKNOWN)),
                    new ShipLoadoutChoice(
                        modules,
                        "Modules",
                        new ShipOutfitChoice(74, false, null, DriveKnowledge.KNOWN))),
                null));
    assertThat(own.get(1).loadouts()).isEmpty();
    assertThat(own.get(1).outfit().scu()).isEqualTo(64);
    assertThat(own.get(1).outfit().scuEstimated()).isTrue();
    assertThat(own.get(2).id()).isEqualTo(bare);
    assertThat(own.get(2).outfit().refusal()).isEqualTo(NoHoldReason.NO_CARGO_IN_LOADOUT);
    assertThat(own.get(3).id()).isEqualTo(factoryFit);
    assertThat(own.get(3).outfit().refusal()).isEqualTo(NoHoldReason.NO_CARGO);
    assertThat(own.get(3).outfit().drive()).isEqualTo(DriveKnowledge.ESTIMATED);
    verify(outfits, times(3)).read(any());
  }

  @Test
  void openingFortyShipsSkipsEightyStoredOutfitsAndSelectionReadsOnlyTheRequestedShip() {
    ShipType hull = type("Hull A", "64");
    List<StoredLoadout> stored = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      UUID id = ship(hull, "Ship " + index, new OutfitCargo.AsType(), KNOWN);
      for (String name : List.of("Trade", "Combat")) {
        StoredLoadout loadout = new StoredLoadout(UUID.randomUUID(), id, name);
        stored.add(loadout);
        flownWith
            .get(id)
            .put(
                new LoadoutChoice.Stored(loadout.id()),
                outfit(new OutfitCargo.AsType(), ESTIMATED));
      }
    }
    when(storedLoadouts.ofShips(flownWith.keySet(), MEMBER)).thenReturn(stored);

    List<OwnShipChoice> complete = choices.list(MEMBER, false).own();
    assertThat(complete).hasSize(40).allSatisfy(ship -> assertThat(ship.loadouts()).hasSize(2));
    verify(outfits, times(12)).read(any());
    clearInvocations(outfits);

    assertThat(choices.list(MEMBER, true).own())
        .hasSize(40)
        .allSatisfy(ship -> {
          assertThat(ship.loadoutSummary()).isEqualTo(new RouteLoadoutSummary(true));
          assertThat(ship.loadouts()).isEmpty();
          assertThat(ship.outfit()).isEqualTo(ship.defaultOutfit());
          assertThat(ship.outfit().scu()).isEqualTo(64);
        });
    verify(outfits, times(4)).read(any());
    verify(outfits, never()).cargoOf(any());

    MemberShip selected = hangar.getFirst();
    when(memberShips.findShown(selected.id(), MEMBER)).thenReturn(Optional.of(selected));
    when(shipTypes.findById(hull.getId())).thenReturn(Optional.of(hull));
    when(quantumDrives.supportOf(hull)).thenReturn(QuantumDriveSupport.KNOWN_PORT);
    when(storedLoadouts.ofShips(Set.of(selected.id()), MEMBER)).thenReturn(stored.subList(0, 2));
    OwnShipChoice detail = choices.detail(MEMBER, selected.id());
    assertThat(detail).isEqualTo(complete.getFirst());
    assertThat(detail.loadoutSummary()).isNull();
    assertThat(detail.loadouts())
        .extracting(ShipLoadoutChoice::name)
        .containsExactly("Trade", "Combat");
    assertThat(detail.loadouts())
        .allSatisfy(
            loadout -> assertThat(loadout.outfit().drive()).isEqualTo(DriveKnowledge.ESTIMATED));
    verify(outfits, times(3))
        .read(argThat(asked -> asked != null && asked.keySet().equals(Set.of(selected.id()))));
    verify(outfits, times(7)).read(any());
  }

  @Test
  void summaryKeepsActiveAndFactoryAndChecksAlternativesOnlyUntilOneHasRoom() {
    ShipType type = type("Retaliator", "0");
    UUID active = UUID.randomUUID();
    UUID selected =
        ship(
            type,
            "A",
            new ShipOutfit(active, false, KNOWN, new OutfitCargo.Amount(0, List.of()), List.of()));
    flownWith
        .get(selected)
        .put(new LoadoutChoice.Default(), outfit(new OutfitCargo.AsType(), ESTIMATED));
    UUID empty = ship(type, "B", new OutfitCargo.AsType(), KNOWN);
    StoredLoadout modules = new StoredLoadout(UUID.randomUUID(), selected, "Cargo");
    StoredLoadout bombs = new StoredLoadout(UUID.randomUUID(), empty, "Bombs");
    when(storedLoadouts.ofShips(Set.of(selected, empty), MEMBER))
        .thenReturn(
            List.of(
                new StoredLoadout(active, selected, "Active"), modules,
                new StoredLoadout(UUID.randomUUID(), selected, "Unused"), bombs));
    Map<UUID, LoadoutChoice> alternatives =
        Map.of(
            selected, new LoadoutChoice.Stored(modules.id()),
            empty, new LoadoutChoice.Stored(bombs.id()));
    when(outfits.cargoOf(alternatives))
        .thenReturn(
            Map.of(
                selected,
                new OutfitCargo.Amount(74, List.of(1.0)),
                empty,
                new OutfitCargo.AsType()));

    List<OwnShipChoice> own = choices.list(MEMBER, true).own();
    assertThat(own.getFirst().loadoutSummary()).isEqualTo(new RouteLoadoutSummary(true));
    assertThat(own.getFirst().outfit().refusal()).isEqualTo(NoHoldReason.NO_CARGO_IN_LOADOUT);
    assertThat(own.getFirst().defaultOutfit().refusal()).isEqualTo(NoHoldReason.NO_CARGO);
    assertThat(own.getFirst().defaultOutfit().drive()).isEqualTo(DriveKnowledge.ESTIMATED);
    assertThat(own.getLast().loadoutSummary()).isEqualTo(new RouteLoadoutSummary(false));
    verify(outfits, times(2)).read(any());
    verify(outfits).cargoOf(any());
  }

  @Test
  void onlyAFactoryPartThatMayChangeTheHoldMakesItAnEstimate() {
    UUID hauler = ship(type("Hull A", "64"), "Hauler", new OutfitCargo.AsType(), KNOWN);

    assertThat(estimatedWith(hauler, LoadoutSlotKind.MODULE)).isTrue();
    assertThat(estimatedWith(hauler, null)).isTrue();
    assertThat(estimatedWith(hauler, LoadoutSlotKind.QUANTUM_DRIVE)).isFalse();
    assertThat(estimatedWith(hauler, LoadoutSlotKind.SHIELD)).isFalse();
  }

  private boolean estimatedWith(UUID ship, @Nullable LoadoutSlotKind slot) {
    StandInPart part = new StandInPart("bay", slot, StandInReason.PART_RETIRED);
    flownWith
        .get(ship)
        .put(
            new LoadoutChoice.Active(),
            new ShipOutfit(null, false, KNOWN, new OutfitCargo.AsType(), List.of(part)));
    return choices.list(MEMBER, false).own().getFirst().outfit().scuEstimated();
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aLargeHangarIsReadInPartsAndAShipWithoutQuantumDriveIsLeftOut(boolean summary) {
    ShipType hull = type("Hull A", "64");
    for (int index = 0; index < 11; index++) {
      ship(hull, "ship " + index, new OutfitCargo.AsType(), KNOWN);
    }
    hangar.add(new MemberShip(UUID.randomUUID(), UUID.randomUUID(), "no quantum drive"));

    assertThat(choices.list(MEMBER, summary).own())
        .hasSize(11)
        .allSatisfy(ship -> assertThat(ship.loadoutSummary()).isNull())
        .allSatisfy(ship -> assertThat(ship.defaultOutfit()).isEqualTo(ship.outfit()));

    verify(outfits, times(2)).read(any());
    verify(outfits).read(argThat(asked -> asked != null && asked.size() == 1));
  }

  private UUID ship(ShipType type, @Nullable String name, OutfitCargo cargo, ShipDrive drive) {
    return ship(type, name, outfit(cargo, drive));
  }

  private UUID ship(ShipType type, @Nullable String name, ShipOutfit active) {
    UUID id = UUID.randomUUID();
    hangar.add(new MemberShip(id, type.getId(), name));
    flownWith.put(
        id,
        new HashMap<>(
            Map.of(new LoadoutChoice.Active(), active, new LoadoutChoice.Default(), active)));
    return id;
  }

  private static ShipOutfit outfit(OutfitCargo cargo, ShipDrive drive) {
    return new ShipOutfit(null, false, drive, cargo, List.of());
  }

  private ShipType type(String name, String scu) {
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setName(name);
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal(scu));
    capable.add(type);
    return type;
  }
}

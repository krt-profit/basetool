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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionShipLoadout;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The ships a route fleet can take from the crew board (REQ-TRADE-099, REQ-TRADE-102). */
class FleetBoardsTest {

  private static final UUID MISSION = UUID.randomUUID();
  private static final ShipDrive KNOWN = TestDrives.known(TestDrives.TS_2);

  private final List<RouteUnit> units = new ArrayList<>();
  private final List<ShipType> types = new ArrayList<>();
  private final Set<UUID> capable = new HashSet<>();
  private final Map<UUID, ShipOutfit> flownWith = new HashMap<>();
  private final List<Map<UUID, LoadoutChoice>> asked = new ArrayList<>();
  private final List<MissionShipLoadout> chosen = new ArrayList<>();
  private FleetBoards boards;

  @BeforeEach
  void setUp() {
    MissionRouteBoard missions = mock(MissionRouteBoard.class);
    when(missions.units(MISSION)).thenReturn(units);
    ShipTypeRepository shipTypes = mock(ShipTypeRepository.class);
    when(shipTypes.findAllById(any())).thenReturn(types);
    QuantumDriveCatalogue drives = mock(QuantumDriveCatalogue.class);
    when(drives.capableShipTypes()).thenReturn(capable);
    ShipOutfitReader outfits = mock(ShipOutfitReader.class);
    when(outfits.read(any()))
        .thenAnswer(call -> {
          Map<UUID, LoadoutChoice> ships = call.getArgument(0);
          asked.add(ships);
          Map<UUID, ShipOutfit> answer = new HashMap<>(flownWith);
          answer.keySet().retainAll(ships.keySet());
          return answer;
        });
    boards = new FleetBoards(missions, shipTypes, drives, outfits, _ -> chosen);
  }

  @Test
  void aUnitWithoutAShipOrWithOneTheToolDoesNotOfferCannotJoin() {
    ShipType withdrawn = type("64");
    withdrawn.setHidden(true);
    ShipType rover = type("1");
    rover.setVehicleKind(ShipVehicleKind.GROUND_VEHICLE);
    ShipType local = type("64");
    capable.remove(local.getId());
    unit(null, null, false);
    unit(withdrawn, null, false);
    unit(rover, null, false);
    unit(local, null, false);
    unit(type("0"), null, false);
    unit(type("64"), null, false);

    assertThat(boards.read(MISSION).ships())
        .extracting(FleetShip::obstacle)
        .containsExactly(
            FleetObstacle.NO_SHIP,
            FleetObstacle.NOT_OFFERED,
            FleetObstacle.NOT_OFFERED,
            FleetObstacle.NO_QUANTUM_DRIVE,
            FleetObstacle.NO_CARGO,
            null);
  }

  @Test
  void aHangarShipCountsWithTheLoadoutOfTheMissionAndAsItsTypeOnceTheOwnerLeft() {
    ShipType retaliator = type("10");
    UUID staying = hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0)));
    UUID leaving = hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0)));
    LoadoutChoice forTheMission = new LoadoutChoice.Stored(UUID.randomUUID());
    unit(retaliator, staying, forTheMission);
    unit(retaliator, leaving, false);

    List<FleetShip> ships = boards.read(MISSION).ships();

    assertThat(ships.getFirst().scu()).isEqualTo(74);
    assertThat(ships.getFirst().hangarShipId()).isEqualTo(staying);
    assertThat(ships.getFirst().entry(null, 0, null).hangarShipId()).isNull();
    assertThat(ships.getLast().scu()).isEqualTo(10);
    assertThat(ships.getLast().hangarShipId()).isNull();
    assertThat(ships.getLast().values()).isNull();
    assertThat(asked).singleElement().isEqualTo(Map.of(staying, forTheMission));
  }

  @Test
  void aShipInTwoUnitsFliesEachWithTheLoadoutChosenThere() {
    ShipType retaliator = type("10");
    UUID ship = hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0)));
    LoadoutChoice stored = new LoadoutChoice.Stored(UUID.randomUUID());
    unit(retaliator, ship, true);
    unit(retaliator, ship, stored);
    unit(retaliator, ship, true);

    assertThat(boards.read(MISSION).ships())
        .extracting(FleetShip::hangarShipId)
        .containsExactly(ship, ship, ship);
    assertThat(asked)
        .containsExactly(Map.of(ship, new LoadoutChoice.Active()), Map.of(ship, stored));
  }

  @Test
  void aCrewBoardWithManyShipsIsReadInParts() {
    ShipType hull = type("64");
    IntStream.rangeClosed(0, ShipOutfitReader.MAX_SHIPS)
        .forEach(_ -> unit(hull, hangarShip(new OutfitCargo.AsType()), true));

    assertThat(boards.read(MISSION).ships()).hasSize(ShipOutfitReader.MAX_SHIPS + 1);
    assertThat(asked).extracting(Map::size).containsExactly(ShipOutfitReader.MAX_SHIPS, 1);
  }

  @Test
  void aPlanFitsTheShipOnlyWhileItsHoldBoxesAndOwnDriveAreTheSame() {
    unit(type("10"), hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0))), true);
    FleetShip ship = boards.read(MISSION).ships().getFirst();
    RouteShipEntry planned = ship.entry(500L, 4, null);
    RouteShipValues values = Objects.requireNonNull(planned.values());

    assertThat(ship.isIn(planned)).isTrue();
    assertThat(ship.isIn(planned.withValues(values.withDrive(null)))).isFalse();
    assertThat(
            ship.isIn(
                planned.withValues(
                    new RouteShipValues(73, values.containerSizes(), false, values.drive()))))
        .isFalse();
    assertThat(
            ship.isIn(
                planned.withValues(new RouteShipValues(74, List.of(1), false, values.drive()))))
        .isFalse();
    assertThat(ship.member(planned))
        .returns(500L, FleetMember::startingCapital)
        .returns(4, FleetMember::reservedScu);
  }

  @Test
  void aDriveChosenForThePlanDoesNotMakeTheShipAnotherOne() {
    unit(type("10"), hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0))), true);
    FleetShip ship = boards.read(MISSION).ships().getFirst();
    RouteShipEntry planned = ship.entry(null, 0, UUID.randomUUID());
    RouteShipValues values = Objects.requireNonNull(planned.values());

    assertThat(ship.isIn(planned.withValues(values.withDrive(null)))).isTrue();
  }

  @Test
  void aDriveOfAnotherGameVersionWithTheSameValuesIsTheSameShip() {
    unit(type("10"), hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0))), true);
    FleetShip ship = boards.read(MISSION).ships().getFirst();
    RouteShipEntry planned = ship.entry(null, 0, null);
    RouteShipValues values = Objects.requireNonNull(planned.values());
    RouteShipDrive own = Objects.requireNonNull(values.drive());
    RouteShipValues older =
        values.withDrive(
            new RouteShipDrive(
                own.itemId(), own.source(), own.crafted(), own.estimates(), own.values(), "4.9.0"));

    assertThat(ship.isIn(planned.withValues(older))).isTrue();
    assertThat(ship.fliesLike(older)).isTrue();
  }

  @Test
  void theSameDriveOnceItsStaleEntryIsRemovedIsTheSameShip() {
    unit(type("10"), hangarShip(new OutfitCargo.Amount(74, List.of(1.0, 8.0))), true);
    FleetShip ship = boards.read(MISSION).ships().getFirst();
    RouteShipEntry planned = ship.entry(null, 0, null);
    RouteShipValues values = Objects.requireNonNull(planned.values());
    RouteShipDrive own = Objects.requireNonNull(values.drive());
    RouteShipValues standingIn =
        values.withDrive(
            new RouteShipDrive(
                own.itemId(),
                DriveSource.LOADOUT,
                own.crafted(),
                Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
                own.values(),
                own.gameVersion()));
    RouteShipValues anotherItem =
        values.withDrive(
            new RouteShipDrive(
                UUID.randomUUID(),
                own.source(),
                own.crafted(),
                own.estimates(),
                own.values(),
                own.gameVersion()));

    assertThat(ship.isIn(planned.withValues(standingIn))).isTrue();
    assertThat(ship.fliesLike(standingIn)).isTrue();
    assertThat(ship.isIn(planned.withValues(anotherItem))).isFalse();
    assertThat(ship.fliesLike(anotherItem)).isFalse();
  }

  @Test
  void currentFleetKeepsTheInstalledGridsOffThePublicEntry() {
    var cargo = new OutfitCargo.Amount(16, List.of(1.0, 8.0));
    var grids = List.of(new FreightGrid(8, List.of(8.0)), new FreightGrid(8, List.of(1.0)));
    UUID id = hangarShip(cargo);
    flownWith.put(id, new ShipOutfit(UUID.randomUUID(), false, KNOWN, cargo, List.of(), grids));
    unit(type("16"), id, true);

    FleetShip ship = boards.read(MISSION).ships().getFirst();
    assertThat(ship.grids()).isEqualTo(new ShipGrids(false, false, grids));
    RouteShipEntry entry = ship.entry(null, 0, null);
    assertThat(entry.hangarShipId()).isNull();
    assertThat(entry.loadout()).isNull();
    assertThat(entry.values()).isEqualTo(ship.values());
  }

  private ShipType type(String scu) {
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Type " + types.size());
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal(scu));
    types.add(type);
    capable.add(type.getId());
    return type;
  }

  private UUID hangarShip(OutfitCargo cargo) {
    UUID id = UUID.randomUUID();
    flownWith.put(id, new ShipOutfit(null, false, KNOWN, cargo, List.of()));
    return id;
  }

  private void unit(@Nullable ShipType type, @Nullable UUID hangarShip, boolean ownerOnRoster) {
    unit(type, hangarShip, ownerOnRoster ? new LoadoutChoice.Active() : null);
  }

  private void unit(
      @Nullable ShipType type, @Nullable UUID hangarShip, @Nullable LoadoutChoice choice) {
    UUID id = UUID.randomUUID();
    if (hangarShip != null && choice != null) {
      chosen.add(new MissionShipLoadout(id, hangarShip, choice));
    }
    units.add(
        new RouteUnit(
            id,
            "Unit " + units.size(),
            type == null ? null : type.getId(),
            hangarShip,
            null,
            false));
  }
}

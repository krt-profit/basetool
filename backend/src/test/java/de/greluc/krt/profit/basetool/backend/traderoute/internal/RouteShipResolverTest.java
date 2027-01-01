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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The ships a request may fly with, and why others are refused (REQ-TRADE-017, REQ-TRADE-018). */
@ExtendWith(MockitoExtension.class)
class RouteShipResolverTest {

  private static final UUID MEMBER = UUID.randomUUID();
  private static final int CAPACITY = 96;
  private static final ShipDrive UNKNOWN = new ShipDrive.Unknown();
  private static final ShipDrive KNOWN = TestDrives.known(TestDrives.TS_2);

  @Mock private ShipTypeRepository shipTypes;
  @Mock private ShipRepository hangarShips;
  @Mock private QuantumDriveCatalogue quantumDrives;
  @Mock private ShipDrives shipDrives;
  @Mock private StoredLoadouts storedLoadouts;
  @Mock private ShipOutfitReader outfits;

  private RouteShipResolver resolver;

  private ShipType type;

  @BeforeEach
  void setUp() {
    type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(new BigDecimal("96.7"));
    lenient().when(shipTypes.findById(type.getId())).thenReturn(Optional.of(type));
    lenient().when(quantumDrives.supportOf(type)).thenReturn(QuantumDriveSupport.KNOWN_PORT);
    drives(_ -> KNOWN);
    lenient().when(outfits.read(any())).thenAnswer(call -> unchanged(call.getArgument(0)));
    resolver =
        new RouteShipResolver(
            shipTypes,
            hangarShips,
            quantumDrives,
            shipDrives,
            new RouteShipOutfits(storedLoadouts, outfits));
  }

  @Test
  @DisplayName("a catalogue ship uses complete default freight grids and the reported dock flag")
  void catalogueShipCarriesGridEvidence() {
    type.setIsLoadingDock(false);
    type.setCargoContainerScu(List.of(0.125, 1.0, 16.0));
    UUID id = type.getId();
    when(outfits.factoryGrids(Set.of(id)))
        .thenReturn(
            Map.of(
                id,
                List.of(
                    new FreightGrid(64.0, List.of(0.125, 1.0, 16.0)),
                    new FreightGrid(32.0, List.of(1.0)))));
    assertThat(ships(ofType(id, null)).getFirst().packing())
        .isEqualTo(
            new RoutePacking(
                RoutePacking.Hold.CURRENT,
                false,
                List.of(1, 16),
                List.of(
                    new RoutePacking.Grid(64, List.of(1, 16)),
                    new RoutePacking.Grid(32, List.of(1)))));
    type.setScu(BigDecimal.valueOf(128));
    assertThat(ships(ofType(id, null)).getFirst().packing().grids()).isEmpty();
  }

  @Test
  @DisplayName("a flight summary does not reload the factory grid catalogue")
  void descriptionsNeedNoFactoryGrids() {
    var defaults = new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null);
    for (int count = 0; count < 10; count++) {
      var entry = new RouteShipEntry(null, null, hangarShip(MEMBER), null, 0, null, defaults, null);
      assertThat(resolver.describe(List.of(entry), MEMBER)).hasSize(1);
    }
    verify(outfits, never()).factoryGrids(any());
  }

  @Test
  @DisplayName("only current mission evidence supplies grids for a frozen ship")
  void frozenShipAndMissionGrids() {
    type.setScu(BigDecimal.valueOf(16));
    type.setContainerSizes(List.of(1, 8));
    type.setCargoContainerScu(List.of(1.0, 8.0));
    var grids = List.of(new FreightGrid(8, List.of(8.0)), new FreightGrid(8, List.of(1.0)));
    when(outfits.factoryGrids(Set.of(type.getId()))).thenReturn(Map.of(type.getId(), grids));
    FlyingShip current =
        resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER, Set.of()).getFirst();
    RouteShipValues values = current.described().values();
    var entries =
        List.of(new RouteShipEntry(type.getId(), null, null, null, 0, null, null, values));
    FlyingShip frozen = resolver.resolve(entries, MEMBER, Set.of()).getFirst();
    assertThat(frozen.ship().packing().hold()).isEqualTo(RoutePacking.Hold.FROZEN);
    assertThat(frozen.ship().packing().grids()).isEmpty();
    var mission =
        resolver
            .resolve(entries, MEMBER, Set.of(), Map.of(0, new ShipGrids(false, false, grids)))
            .getFirst();
    assertThat(mission.ship().packing().grids())
        .hasSize(2)
        .isEqualTo(current.ship().packing().grids());
    assertThat(mission.described()).isEqualTo(frozen.described());
    verify(outfits).factoryGrids(Set.of(type.getId()));
  }

  @Test
  @DisplayName("a hangar ship flies with the drive and the hold of its loadout")
  void aHangarShipFliesWithItsLoadout() {
    UUID shipId = hangarShip(MEMBER);
    UUID loadout = UUID.randomUUID();
    when(storedLoadouts.shipsOf(Set.of(loadout), MEMBER)).thenReturn(Map.of(loadout, shipId));
    ShipDrive.Known beacon = TestDrives.known(TestDrives.BEACON);
    outfit(
        shipId,
        new ShipOutfit(
            loadout,
            false,
            beacon,
            new OutfitCargo.Amount(240.5, List.of(0.125, 1.0, 32.0)),
            List.of()));

    FlyingShip ship =
        resolver.resolve(List.of(stored(shipId, loadout)), MEMBER, Set.of()).getFirst();

    assertThat(ship.ship()).isEqualTo(new RouteShip(type.getId(), 240, null, true, List.of(1, 32)));
    assertThat(ship.drive()).isEqualTo(TestDrives.BEACON);
    assertThat(ship.described().loadout())
        .isEqualTo(new RouteJobLoadout(loadout, false, List.of()));
    verify(outfits).read(Map.of(shipId, new LoadoutChoice.Stored(loadout)));
  }

  @Test
  @DisplayName("without a choice the active loadout counts, and the default one can be picked")
  void theActiveLoadoutIsPreset() {
    UUID preset = hangarShip(MEMBER);
    UUID factory = hangarShip(MEMBER);
    RouteShipLoadout none = new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null);

    resolver.resolve(
        List.of(
            fromHangar(preset), new RouteShipEntry(null, null, factory, null, 0, null, none, null)),
        MEMBER,
        Set.of());

    verify(outfits)
        .read(Map.of(preset, new LoadoutChoice.Active(), factory, new LoadoutChoice.Default()));
  }

  @Test
  @DisplayName("a loadout of another ship of the member is refused before any loadout is read")
  void aLoadoutOfAnotherShipIsRefused() {
    UUID shipId = hangarShip(MEMBER);
    UUID foreign = UUID.randomUUID();
    when(storedLoadouts.shipsOf(Set.of(foreign), MEMBER))
        .thenReturn(Map.of(foreign, UUID.randomUUID()));

    assertThatThrownBy(() -> resolver.resolve(List.of(stored(shipId, foreign)), MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/loadout/loadoutId", foreign))
        .hasMessage("error.traderoute.unknown.loadout");
    verify(outfits, never()).read(any());
  }

  @Test
  @DisplayName("another member's ship is refused before anything is read of its loadouts")
  void nothingIsReadOfAForeignShip() {
    UUID foreign = hangarShip(UUID.randomUUID());
    UUID loadout = UUID.randomUUID();
    lenient().when(storedLoadouts.shipsOf(any(), any())).thenReturn(Map.of(loadout, foreign));

    assertThatThrownBy(() -> resolver.resolve(List.of(stored(foreign, loadout)), MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/hangarShipId", foreign));
    verifyNoInteractions(storedLoadouts, outfits);
  }

  @Test
  @DisplayName("a chosen loadout that is gone is named, with the one that counts instead")
  void aGoneLoadoutIsNamed() {
    UUID shipId = hangarShip(MEMBER);
    UUID active = UUID.randomUUID();
    outfit(shipId, new ShipOutfit(active, true, KNOWN, new OutfitCargo.AsType(), List.of()));

    assertThat(loadoutOf(stored(shipId, UUID.randomUUID())))
        .isEqualTo(new RouteJobLoadout(active, true, List.of()));
  }

  @Test
  @DisplayName("cargo modules give a ship a hold its type does not have")
  void cargoModulesGiveAHold() {
    type.setScu(null);
    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Amount(72, null)));

    assertThat(ships(fromHangar(shipId)).getFirst())
        .isEqualTo(new RouteShip(type.getId(), 72, null, true, List.of()));
  }

  @Test
  @DisplayName("a loadout without a hold is refused with its reason")
  void aLoadoutWithoutAHoldIsRefused() {
    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Amount(0, List.of())));

    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(shipId)), MEMBER, Set.of()))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.ship.noCargoInLoadout");
  }

  @Test
  @DisplayName("explicit values count instead of what the catalogue says about the type")
  void explicitValuesReplaceTheTypes() {
    type.setScu(null);
    type.setHidden(true);
    ShipDrive.Known crafted =
        new ShipDrive.Known(
            TestDrives.BEACON,
            UUID.randomUUID(),
            DriveSource.LOADOUT,
            true,
            Set.of(DriveEstimate.EMPTY_LOADOUT_SLOT),
            "4.10.0");
    RouteShipValues values =
        new RouteShipValues(72, List.of(1, 8), true, RouteShipDrive.of(crafted));

    FlyingShip ship = resolver.resolve(List.of(copied(values, null)), MEMBER, Set.of()).getFirst();

    assertThat(ship.ship())
        .isEqualTo(
            new RouteShip(
                type.getId(),
                62,
                null,
                true,
                List.of(1, 8),
                new RoutePacking(RoutePacking.Hold.ESTIMATED, null, null, List.of())));
    assertThat(ship.known()).isEqualTo(crafted);
    assertThat(ship.described()).isEqualTo(new RouteJobShip(type.getId(), null, 62, values, null));
    verifyNoInteractions(quantumDrives, outfits);
  }

  @Test
  @DisplayName(
      "a drive chosen for a copied ship wins over its own, and an unknown one stays unknown")
  void theDriveOfACopiedShip() {
    RouteShipValues values = new RouteShipValues(72, List.of(), false, null);

    assertThat(resolver.resolve(List.of(copied(values, null)), MEMBER, Set.of()).getFirst().known())
        .isNull();
    assertThat(
            resolver
                .resolve(List.of(copied(values, UUID.randomUUID())), MEMBER, Set.of())
                .getFirst()
                .known())
        .isEqualTo(KNOWN);
  }

  @Test
  @DisplayName("only the member's own hangar ships are owned")
  void aGoneOrForeignHangarShipIsNotOwned() {
    UUID own = hangarShip(MEMBER);
    UUID foreign = hangarShip(UUID.randomUUID());

    assertThat(
            resolver.ownedShips(
                List.of(
                    fromHangar(own),
                    fromHangar(foreign),
                    fromHangar(UUID.randomUUID()),
                    ofType(type.getId(), null)),
                MEMBER))
        .containsExactly(own);
  }

  @Test
  @DisplayName("a ship has no room when its loadout leaves none or less than it keeps free")
  void shipsWithoutRoomAreFound() {
    UUID empty = hangarShip(MEMBER);
    UUID small = hangarShip(MEMBER);
    UUID enough = hangarShip(MEMBER);
    Map<UUID, ShipOutfit> found =
        Map.of(
            empty, carrying(new OutfitCargo.Amount(0, List.of())),
            small, carrying(new OutfitCargo.Amount(9, List.of(1.0))),
            enough, carrying(new OutfitCargo.Amount(10, List.of(1.0))));
    doReturn(found).when(outfits).read(any());

    assertThat(
            resolver.shipsWithoutRoom(
                List.of(
                    fromHangar(empty),
                    reserving(small, 10),
                    reserving(enough, 10),
                    ofType(type.getId(), null)),
                MEMBER))
        .containsExactlyInAnyOrder(empty, small);
  }

  @Test
  @DisplayName("a grid of unknown capacity leaves the type's hold, marked as an estimate")
  void anUnknownGridLeavesTheTypesHold() {
    type.setContainerSizes(List.of(1, 8));
    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Unknown()));

    assertThat(ships(fromHangar(shipId)).getFirst())
        .isEqualTo(
            new RouteShip(
                type.getId(),
                CAPACITY,
                null,
                true,
                List.of(1, 8),
                new RoutePacking(RoutePacking.Hold.ESTIMATED, null, null, List.of())));
    assertThat(
            resolver
                .resolve(List.of(fromHangar(shipId)), MEMBER, Set.of())
                .getFirst()
                .described()
                .values()
                .scuEstimated())
        .isTrue();
  }

  @Test
  @DisplayName("a capacity nothing states is refused as unknown, not as missing")
  void anUnknownCapacityIsRefusedAsUnknown() {
    type.setScu(null);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN, "error.traderoute.ship.cargoUnknown");

    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Unknown()));
    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(shipId)), MEMBER, Set.of()))
        .hasMessage("error.traderoute.ship.cargoUnknown");
  }

  @Test
  @DisplayName("a hold that takes no container is none, one whose containers are not known is one")
  void aHoldThatTakesNoContainerIsNone() {
    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Amount(20, List.of(0.125))));
    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(shipId)), MEMBER, Set.of()))
        .hasMessage("error.traderoute.ship.noCargoInLoadout");

    outfit(shipId, carrying(new OutfitCargo.Amount(20, null)));
    assertThat(ships(fromHangar(shipId)).getFirst().plannedScu()).isEqualTo(20);
  }

  @Test
  @DisplayName("the reserve is held against the loadout's hold")
  void theReserveIsHeldAgainstTheLoadoutsHold() {
    UUID shipId = hangarShip(MEMBER);
    outfit(shipId, carrying(new OutfitCargo.Amount(20, null)));

    assertThat(ships(reserving(shipId, 20)).getFirst().plannedScu()).isZero();
    assertThatThrownBy(() -> resolver.resolve(List.of(reserving(shipId, 21)), MEMBER, Set.of()))
        .hasMessage("error.traderoute.ship.reserveAboveCapacity");
  }

  @Test
  @DisplayName("only stand-ins that change the route are named, a chosen drive's slot not")
  void onlyStandInsThatChangeTheRouteAreNamed() {
    UUID shipId = hangarShip(MEMBER);
    StandInPart drive =
        new StandInPart("d", LoadoutSlotKind.QUANTUM_DRIVE, StandInReason.EMPTY_DRIVE_SLOT);
    StandInPart module = new StandInPart("m", LoadoutSlotKind.MODULE, StandInReason.PART_RETIRED);
    StandInPart shield = new StandInPart("s", LoadoutSlotKind.SHIELD, StandInReason.PART_RETIRED);
    StandInPart former = new StandInPart("f", null, StandInReason.PART_DOES_NOT_FIT);
    outfit(
        shipId,
        new ShipOutfit(
            null,
            false,
            TestDrives.known(TestDrives.BEACON),
            new OutfitCargo.AsType(),
            List.of(drive, module, shield, former)));
    RouteShipEntry choosing =
        new RouteShipEntry(null, null, shipId, UUID.randomUUID(), 0, null, null, null);

    assertThat(loadoutOf(fromHangar(shipId)).standIns()).containsExactly(drive, module, former);
    assertThat(loadoutOf(choosing).standIns()).containsExactly(module, former);
    assertThat(resolver.resolve(List.of(choosing), MEMBER, Set.of()).getFirst().drive())
        .isEqualTo(TestDrives.TS_2);
  }

  private RouteJobLoadout loadoutOf(RouteShipEntry entry) {
    return Objects.requireNonNull(
        resolver.resolve(List.of(entry), MEMBER, Set.of()).getFirst().described().loadout());
  }

  private void outfit(UUID shipId, ShipOutfit outfit) {
    lenient().doReturn(Map.of(shipId, outfit)).when(outfits).read(any());
  }

  private static ShipOutfit carrying(OutfitCargo cargo) {
    return new ShipOutfit(null, false, KNOWN, cargo, List.of());
  }

  private static RouteShipEntry stored(UUID shipId, UUID loadout) {
    return new RouteShipEntry(
        null,
        null,
        shipId,
        null,
        0,
        null,
        new RouteShipLoadout(RouteLoadoutKind.STORED, loadout),
        null);
  }

  private static RouteShipEntry reserving(UUID shipId, int scu) {
    return new RouteShipEntry(null, null, shipId, null, scu, null, null, null);
  }

  @Test
  @DisplayName("a count stands for that many identical ships, each with the entry's values")
  void aCountStandsForIdenticalShips() {
    RouteShipEntry entry = new RouteShipEntry(type.getId(), 3, null, null, 10, 5_000L, null, null);

    List<RouteShip> ships = ships(entry);

    RouteShip each = new RouteShip(type.getId(), CAPACITY - 10, 5_000L, true, List.of());
    assertThat(ships).containsExactly(each, each, each);
    assertThat(each.plannedScu()).isEqualTo(86);
  }

  @Test
  @DisplayName("a type several entries name is asked for its quantum drive once")
  void aRepeatedTypeIsAskedForItsDriveOnce() {
    UUID shipId = hangarShip(MEMBER);

    resolver.resolve(
        List.of(ofType(type.getId(), null), ofType(type.getId(), null), fromHangar(shipId)),
        MEMBER,
        Set.of());

    verify(quantumDrives).supportOf(type);
  }

  @Test
  @DisplayName("the member's own hangar ship flies as its type, though the pickers dropped it")
  void anOwnHangarShipFliesAsItsType() {
    type.setHidden(true);
    UUID shipId = hangarShip(MEMBER);

    assertThat(ships(fromHangar(shipId)))
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.shipTypeId()).isEqualTo(type.getId());
          assertThat(ship.plannedScu()).isEqualTo(CAPACITY);
        });
  }

  @Test
  @DisplayName("another member's hangar ship answers like one that does not exist")
  void aForeignHangarShipIsUnknown() {
    UUID foreign = hangarShip(UUID.randomUUID());
    UUID missing = UUID.randomUUID();

    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(foreign)), MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/hangarShipId", foreign))
        .hasMessage("error.traderoute.unknown.hangarShip");
    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(missing)), MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/hangarShipId", missing))
        .hasMessage("error.traderoute.unknown.hangarShip");
  }

  @Test
  @DisplayName("a ship type that does not exist is unknown")
  void aMissingTypeIsUnknown() {
    UUID missing = UUID.randomUUID();
    when(shipTypes.findById(missing)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> resolver.resolve(List.of(ofType(missing, null)), MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/shipTypeId", missing))
        .hasMessage("error.traderoute.unknown.shipType");
  }

  @Test
  @DisplayName("a type the pickers do not offer is refused")
  void aHiddenTypeIsRefused() {
    type.setHidden(true);

    refuses(TradeRouteProblemCode.TRADE_ROUTE_SHIP_NOT_OFFERED, "error.traderoute.ship.notOffered");
  }

  @Test
  @DisplayName(
      "a type standing in for a lost hangar ship flies on when only the pickers dropped it")
  void aHiddenTypeStandsInWhileItsValuesAreKnown() {
    type.setHidden(true);

    assertThat(standingIn()).hasSize(1);
  }

  @Test
  @DisplayName("a stand-in that left the pickers is refused for what is unknown about it")
  void aHiddenStandInIsRefusedForWhatIsUnknown() {
    type.setHidden(true);
    drives(_ -> UNKNOWN);
    refusesStandIn(TradeRouteProblemCode.TRADE_ROUTE_DRIVE_UNKNOWN);

    type.setHidden(false);
    assertThat(standingIn()).hasSize(1);

    type.setHidden(true);
    drives(_ -> KNOWN);
    type.setScu(null);
    refusesStandIn(TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN);
  }

  private List<FlyingShip> standingIn() {
    return resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER, Set.of(0));
  }

  private void refusesStandIn(TradeRouteProblemCode code) {
    assertThatThrownBy(this::standingIn)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(code));
  }

  @ParameterizedTest
  @EnumSource(value = ShipVehicleKind.class, mode = EnumSource.Mode.EXCLUDE, names = "SPACESHIP")
  @DisplayName("a vehicle that is no spaceship is refused")
  void anotherVehicleIsRefused(ShipVehicleKind kind) {
    type.setVehicleKind(kind);

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_SPACESHIP, "error.traderoute.ship.noSpaceship");
  }

  @Test
  @DisplayName("a type without a quantum drive is refused")
  void aTypeWithoutAQuantumDriveIsRefused() {
    when(quantumDrives.supportOf(type)).thenReturn(QuantumDriveSupport.NONE);

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_QUANTUM_DRIVE,
        "error.traderoute.ship.noQuantumDrive");
  }

  @Test
  @DisplayName("a type of unknown cargo space is refused as unknown")
  void aTypeOfUnknownCargoSpaceIsRefusedAsUnknown() {
    type.setScu(null);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN, "error.traderoute.ship.cargoUnknown");

    type.setIsMining(true);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN, "error.traderoute.ship.cargoUnknown");
  }

  @Test
  @DisplayName("a type without cargo space, or with an ore hold only, is refused")
  void aTypeWithoutCargoSpaceIsRefused() {
    type.setScu(BigDecimal.ZERO);
    refuses(TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "error.traderoute.ship.noCargo");

    type.setScu(new BigDecimal("32"));
    type.setIsMining(true);
    refuses(TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "error.traderoute.ship.noCargo");

    type.setIsCargo(true);
    assertThat(resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER, Set.of())).hasSize(1);
  }

  @Test
  @DisplayName("a complete freight total wins over UEX's cargo, an incomplete one does not")
  void aCompleteFreightTotalWins() {
    type.setScu(new BigDecimal("120"));
    type.setFreightScu(new BigDecimal("96"));
    type.setFreightComplete(false);
    assertThat(ships(ofType(type.getId(), null)).getFirst().plannedScu()).isEqualTo(120);

    type.setFreightComplete(true);
    assertThat(ships(ofType(type.getId(), null)).getFirst().plannedScu()).isEqualTo(96);
  }

  @Test
  @DisplayName("a mining ship with a complete freight total flies with it")
  void aMiningShipWithAFreightGridFlies() {
    type.setIsMining(true);
    type.setScu(new BigDecimal("400"));
    type.setFreightScu(new BigDecimal("32"));
    type.setFreightComplete(true);

    assertThat(ships(ofType(type.getId(), null)).getFirst().plannedScu()).isEqualTo(32);
  }

  @Test
  @DisplayName("a complete freight total of 0 means no cargo space, whatever UEX states")
  void aCompleteFreightTotalOfZeroIsRefused() {
    type.setFreightScu(BigDecimal.ZERO);
    type.setFreightComplete(true);

    refuses(TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "error.traderoute.ship.noCargo");
  }

  @Test
  @DisplayName("an installed total is no cargo space, and a confirmed freight is the capacity")
  void anInstalledTotalIsNoCargoSpace() {
    type.setScu(new BigDecimal("14"));
    type.setInstalledScu(new BigDecimal("14"));
    type.setFreightComplete(false);
    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN, "error.traderoute.ship.cargoUnknown");

    type.setFreightScu(new BigDecimal("12"));
    type.setFreightComplete(true);
    assertThat(ships(ofType(type.getId(), null)).getFirst().plannedScu()).isEqualTo(12);
  }

  @Test
  @DisplayName("the reserve may take the whole hold but no more")
  void theReserveCannotExceedTheCapacity() {
    RouteShipEntry all =
        new RouteShipEntry(type.getId(), null, null, null, CAPACITY, null, null, null);
    RouteShipEntry more =
        new RouteShipEntry(type.getId(), null, null, null, CAPACITY + 1, null, null, null);

    assertThat(ships(all).getFirst().plannedScu()).isZero();
    assertThatThrownBy(() -> resolver.resolve(List.of(more), MEMBER, Set.of()))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.ship.reserveAboveCapacity");
  }

  @Test
  @DisplayName("the effective drive of type, hangar ship and choice says whether times are known")
  void theEffectiveDriveSaysWhetherTimesAreKnown() {
    UUID drive = UUID.randomUUID();
    UUID shipId = hangarShip(MEMBER);
    when(quantumDrives.supportOf(type)).thenReturn(QuantumDriveSupport.UNKNOWN_DRIVE);
    drives(query -> query.equals(new ShipDriveQuery(type.getId(), null, null)) ? UNKNOWN : KNOWN);

    List<FlyingShip> ships =
        resolver.resolve(
            List.of(ofType(type.getId(), null), ofType(type.getId(), drive), fromHangar(shipId)),
            MEMBER,
            Set.of());

    assertThat(ships)
        .extracting(ship -> ship.ship().driveKnown())
        .containsExactly(false, true, true);
    assertThat(ships)
        .extracting(FlyingShip::drive)
        .containsExactly(null, TestDrives.TS_2, TestDrives.TS_2);
    assertThat(ships)
        .extracting(FlyingShip::described)
        .containsExactly(
            new RouteJobShip(type.getId(), null, CAPACITY, factory(null), null),
            new RouteJobShip(type.getId(), null, CAPACITY, factory(KNOWN), null),
            new RouteJobShip(
                type.getId(),
                shipId,
                CAPACITY,
                factory(KNOWN),
                new RouteJobLoadout(null, false, List.of())));
    verify(shipDrives)
        .effectiveOf(
            List.of(
                new ShipDriveQuery(type.getId(), null, null),
                new ShipDriveQuery(type.getId(), null, drive)));
  }

  @Test
  @DisplayName("a ship carries its landing pad size, an unreadable one counts as unknown")
  void aShipCarriesItsSize() {
    type.setPadType("L");
    assertThat(
            resolver
                .resolve(List.of(ofType(type.getId(), null)), MEMBER, Set.of())
                .getFirst()
                .size())
        .isEqualTo(LandingPadSize.L);

    type.setPadType("huge");
    assertThat(
            resolver
                .resolve(List.of(ofType(type.getId(), null)), MEMBER, Set.of())
                .getFirst()
                .size())
        .isNull();
  }

  @Test
  @DisplayName("a chosen drive that does not fit the ship is refused")
  void aDriveThatDoesNotFitIsRefused() {
    drives(_ -> new ShipDrive.Refused(DriveRefusal.DOES_NOT_FIT));

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_DRIVE_NOT_FITTING,
        "error.traderoute.ship.driveDoesNotFit");
  }

  @Test
  @DisplayName("a chosen drive the catalogue has withdrawn is refused")
  void aWithdrawnDriveIsRefused() {
    drives(_ -> new ShipDrive.Refused(DriveRefusal.NOT_OFFERED));

    refuses(
        TradeRouteProblemCode.TRADE_ROUTE_SHIP_DRIVE_NOT_OFFERED,
        "error.traderoute.ship.driveNotOffered");
  }

  @Test
  @DisplayName("a drive id that names no quantum drive is unknown")
  void anotherItemIsNoDrive() {
    UUID item = UUID.randomUUID();
    drives(query ->
        query.chosenDriveId() == null
            ? KNOWN
            : new ShipDrive.Refused(DriveRefusal.NO_QUANTUM_DRIVE));
    List<RouteShipEntry> entries = List.of(ofType(type.getId(), null), ofType(type.getId(), item));

    assertThatThrownBy(() -> resolver.resolve(entries, MEMBER, Set.of()))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/1/quantumDriveId", item))
        .hasMessage("error.traderoute.unknown.quantumDrive");
  }

  private static Map<UUID, ShipOutfit> unchanged(Map<UUID, LoadoutChoice> choices) {
    return choices.keySet().stream()
        .collect(Collectors.toMap(Function.identity(), _ -> carrying(new OutfitCargo.AsType())));
  }

  private void drives(Function<ShipDriveQuery, ShipDrive> answer) {
    lenient()
        .doAnswer(call -> call.<List<ShipDriveQuery>>getArgument(0).stream().map(answer).toList())
        .when(shipDrives)
        .effectiveOf(any());
  }

  private List<RouteShip> ships(RouteShipEntry entry) {
    return resolver.resolve(List.of(entry), MEMBER, Set.of()).stream()
        .map(FlyingShip::ship)
        .toList();
  }

  private void refuses(TradeRouteProblemCode code, String messageKey) {
    RouteShipEntry entry = ofType(type.getId(), null);

    assertThatThrownBy(() -> resolver.resolve(List.of(entry), MEMBER, Set.of()))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> {
              assertThat(problem.getProblemCode()).isEqualTo(code);
              assertThat(problem.getShipEntry()).isZero();
            })
        .hasMessage(messageKey);
  }

  private UUID hangarShip(UUID owner) {
    Ship ship = new Ship();
    ship.setId(UUID.randomUUID());
    ship.setShipType(type);
    lenient().when(hangarShips.findById(ship.getId())).thenReturn(Optional.of(ship));
    lenient().when(hangarShips.existsByIdAndOwnerId(ship.getId(), owner)).thenReturn(true);
    return ship.getId();
  }

  private static RouteShipEntry ofType(UUID typeId, @Nullable UUID driveId) {
    return new RouteShipEntry(typeId, null, null, driveId, 0, null, null, null);
  }

  private static RouteShipValues factory(@Nullable ShipDrive drive) {
    return new RouteShipValues(
        CAPACITY,
        List.of(),
        false,
        drive instanceof ShipDrive.Known known ? RouteShipDrive.of(known) : null);
  }

  private RouteShipEntry copied(RouteShipValues values, @Nullable UUID driveId) {
    return new RouteShipEntry(type.getId(), null, null, driveId, 10, null, null, values);
  }

  private static RouteShipEntry fromHangar(UUID shipId) {
    return new RouteShipEntry(null, null, shipId, null, 0, null, null, null);
  }

  private static void isUnknownReference(Throwable thrown, String pointer, UUID id) {
    assertThat(thrown)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> {
              assertThat(problem.getProblemCode())
                  .isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE);
              assertThat(problem.getUnknownReference())
                  .isEqualTo(new UnknownRouteReference(pointer, id));
            });
  }
}

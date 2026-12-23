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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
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
  @InjectMocks private RouteShipResolver resolver;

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
  }

  @Test
  @DisplayName("a count stands for that many identical ships, each with the entry's values")
  void aCountStandsForIdenticalShips() {
    RouteShipEntry entry = new RouteShipEntry(type.getId(), 3, null, null, 10, 5_000L);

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
        MEMBER);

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
        });
  }

  @Test
  @DisplayName("another member's hangar ship answers like one that does not exist")
  void aForeignHangarShipIsUnknown() {
    UUID foreign = hangarShip(UUID.randomUUID());
    UUID missing = UUID.randomUUID();

    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(foreign)), MEMBER))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/hangarShipId", foreign))
        .hasMessage("error.traderoute.unknown.hangarShip");
    assertThatThrownBy(() -> resolver.resolve(List.of(fromHangar(missing)), MEMBER))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/hangarShipId", missing))
        .hasMessage("error.traderoute.unknown.hangarShip");
  }

  @Test
  @DisplayName("a ship type that does not exist is unknown")
  void aMissingTypeIsUnknown() {
    UUID missing = UUID.randomUUID();
    when(shipTypes.findById(missing)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> resolver.resolve(List.of(ofType(missing, null)), MEMBER))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/0/shipTypeId", missing))
        .hasMessage("error.traderoute.unknown.shipType");
  }

  @Test
  @DisplayName("a type the pickers do not offer is refused")
  void aHiddenTypeIsRefused() {
    type.setHidden(true);

    refuses("error.traderoute.ship.notOffered");
  }

  @ParameterizedTest
  @EnumSource(value = ShipVehicleKind.class, mode = EnumSource.Mode.EXCLUDE, names = "SPACESHIP")
  @DisplayName("a vehicle that is no spaceship is refused")
  void anotherVehicleIsRefused(ShipVehicleKind kind) {
    type.setVehicleKind(kind);

    refuses("error.traderoute.ship.noSpaceship");
  }

  @Test
  @DisplayName("a type without a quantum drive is refused")
  void aTypeWithoutAQuantumDriveIsRefused() {
    when(quantumDrives.supportOf(type)).thenReturn(QuantumDriveSupport.NONE);

    refuses("error.traderoute.ship.noQuantumDrive");
  }

  @Test
  @DisplayName("a type without cargo space, or with an ore hold only, is refused")
  void aTypeWithoutCargoSpaceIsRefused() {
    type.setScu(null);
    refuses("error.traderoute.ship.noCargo");

    type.setScu(new BigDecimal("32"));
    type.setIsMining(true);
    refuses("error.traderoute.ship.noCargo");

    type.setIsCargo(true);
    assertThat(resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER)).hasSize(1);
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

    refuses("error.traderoute.ship.noCargo");
  }

  @Test
  @DisplayName("the reserve may take the whole hold but no more")
  void theReserveCannotExceedTheCapacity() {
    RouteShipEntry all = new RouteShipEntry(type.getId(), null, null, null, CAPACITY, null);
    RouteShipEntry more = new RouteShipEntry(type.getId(), null, null, null, CAPACITY + 1, null);

    assertThat(ships(all).getFirst().plannedScu()).isZero();
    assertThatThrownBy(() -> resolver.resolve(List.of(more), MEMBER))
        .isInstanceOf(BadRequestException.class)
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
            MEMBER);

    assertThat(ships)
        .extracting(ship -> ship.ship().driveKnown())
        .containsExactly(false, true, true);
    assertThat(ships)
        .extracting(FlyingShip::drive)
        .containsExactly(null, TestDrives.TS_2, TestDrives.TS_2);
    assertThat(ships)
        .extracting(FlyingShip::described)
        .containsExactly(
            new RouteJobShip(type.getId(), null, CAPACITY, null, null, Set.of()),
            new RouteJobShip(type.getId(), null, CAPACITY, null, DriveSource.FACTORY, Set.of()),
            new RouteJobShip(type.getId(), shipId, CAPACITY, null, DriveSource.FACTORY, Set.of()));
    verify(shipDrives)
        .effectiveOf(
            List.of(
                new ShipDriveQuery(type.getId(), null, null),
                new ShipDriveQuery(type.getId(), null, drive),
                new ShipDriveQuery(type.getId(), shipId, null)));
  }

  @Test
  @DisplayName("a ship carries its landing pad size, an unreadable one counts as unknown")
  void aShipCarriesItsSize() {
    type.setPadType("L");
    assertThat(resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER).getFirst().size())
        .isEqualTo(LandingPadSize.L);

    type.setPadType("huge");
    assertThat(resolver.resolve(List.of(ofType(type.getId(), null)), MEMBER).getFirst().size())
        .isNull();
  }

  @Test
  @DisplayName("a chosen drive that does not fit the ship is refused")
  void aDriveThatDoesNotFitIsRefused() {
    drives(_ -> new ShipDrive.Refused(DriveRefusal.DOES_NOT_FIT));

    refuses("error.traderoute.ship.driveDoesNotFit");
  }

  @Test
  @DisplayName("a chosen drive the catalogue has withdrawn is refused")
  void aWithdrawnDriveIsRefused() {
    drives(_ -> new ShipDrive.Refused(DriveRefusal.NOT_OFFERED));

    refuses("error.traderoute.ship.driveNotOffered");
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

    assertThatThrownBy(() -> resolver.resolve(entries, MEMBER))
        .satisfies(thrown -> isUnknownReference(thrown, "/ships/1/quantumDriveId", item))
        .hasMessage("error.traderoute.unknown.quantumDrive");
  }

  private void drives(Function<ShipDriveQuery, ShipDrive> answer) {
    lenient()
        .doAnswer(call -> call.<List<ShipDriveQuery>>getArgument(0).stream().map(answer).toList())
        .when(shipDrives)
        .effectiveOf(any());
  }

  private List<RouteShip> ships(RouteShipEntry entry) {
    return resolver.resolve(List.of(entry), MEMBER).stream().map(FlyingShip::ship).toList();
  }

  private void refuses(String messageKey) {
    RouteShipEntry entry = ofType(type.getId(), null);

    assertThatThrownBy(() -> resolver.resolve(List.of(entry), MEMBER))
        .isInstanceOf(BadRequestException.class)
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
    return new RouteShipEntry(typeId, null, null, driveId, 0, null);
  }

  private static RouteShipEntry fromHangar(UUID shipId) {
    return new RouteShipEntry(null, null, shipId, null, 0, null);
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

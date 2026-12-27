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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementRequest.MeasuringShip;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The ship a measurement is timed for (REQ-MAP-004). */
class MeasuringShipsTest {

  private static final UUID TYPE = UUID.randomUUID();
  private static final UUID DRIVE = UUID.randomUUID();
  private static final MeasuringShip ASKED = new MeasuringShip(null, TYPE, DRIVE);
  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID OWN = UUID.randomUUID();
  private static final MeasuringShip OWN_SHIP = new MeasuringShip(OWN, null, null);

  private final ShipTypeRepository shipTypes = mock(ShipTypeRepository.class);
  private final QuantumDriveCatalogue quantumDrives = mock(QuantumDriveCatalogue.class);
  private final ShipDrives shipDrives = mock(ShipDrives.class);
  private final MemberShips memberShips = mock(MemberShips.class);
  private final AuthHelperService authHelper = mock(AuthHelperService.class);
  private final MeasuringShips ships =
      new MeasuringShips(shipTypes, quantumDrives, shipDrives, memberShips, authHelper);
  private final ShipType type = new ShipType();

  @BeforeEach
  void setUp() {
    type.setId(TYPE);
    type.setP4kUuid(UUID.randomUUID());
    type.setPadType("S");
    lenient().when(shipTypes.findById(TYPE)).thenReturn(Optional.of(type));
    supports(QuantumDriveSupport.KNOWN_PORT);
    lenient().when(authHelper.currentUserId()).thenReturn(Optional.of(MEMBER));
  }

  @Test
  @DisplayName("a ship without cargo space can be chosen and has a drive for the time")
  void aShipWithoutCargoSpaceCanBeChosen() {
    type.setScu(BigDecimal.ZERO);
    ShipDrive.Known beacon =
        new ShipDrive.Known(TestDrives.BEACON, DRIVE, DriveSource.CHOSEN, false, Set.of(), null);
    hasDrive(beacon);

    MeasuringShips.Resolved ship = ships.resolve(ASKED);

    assertThat(ship).isEqualTo(new MeasuringShips.Resolved(beacon, LandingPadSize.S));
    assertThat(ship.drives()).containsExactly(TestDrives.BEACON);
  }

  @Test
  @DisplayName("a drive nothing tells leaves the ship without one")
  void anUnknownDriveIsNone() {
    hasDrive(new ShipDrive.Unknown());

    assertThat(ships.resolve(ASKED).drives()).isEmpty();
  }

  @Test
  @DisplayName("a type nobody offers or that does not exist is refused")
  void aTypeNotOfferedIsRefused() {
    assertRefused(new MeasuringShip(null, UUID.randomUUID(), null), "ship.notOffered");
    type.setHidden(true);
    assertRefused(ASKED, "ship.notOffered");
  }

  @Test
  @DisplayName("a type without a quantum drive is refused")
  void aTypeWithoutAQuantumDriveIsRefused() {
    supports(QuantumDriveSupport.NONE);

    assertRefused(ASKED, "ship.noQuantumDrive");
  }

  @ParameterizedTest
  @CsvSource({"NO_QUANTUM_DRIVE, unknown", "NOT_OFFERED, notOffered", "DOES_NOT_FIT, doesNotFit"})
  @DisplayName("a drive that cannot be used is refused with its reason")
  void aRefusedDriveIsNamed(DriveRefusal refusal, String reason) {
    hasDrive(new ShipDrive.Refused(refusal));

    assertRefused(ASKED, "drive." + reason);
  }

  @Test
  @DisplayName("an own ship flies with its own drive, even when its type is offered no longer")
  void anOwnShipFliesWithItsOwnDrive() {
    type.setHidden(true);
    ShipDrive.Known fitted =
        new ShipDrive.Known(TestDrives.HURACAN, DRIVE, DriveSource.LOADOUT, false, Set.of(), null);
    lenient()
        .when(memberShips.find(OWN, MEMBER))
        .thenReturn(Optional.of(new MemberShip(OWN, TYPE, "Mine")));
    lenient()
        .when(shipDrives.effectiveOf(List.of(new ShipDriveQuery(TYPE, OWN, null))))
        .thenReturn(List.of(fitted));

    assertThat(ships.resolve(OWN_SHIP))
        .isEqualTo(new MeasuringShips.Resolved(fitted, LandingPadSize.S));
  }

  @Test
  @DisplayName("a ship the member does not own is refused, and so is one without a member")
  void aForeignShipIsRefused() {
    lenient().when(memberShips.find(OWN, MEMBER)).thenReturn(Optional.empty());
    assertRefused(OWN_SHIP, "ship.unknown");

    lenient().when(authHelper.currentUserId()).thenReturn(Optional.empty());
    assertRefused(OWN_SHIP, "ship.unknown");
  }

  private void assertRefused(MeasuringShip ship, String reason) {
    assertThatThrownBy(() -> ships.resolve(ship))
        .isInstanceOf(BadRequestException.class)
        .hasMessage("error.starmap.measure." + reason);
  }

  private void supports(QuantumDriveSupport support) {
    lenient().when(quantumDrives.supportOf(type)).thenReturn(support);
  }

  private void hasDrive(ShipDrive drive) {
    lenient()
        .when(shipDrives.effectiveOf(List.of(new ShipDriveQuery(TYPE, null, DRIVE))))
        .thenReturn(List.of(drive));
  }
}

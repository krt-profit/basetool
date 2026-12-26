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

package de.greluc.krt.profit.basetool.backend.travel.internal.drive;

import static de.greluc.krt.profit.basetool.backend.travel.internal.drive.DriveFactsBuilder.drive;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.AcceptedItemTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kPatchVersionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveChoices;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrives;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Which drive a ship flies with (REQ-TRADE-019) and what stands in for it (REQ-TRADE-016). */
@ExtendWith(MockitoExtension.class)
class EffectiveShipDrivesTest {

  private static final UUID TYPE = UUID.randomUUID();
  private static final UUID SHIP = UUID.randomUUID();
  private static final String VERSION = "4.10.0";

  private static final QuantumDriveFacts FACTORY = drive(1, TestDrives.BEACON);
  private static final QuantumDriveFacts FITTED = drive(1, TestDrives.HURACAN);
  private static final QuantumDriveFacts CHOSEN = drive(1, TestDrives.HURACAN);
  private static final QuantumDriveFacts LARGE = drive(3, TestDrives.TS_2);

  /** A drive no picker offers any more. */
  private static final QuantumDriveFacts WITHDRAWN =
      drive(
          1,
          false,
          TestDrives.HURACAN.driveSpeed(),
          TestDrives.HURACAN.engageSpeed(),
          TestDrives.HURACAN);

  /** A drive of size 3 without an engage speed. */
  private static final QuantumDriveFacts INCOMPLETE = drive(3, true, 9.0, null, TestDrives.TS_2);

  @Mock private QuantumDriveCatalogue catalogue;
  @Mock private StoredShipDrives storedDrives;
  @Mock private P4kPatchVersionReader gameVersions;
  @InjectMocks private EffectiveShipDrives drives;

  @BeforeEach
  void setUp() {
    lenient()
        .when(catalogue.drives())
        .thenReturn(List.of(FACTORY, FITTED, CHOSEN, LARGE, INCOMPLETE));
    lenient().when(storedDrives.activeDrivesOf(any())).thenReturn(Map.of());
    lenient().when(gameVersions.latestPatchVersion()).thenReturn(Optional.of(VERSION));
    port(1, 1, FACTORY.gameItemId());
  }

  @Test
  @DisplayName("the chosen drive beats the loadout's, which beats the factory's")
  void thePrecedenceHolds() {
    stored(new StoredShipDrive.Fitted(FITTED.gameItemId(), null));

    assertThat(effective(SHIP, CHOSEN.gameItemId()))
        .isEqualTo(own(CHOSEN, TestDrives.HURACAN, DriveSource.CHOSEN));
    assertThat(effective(SHIP, null))
        .isEqualTo(own(FITTED, TestDrives.HURACAN, DriveSource.LOADOUT));
    assertThat(effective(null, null))
        .isEqualTo(own(FACTORY, TestDrives.BEACON, DriveSource.FACTORY));
  }

  @Test
  @DisplayName("without an import of the game files the version stays unknown")
  void noImportNoVersion() {
    when(gameVersions.latestPatchVersion()).thenReturn(Optional.empty());

    assertThat(effective(null, null))
        .isInstanceOfSatisfying(
            ShipDrive.Known.class, drive -> assertThat(drive.gameVersion()).isNull());
  }

  @Test
  @DisplayName("a drive that does not fit the port and an item that is no drive are refused")
  void anUnusableChoiceIsRefused() {
    assertThat(effective(null, LARGE.gameItemId()))
        .isEqualTo(new ShipDrive.Refused(DriveRefusal.DOES_NOT_FIT));
    assertThat(effective(null, UUID.randomUUID()))
        .isEqualTo(new ShipDrive.Refused(DriveRefusal.NO_QUANTUM_DRIVE));
  }

  @Test
  @DisplayName("a withdrawn drive cannot be chosen")
  void aWithdrawnDriveCannotBeChosen() {
    lenient().when(catalogue.drives()).thenReturn(List.of(FACTORY, WITHDRAWN));

    assertThat(effective(null, WITHDRAWN.gameItemId()))
        .isEqualTo(new ShipDrive.Refused(DriveRefusal.NOT_OFFERED));
  }

  @Test
  @DisplayName("a crafted drive that lacks a value is no longer crafted once the median stands in")
  void aMedianIsNeverCrafted() {
    stored(new StoredShipDrive.Fitted(INCOMPLETE.gameItemId(), 300_000_000.0));

    assertThat(effective(SHIP, null))
        .isEqualTo(
            new ShipDrive.Known(
                TestDrives.TS_2,
                INCOMPLETE.gameItemId(),
                DriveSource.LOADOUT,
                false,
                Set.of(DriveEstimate.SUBSTITUTE_VALUES),
                VERSION));
  }

  @Test
  @DisplayName("crafting changes the drive speed and nothing else")
  void aCraftedDriveCruisesFaster() {
    double crafted = TestDrives.HURACAN.driveSpeed() * 1.1;
    stored(new StoredShipDrive.Fitted(FITTED.gameItemId(), crafted));

    QuantumDrive base = TestDrives.HURACAN;
    assertThat(effective(SHIP, null))
        .isEqualTo(
            new ShipDrive.Known(
                new QuantumDrive(
                    crafted,
                    base.engageSpeed(),
                    base.stageOneAcceleration(),
                    base.stageTwoAcceleration(),
                    base.spoolUpSeconds(),
                    base.cooldownSeconds()),
                FITTED.gameItemId(),
                DriveSource.LOADOUT,
                true,
                Set.of(),
                VERSION));
  }

  @Test
  @DisplayName("a stale entry and an empty slot each use the factory drive and name their reason")
  void aLoadoutWithoutAUsableDriveFallsBack() {
    stored(new StoredShipDrive.Stale());
    assertThat(effective(SHIP, null)).isEqualTo(factoryFor(DriveEstimate.STALE_LOADOUT_ENTRY));

    stored(new StoredShipDrive.Fitted(UUID.randomUUID(), null));
    assertThat(effective(SHIP, null)).isEqualTo(factoryFor(DriveEstimate.STALE_LOADOUT_ENTRY));

    stored(new StoredShipDrive.EmptySlot());
    assertThat(effective(SHIP, null)).isEqualTo(factoryFor(DriveEstimate.EMPTY_LOADOUT_SLOT));
  }

  @Test
  @DisplayName("a missing factory drive takes the median of the port's size")
  void aMissingFactoryDriveTakesTheMedian() {
    port(3, 3, null);
    assertThat(effective(null, null)).isEqualTo(median(null));

    port(3, 3, UUID.randomUUID());
    assertThat(effective(null, null)).isEqualTo(median(null));
  }

  @Test
  @DisplayName("a factory drive with a missing value takes the median of its size")
  void anIncompleteFactoryDriveTakesTheMedian() {
    port(3, 3, INCOMPLETE.gameItemId());

    assertThat(effective(null, null)).isEqualTo(median(INCOMPLETE.gameItemId()));
  }

  @Test
  @DisplayName("an empty slot over an incomplete factory drive names both reasons")
  void bothReasonsAreNamed() {
    port(3, 3, INCOMPLETE.gameItemId());
    stored(new StoredShipDrive.EmptySlot());

    assertThat(effective(SHIP, null))
        .isInstanceOfSatisfying(
            ShipDrive.Known.class,
            known ->
                assertThat(known.estimates())
                    .containsExactlyInAnyOrder(
                        DriveEstimate.SUBSTITUTE_VALUES, DriveEstimate.EMPTY_LOADOUT_SLOT));
  }

  @Test
  @DisplayName("without a complete drive of the size the drive is unknown")
  void withoutAMedianTheDriveIsUnknown() {
    port(4, 4, null);

    assertThat(effective(null, null)).isEqualTo(new ShipDrive.Unknown());
  }

  @Test
  @DisplayName("a type without a port tree is unknown until any drive is chosen")
  void aTypeWithoutAPortTreeTakesAnyDrive() {
    lenient().when(catalogue.portsOf(any())).thenReturn(Map.of());

    assertThat(effective(null, null)).isEqualTo(new ShipDrive.Unknown());
    assertThat(effective(null, LARGE.gameItemId()))
        .isEqualTo(own(LARGE, TestDrives.TS_2, DriveSource.CHOSEN));
  }

  @Test
  @DisplayName("several ships are answered in their order with one read of each kind")
  void severalShipsNeedOneReadOfEachKind() {
    List<ShipDrive> answers =
        drives.effectiveOf(
            List.of(
                new ShipDriveQuery(TYPE, null, CHOSEN.gameItemId()),
                new ShipDriveQuery(UUID.randomUUID(), null, null),
                new ShipDriveQuery(TYPE, SHIP, null)));

    assertThat(answers)
        .containsExactly(
            own(CHOSEN, TestDrives.HURACAN, DriveSource.CHOSEN),
            new ShipDrive.Unknown(),
            own(FACTORY, TestDrives.BEACON, DriveSource.FACTORY));
    verify(catalogue).drives();
    verify(catalogue).portsOf(any());
    verify(storedDrives).activeDrivesOf(Set.of(SHIP));
    verifyNoMoreInteractions(catalogue, storedDrives);
  }

  @Test
  @DisplayName("only drives that fit and are offered can be chosen, the factory's is named")
  void theFittingDrivesCanBeChosen() {
    lenient().when(catalogue.drives()).thenReturn(List.of(FACTORY, WITHDRAWN, CHOSEN, LARGE));

    assertThat(drives.choicesFor(TYPE))
        .isEqualTo(
            new DriveChoices(
                true, FACTORY.gameItemId(), List.of(FACTORY.gameItemId(), CHOSEN.gameItemId())));
  }

  @Test
  @DisplayName("without a port tree every offered drive can be chosen, unchecked")
  void withoutAPortTreeEveryDriveCanBeChosen() {
    lenient().when(catalogue.portsOf(any())).thenReturn(Map.of());
    lenient().when(catalogue.drives()).thenReturn(List.of(FACTORY, WITHDRAWN, LARGE));

    assertThat(drives.choicesFor(TYPE))
        .isEqualTo(
            new DriveChoices(false, null, List.of(FACTORY.gameItemId(), LARGE.gameItemId())));
  }

  @Test
  @DisplayName("a type without a drive port has no drive to choose")
  void withoutADrivePortNoDriveCanBeChosen() {
    lenient().when(catalogue.portsOf(any())).thenReturn(Map.of(TYPE, QuantumDrivePort.NONE));

    assertThat(drives.choicesFor(TYPE)).isEqualTo(new DriveChoices(true, null, List.of()));
  }

  private ShipDrive effective(@Nullable UUID shipId, @Nullable UUID chosenDriveId) {
    return drives.effectiveOf(List.of(new ShipDriveQuery(TYPE, shipId, chosenDriveId))).getFirst();
  }

  private void port(int minSize, int maxSize, @Nullable UUID factoryDriveId) {
    lenient()
        .when(catalogue.portsOf(any()))
        .thenReturn(
            Map.of(
                TYPE,
                new QuantumDrivePort(
                    new AcceptedItemTypes(List.of("QuantumDrive")),
                    minSize,
                    maxSize,
                    factoryDriveId)));
  }

  private void stored(StoredShipDrive drive) {
    lenient().when(storedDrives.activeDrivesOf(Set.of(SHIP))).thenReturn(Map.of(SHIP, drive));
  }

  private static ShipDrive own(QuantumDriveFacts drive, QuantumDrive values, DriveSource source) {
    return new ShipDrive.Known(values, drive.gameItemId(), source, false, Set.of(), VERSION);
  }

  private static ShipDrive factoryFor(DriveEstimate reason) {
    return new ShipDrive.Known(
        TestDrives.BEACON,
        FACTORY.gameItemId(),
        DriveSource.FACTORY,
        false,
        Set.of(reason),
        VERSION);
  }

  /** The median of size 3, whose only complete drive is the TS-2. */
  private static ShipDrive median(@Nullable UUID gameItemId) {
    return new ShipDrive.Known(
        TestDrives.TS_2,
        gameItemId,
        DriveSource.FACTORY,
        false,
        Set.of(DriveEstimate.SUBSTITUTE_VALUES),
        VERSION);
  }
}

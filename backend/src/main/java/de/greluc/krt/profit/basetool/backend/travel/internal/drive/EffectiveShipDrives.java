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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kPatchVersionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveChoices;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveRefusal;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.EquippedShip;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrives;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Finds the effective drive of ships with one read each of drives, ports and loadouts. */
@Service
@RequiredArgsConstructor
class EffectiveShipDrives implements ShipDrives {

  private static final ShipDrive UNKNOWN = new ShipDrive.Unknown();

  private final QuantumDriveCatalogue catalogue;
  private final StoredShipDrives storedDrives;
  private final P4kPatchVersionReader gameVersions;

  @NotNull
  @Override
  public List<ShipDrive> effectiveOf(@NotNull List<ShipDriveQuery> ships) {
    if (ships.isEmpty()) {
      return List.of();
    }
    DriveTable drives = driveTable();
    Map<UUID, QuantumDrivePort> ports =
        catalogue.portsOf(
            ships.stream().map(ShipDriveQuery::shipTypeId).collect(Collectors.toSet()));
    Map<UUID, StoredShipDrive> stored =
        storedDrives.activeDrivesOf(
            ships.stream()
                .map(ShipDriveQuery::storedShipId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    return ships.stream()
        .map(ship -> {
          QuantumDrivePort port = ports.get(ship.shipTypeId());
          return ship.chosenDriveId() == null
              ? own(storedDriveOf(ship, stored), port, drives)
              : chosen(ship.chosenDriveId(), port, drives);
        })
        .toList();
  }

  @NotNull
  @Override
  public List<ShipDrive> flownWith(@NotNull List<EquippedShip> ships) {
    if (ships.isEmpty()) {
      return List.of();
    }
    DriveTable drives = driveTable();
    Map<UUID, QuantumDrivePort> ports =
        catalogue.portsOf(ships.stream().map(EquippedShip::shipTypeId).collect(Collectors.toSet()));
    return ships.stream()
        .map(ship -> own(ship.drive(), ports.get(ship.shipTypeId()), drives))
        .toList();
  }

  @NotNull
  @Override
  public DriveChoices choicesFor(@NotNull UUID shipTypeId) {
    QuantumDrivePort port = catalogue.portsOf(Set.of(shipTypeId)).get(shipTypeId);
    List<UUID> offered =
        catalogue.drives().stream()
            .filter(QuantumDriveFacts::selectable)
            .filter(drive -> port == null || DrivePortFit.fits(drive, port))
            .map(QuantumDriveFacts::gameItemId)
            .toList();
    return new DriveChoices(port != null, port == null ? null : port.factoryDriveId(), offered);
  }

  /** Only the import of the game files states every value of a drive, so its version is theirs. */
  @NotNull
  private DriveTable driveTable() {
    return new DriveTable(catalogue.drives(), gameVersions.latestPatchVersion().orElse(null));
  }

  @Nullable
  private static StoredShipDrive storedDriveOf(
      @NotNull ShipDriveQuery ship, @NotNull Map<UUID, StoredShipDrive> stored) {
    return ship.storedShipId() == null ? null : stored.get(ship.storedShipId());
  }

  /** Without a port tree the port is unknown, and every drive is taken unchecked. */
  @NotNull
  private static ShipDrive chosen(
      @NotNull UUID driveId, @Nullable QuantumDrivePort port, @NotNull DriveTable drives) {
    QuantumDriveFacts drive = drives.find(driveId);
    if (drive == null) {
      return new ShipDrive.Refused(DriveRefusal.NO_QUANTUM_DRIVE);
    }
    if (!drive.selectable()) {
      return new ShipDrive.Refused(DriveRefusal.NOT_OFFERED);
    }
    if (port != null && !DrivePortFit.fits(drive, port)) {
      return new ShipDrive.Refused(DriveRefusal.DOES_NOT_FIT);
    }
    return flying(drive, null, DriveSource.CHOSEN, drives);
  }

  @NotNull
  private static ShipDrive own(
      @Nullable StoredShipDrive stored,
      @Nullable QuantumDrivePort port,
      @NotNull DriveTable drives) {
    return switch (stored) {
      case null -> factory(port, drives, Set.of());
      case StoredShipDrive.Fitted(UUID itemId, Double craftedSpeed) -> {
        QuantumDriveFacts drive = drives.find(itemId);
        yield drive == null
            ? factory(port, drives, Set.of(DriveEstimate.STALE_LOADOUT_ENTRY))
            : flying(drive, craftedSpeed, DriveSource.LOADOUT, drives);
      }
      case StoredShipDrive.Stale() ->
          factory(port, drives, Set.of(DriveEstimate.STALE_LOADOUT_ENTRY));
      case StoredShipDrive.EmptySlot() ->
          factory(port, drives, Set.of(DriveEstimate.EMPTY_LOADOUT_SLOT));
    };
  }

  @NotNull
  private static ShipDrive factory(
      @Nullable QuantumDrivePort port,
      @NotNull DriveTable drives,
      @NotNull Set<DriveEstimate> standingInFor) {
    if (port == null) {
      return UNKNOWN;
    }
    QuantumDriveFacts drive = drives.find(port.factoryDriveId());
    return known(
        drive == null ? null : DriveTable.valuesOf(drive, drive.driveSpeed()),
        drive == null ? null : drive.gameItemId(),
        drive == null || drive.size() == null ? DrivePortFit.largestSize(port) : drive.size(),
        DriveSource.FACTORY,
        false,
        standingInFor,
        drives);
  }

  @NotNull
  private static ShipDrive flying(
      @NotNull QuantumDriveFacts drive,
      @Nullable Double craftedSpeed,
      @NotNull DriveSource source,
      @NotNull DriveTable drives) {
    return known(
        DriveTable.valuesOf(drive, craftedSpeed == null ? drive.driveSpeed() : craftedSpeed),
        drive.gameItemId(),
        drive.size(),
        source,
        craftedSpeed != null,
        Set.of(),
        drives);
  }

  /**
   * Takes a drive's own values, else the median of its size, which no crafting changes; without
   * either it is unknown.
   */
  @NotNull
  private static ShipDrive known(
      @Nullable QuantumDrive own,
      @Nullable UUID gameItemId,
      @Nullable Integer size,
      @NotNull DriveSource source,
      boolean crafted,
      @NotNull Set<DriveEstimate> estimates,
      @NotNull DriveTable drives) {
    if (own != null) {
      return new ShipDrive.Known(own, gameItemId, source, crafted, estimates, drives.gameVersion());
    }
    QuantumDrive median = drives.medianOfSize(size);
    if (median == null) {
      return UNKNOWN;
    }
    Set<DriveEstimate> all = EnumSet.of(DriveEstimate.SUBSTITUTE_VALUES);
    all.addAll(estimates);
    return new ShipDrive.Known(median, gameItemId, source, false, all, drives.gameVersion());
  }
}

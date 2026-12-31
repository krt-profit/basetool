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

import de.greluc.krt.profit.basetool.backend.catalogue.api.AcceptedItemTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads quantum drives from the imported port trees and the item catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredQuantumDriveCatalogue implements QuantumDriveCatalogue {

  /** The type of a quantum drive the way {@link AcceptedItemTypes#names()} spells it. */
  private static final String DRIVE_TYPE =
      ShipComponentType.QUANTUM_DRIVE.getWikiType().toLowerCase(Locale.ROOT);

  /** Orders the drive ports of a tree: with an item first, then the ship's own, then by name. */
  private static final Comparator<ShipTypeLoadoutPort> MOST_LIKELY_FIRST =
      Comparator.<ShipTypeLoadoutPort, Boolean>comparing(port -> port.getGameItemId() == null)
          .thenComparing(port -> port.getParentId() != null)
          .thenComparing(ShipTypeLoadoutPort::getName)
          .thenComparing(ShipTypeLoadoutPort::getId);

  private final ShipTypeLoadoutPortRepository ports;
  private final QuantumDriveRepository drives;

  @NotNull
  @Override
  public QuantumDriveSupport supportOf(@NotNull ShipType shipType) {
    List<ShipTypeLoadoutPort> tree = ports.findByShipTypeId(shipType.getId());
    if (tree.isEmpty()) {
      return Boolean.TRUE.equals(shipType.getIsQuantumCapable())
          ? QuantumDriveSupport.UNKNOWN_DRIVE
          : QuantumDriveSupport.NONE;
    }
    return tree.stream().anyMatch(StoredQuantumDriveCatalogue::takesDrive)
        ? QuantumDriveSupport.KNOWN_PORT
        : QuantumDriveSupport.NONE;
  }

  @NotNull
  @Override
  public Set<UUID> capableShipTypes() {
    return Set.copyOf(ports.findShipTypesTaking(DRIVE_TYPE));
  }

  @NotNull
  @Override
  public Map<UUID, QuantumDrivePort> portsOf(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Map.of();
    }
    return ports.findCandidatesTaking(shipTypeIds, DRIVE_TYPE).stream()
        .collect(
            Collectors.groupingBy(
                ShipTypeLoadoutPort::getShipTypeId,
                Collectors.collectingAndThen(
                    Collectors.toList(), StoredQuantumDriveCatalogue::drivePortOf)));
  }

  @NotNull
  @Override
  public List<QuantumDriveFacts> drives() {
    return drives.findAllOfType(ShipComponentType.QUANTUM_DRIVE.getWikiType());
  }

  @NotNull
  private static QuantumDrivePort drivePortOf(@NotNull List<ShipTypeLoadoutPort> tree) {
    return tree.stream()
        .filter(StoredQuantumDriveCatalogue::takesDrive)
        .min(MOST_LIKELY_FIRST)
        .map(port ->
            new QuantumDrivePort(
                new AcceptedItemTypes(port.getTypes()),
                port.getMinSize(),
                port.getMaxSize(),
                port.getGameItemId()))
        .orElse(QuantumDrivePort.NONE);
  }

  private static boolean takesDrive(@NotNull ShipTypeLoadoutPort port) {
    return new AcceptedItemTypes(port.getTypes()).names().contains(DRIVE_TYPE);
  }
}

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
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeLoadoutPortRepository.DriveCandidate;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeLoadoutPortRepository.DriveFlag;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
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
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads quantum drives from the imported port trees and the item catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class QuantumDriveReads {

  /** The type of a quantum drive the way {@link AcceptedItemTypes#names()} spells it. */
  private static final String DRIVE_TYPE =
      ShipComponentType.QUANTUM_DRIVE.getWikiType().toLowerCase(Locale.ROOT);

  /** Orders the drive ports of a tree: with an item first, then the ship's own, then by name. */
  private static final Comparator<DriveCandidate> MOST_LIKELY_FIRST =
      Comparator.<DriveCandidate, Boolean>comparing(port -> port.getGameItemId() == null)
          .thenComparing(port -> port.getParentId() != null)
          .thenComparing(DriveCandidate::getName)
          .thenComparing(DriveCandidate::getId);

  private final ShipTypeLoadoutPortRepository ports;
  private final QuantumDriveRepository drives;

  long revision() {
    return ports.driveRevision();
  }

  /**
   * Builds the shared data only if all three projections see the same catalogue revision.
   *
   * @param revision the revision observed before reading
   * @return the snapshot, or {@code null} if a writer committed during the read
   */
  @Nullable
  @Cacheable(cacheNames = CacheConfig.QUANTUM_DRIVES_CACHE, unless = "#result == null")
  public QuantumDriveSnapshot snapshot(long revision) {
    List<DriveFlag> flags = ports.findDriveFlags();
    Map<UUID, QuantumDrivePort> byType = portsOf(flags.stream().map(DriveFlag::getId).toList());
    Set<UUID> capable =
        flags.stream()
            .filter(flag -> {
              QuantumDrivePort port = byType.get(flag.getId());
              return port == null
                  ? Boolean.TRUE.equals(flag.getCapable())
                  : !QuantumDrivePort.NONE.equals(port);
            })
            .map(DriveFlag::getId)
            .collect(Collectors.toSet());
    List<QuantumDriveFacts> facts = drives();
    return revision == revision()
        ? new QuantumDriveSnapshot(revision, capable, byType, facts)
        : null;
  }

  @NotNull
  QuantumDriveSupport supportOf(@NotNull ShipType shipType) {
    List<ShipTypeLoadoutPort> tree = ports.findByShipTypeId(shipType.getId());
    if (tree.isEmpty()) {
      return Boolean.TRUE.equals(shipType.getIsQuantumCapable())
          ? QuantumDriveSupport.UNKNOWN_DRIVE
          : QuantumDriveSupport.NONE;
    }
    return tree.stream().anyMatch(port -> takesDrive(port.getTypes()))
        ? QuantumDriveSupport.KNOWN_PORT
        : QuantumDriveSupport.NONE;
  }

  @NotNull
  Set<UUID> capableShipTypes() {
    return Set.copyOf(ports.findShipTypesTaking(DRIVE_TYPE));
  }

  @NotNull
  Map<UUID, QuantumDrivePort> portsOf(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Map.of();
    }
    return ports.findCandidatesTaking(shipTypeIds, DRIVE_TYPE).stream()
        .collect(
            Collectors.groupingBy(
                DriveCandidate::getShipTypeId,
                Collectors.collectingAndThen(Collectors.toList(), QuantumDriveReads::drivePortOf)));
  }

  @NotNull
  List<QuantumDriveFacts> drives() {
    return drives.findAllOfType(ShipComponentType.QUANTUM_DRIVE.getWikiType());
  }

  @NotNull
  private static QuantumDrivePort drivePortOf(@NotNull List<DriveCandidate> tree) {
    return tree.stream()
        .filter(port -> takesDrive(port.getTypes()))
        .min(MOST_LIKELY_FIRST)
        .map(port ->
            new QuantumDrivePort(
                new AcceptedItemTypes(port.getTypes()),
                port.getMinSize(),
                port.getMaxSize(),
                port.getGameItemId()))
        .orElse(QuantumDrivePort.NONE);
  }

  private static boolean takesDrive(@NotNull List<String> types) {
    return new AcceptedItemTypes(types).names().contains(DRIVE_TYPE);
  }
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveSupport;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Reads quantum drives from the imported port trees and the item catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredQuantumDriveCatalogue implements QuantumDriveCatalogue {

  private final QuantumDriveReads reads;

  @Nullable
  @Override
  public Long pinnedRevision() {
    QuantumDriveSnapshot snapshot = current();
    return snapshot == null ? null : snapshot.revision();
  }

  @NotNull
  @Override
  public QuantumDriveSupport supportOf(@NotNull ShipType shipType) {
    QuantumDriveSnapshot snapshot = current();
    if (snapshot == null) {
      return reads.supportOf(shipType);
    }
    UUID id = shipType.getId();
    QuantumDrivePort port = snapshot.ports().get(id);
    if (port == null) {
      return snapshot.capable().contains(id)
          ? QuantumDriveSupport.UNKNOWN_DRIVE
          : QuantumDriveSupport.NONE;
    }
    return QuantumDrivePort.NONE.equals(port)
        ? QuantumDriveSupport.NONE
        : QuantumDriveSupport.KNOWN_PORT;
  }

  @NotNull
  @Override
  public Set<UUID> capableShipTypes() {
    QuantumDriveSnapshot snapshot = current();
    return snapshot == null ? reads.capableShipTypes() : snapshot.capable();
  }

  @NotNull
  @Override
  public Map<UUID, QuantumDrivePort> portsOf(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Map.of();
    }
    QuantumDriveSnapshot snapshot = current();
    if (snapshot == null) {
      return Collections.unmodifiableMap(reads.portsOf(shipTypeIds));
    }
    Map<UUID, QuantumDrivePort> result = new HashMap<>();
    for (UUID id : shipTypeIds) {
      QuantumDrivePort port = snapshot.ports().get(id);
      if (port != null) {
        result.put(id, port);
      }
    }
    return Collections.unmodifiableMap(result);
  }

  @NotNull
  @Override
  public List<QuantumDriveFacts> drives() {
    QuantumDriveSnapshot snapshot = current();
    return snapshot == null ? reads.drives() : snapshot.drives();
  }

  /**
   * Writers see their own edits directly. A read-only transaction pins its first stable revision.
   */
  @Nullable
  private QuantumDriveSnapshot current() {
    if (!TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
      return null;
    }
    for (TransactionSynchronization step :
        TransactionSynchronizationManager.getSynchronizations()) {
      if (step instanceof Reading(QuantumDriveSnapshot snapshot)) {
        return snapshot;
      }
    }
    long revision = reads.revision();
    QuantumDriveSnapshot snapshot;
    // Keep the cache lookup and publication together so competing misses share the build.
    synchronized (this) {
      snapshot = reads.snapshot(revision);
    }
    if (snapshot != null) {
      TransactionSynchronizationManager.registerSynchronization(new Reading(snapshot));
    }
    return snapshot;
  }

  /** The immutable drive data in use until this transaction ends or is suspended. */
  private record Reading(@NotNull QuantumDriveSnapshot snapshot)
      implements TransactionSynchronization {}
}

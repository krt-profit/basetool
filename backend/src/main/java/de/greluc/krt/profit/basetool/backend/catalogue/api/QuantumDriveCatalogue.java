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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Answers which ship types take a quantum drive and which drives there are (REQ-TRADE-017). */
public interface QuantumDriveCatalogue {

  /**
   * Identifies the drive data pinned for this transaction.
   *
   * @return the revision, or {@code null} when the caller must bypass derived caches
   */
  @Nullable
  Long pinnedRevision();

  /**
   * Tells what is known of a ship type's quantum drive.
   *
   * @param shipType the ship type
   * @return the support its default port tree states, or UEX's flag when it has no tree
   */
  @NotNull
  QuantumDriveSupport supportOf(@NotNull ShipType shipType);

  /**
   * Finds every ship type that takes a quantum drive, whether the pickers offer it or not.
   *
   * @return the ship types {@link #supportOf} does not answer {@link QuantumDriveSupport#NONE} for
   */
  @NotNull
  Set<UUID> capableShipTypes();

  /**
   * Finds the ports some ship types carry their quantum drive in. Of several ports of a type the
   * one with a default item counts, then the uppermost.
   *
   * @param shipTypeIds the ship types
   * @return the port by ship type, {@link QuantumDrivePort#NONE} for a type whose port tree has
   *     none; a type without a port tree is absent
   */
  @NotNull
  Map<UUID, QuantumDrivePort> portsOf(@NotNull Collection<UUID> shipTypeIds);

  /**
   * Reads every quantum drive of the catalogue.
   *
   * @return the drives, ordered by id
   */
  @NotNull
  List<QuantumDriveFacts> drives();
}

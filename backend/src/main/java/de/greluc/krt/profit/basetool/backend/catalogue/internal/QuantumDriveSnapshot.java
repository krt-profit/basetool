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

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Public drive data from one catalogue revision.
 *
 * @param revision committed catalogue changes visible to every projection
 * @param capable ship types with a drive port or a positive fallback
 * @param ports preferred port or absence marker for every stored tree
 * @param drives drive values and eligibility in catalogue order
 */
public record QuantumDriveSnapshot(
    long revision,
    @NotNull @Unmodifiable Set<UUID> capable,
    @NotNull @Unmodifiable Map<UUID, QuantumDrivePort> ports,
    @NotNull @Unmodifiable List<QuantumDriveFacts> drives) {

  /** Detaches all three collections from their producers. */
  public QuantumDriveSnapshot {
    capable = Set.copyOf(capable);
    ports = Map.copyOf(ports);
    drives = List.copyOf(drives);
  }
}

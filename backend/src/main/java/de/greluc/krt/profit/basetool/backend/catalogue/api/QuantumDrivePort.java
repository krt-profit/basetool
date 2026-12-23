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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The loadout port of a ship type that takes its quantum drive.
 *
 * @param types the item types it takes
 * @param minSize the smallest item size it takes, or {@code null}
 * @param maxSize the largest item size it takes, or {@code null}
 * @param factoryDriveId the item it holds by default, or {@code null} when the catalogue names none
 */
public record QuantumDrivePort(
    @NotNull AcceptedItemTypes types,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @Nullable UUID factoryDriveId) {

  /** Stands for a port tree without a port for a quantum drive; it takes nothing. */
  public static final QuantumDrivePort NONE =
      new QuantumDrivePort(new AcceptedItemTypes(List.of()), null, null, null);
}

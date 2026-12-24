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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A cargo grid a ship mounts by default (REQ-P4K-031).
 *
 * @param port the place of its port in the ship's loadout, or {@code null} when it is not stated
 * @param purpose what the ship uses the grid for, read as a {@link P4kCargoPurpose}; missing in a
 *     catalogue without purposes
 */
public record P4kCargoMount(@Nullable P4kPortPath port, @NotNull P4kSourced<String> purpose) {

  /**
   * Returns the purpose the import knows.
   *
   * @return the purpose, or {@code null} for a missing or unknown one
   */
  @Nullable
  public P4kCargoPurpose knownPurpose() {
    return P4kClosedSet.parse(P4kCargoPurpose.class, purpose.value());
  }
}

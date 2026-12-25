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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One mounted part of a reported setup.
 *
 * @param slot its slot
 * @param itemId the part
 * @param name its English name, a game text
 * @param qualities the qualities it was crafted with that differ from 500
 */
public record ReportedPart(
    @NotNull String slot,
    @NotNull UUID itemId,
    @NotNull String name,
    @NotNull @Unmodifiable List<StoredQuality> qualities) {

  /**
   * Copies the qualities.
   *
   * @param slot its slot
   * @param itemId the part
   * @param name its English name
   * @param qualities the qualities
   */
  public ReportedPart {
    qualities = List.copyOf(qualities);
  }
}

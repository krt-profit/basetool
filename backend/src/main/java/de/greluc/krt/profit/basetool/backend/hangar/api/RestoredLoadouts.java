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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What came back with a ship the undo of its deletion added (REQ-LOADOUT-019).
 *
 * @param identified the loadouts whose former id and counters the capture kept
 * @param leftOut the items the loadouts did not get back, those of a loadout without a former id
 *     included
 */
public record RestoredLoadouts(
    @NotNull @Unmodifiable List<RestoredLoadout> identified,
    @NotNull @Unmodifiable List<LeftOutPart> leftOut) {

  /** No loadout came back. */
  public static final RestoredLoadouts NONE = new RestoredLoadouts(List.of(), List.of());

  /**
   * Copies the lists.
   *
   * @param identified the loadouts whose former id and counters the capture kept
   * @param leftOut the items the loadouts did not get back
   */
  public RestoredLoadouts {
    identified = List.copyOf(identified);
    leftOut = List.copyOf(leftOut);
  }
}

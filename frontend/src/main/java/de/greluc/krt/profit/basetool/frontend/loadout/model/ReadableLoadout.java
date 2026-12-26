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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** A loadout on view for someone who cannot edit it (REQ-LOADOUT-035). */
public interface ReadableLoadout {

  /**
   * Returns the paint.
   *
   * @return the paint, or {@code null} for the factory one
   */
  @Nullable
  LoadoutPaintDto paint();

  /**
   * Lists the slots in the form the slot table reads.
   *
   * @return the listed slots in game order, each before the ones below it
   */
  @NotNull
  @Unmodifiable
  List<ResolvedSlotDto> resolvedSlots();

  /**
   * Lists the crafting qualities that count.
   *
   * @return the qualities in the order of the slots, none where the reader sees none
   */
  default @NotNull @Unmodifiable List<SlotQualityDto> qualities() {
    return List.of();
  }

  /**
   * Returns the values.
   *
   * @return the values, or {@code null} for a dormant loadout
   */
  @Nullable
  SharedCalculationDto calculation();
}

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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of a loadout an undo put back (REQ-LXCH-008).
 *
 * @param restoration how it ended
 * @param id the loadout that has the earlier state now, or {@code null} when it did not come back
 * @param leftOut the items of the earlier state the catalogue no longer holds
 */
public record LoadoutRestored(
    @NotNull LoadoutRestoration restoration,
    @Nullable UUID id,
    @NotNull @Unmodifiable List<LeftOutPart> leftOut) {

  /**
   * Copies the list.
   *
   * @param restoration how it ended
   * @param id the loadout that has the earlier state now
   * @param leftOut the items the catalogue no longer holds
   */
  public LoadoutRestored {
    leftOut = List.copyOf(leftOut);
  }
}

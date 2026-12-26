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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The running share of a loadout, for its owner. The text of the record masks the code.
 *
 * @param loadoutId the loadout
 * @param code the code, in the form its link carries
 */
@DtoMirror
public record LoadoutShareDto(@NotNull UUID loadoutId, @NotNull String code) {

  private static final int FIRST_GROUP_END = 4;
  private static final int SECOND_GROUP_END = 8;

  /**
   * Writes the code in groups, as a member reads it out.
   *
   * @return the grouped code, for example {@code R7KQ-2M9X-PD}
   */
  public @NotNull String groupedCode() {
    return code.substring(0, FIRST_GROUP_END)
        + '-'
        + code.substring(FIRST_GROUP_END, SECOND_GROUP_END)
        + '-'
        + code.substring(SECOND_GROUP_END);
  }

  /**
   * Names the loadout and not the code.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutShareDto[loadoutId=" + loadoutId + "]";
  }
}

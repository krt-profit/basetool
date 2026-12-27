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

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The running share of a loadout, for its owner. The text of the record masks the code.
 *
 * @param loadoutId the loadout
 * @param code the code, in the form its link carries
 */
public record LoadoutShareDto(@NotNull UUID loadoutId, @NotNull String code) {

  /**
   * Describes a share.
   *
   * @param loadoutId the loadout
   * @param code its code
   * @return the share
   */
  static @NotNull LoadoutShareDto of(@NotNull UUID loadoutId, @NotNull ShareCode code) {
    return new LoadoutShareDto(loadoutId, code.value());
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

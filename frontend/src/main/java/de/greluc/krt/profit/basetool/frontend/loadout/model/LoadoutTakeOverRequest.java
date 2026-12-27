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
 * Write DTO that takes a shared loadout over. The text of the record masks the code.
 *
 * @param code the code
 * @param shipId the member's ship
 * @param name the new loadout's name, 1 to 60 characters; a taken one gets a number
 */
@DtoMirror
public record LoadoutTakeOverRequest(
    @NotNull String code, @NotNull UUID shipId, @NotNull String name) {

  /**
   * Leaves the code out.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "LoadoutTakeOverRequest[shipId=" + shipId + "]";
  }
}

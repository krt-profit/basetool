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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which loadouts of a ship its owner shares by code (REQ-LOADOUT-037).
 *
 * @param banned whether an administrator banned the owner from sharing (REQ-LOADOUT-042)
 * @param shares the running shares, in the order of the ship's loadouts
 */
@DtoMirror
public record LoadoutSharingDto(
    boolean banned, @NotNull @Unmodifiable List<LoadoutShareDto> shares) {

  /**
   * Copies the list.
   *
   * @param banned whether the owner is banned from sharing
   * @param shares the running shares
   */
  public LoadoutSharingDto {
    shares = List.copyOf(shares);
  }
}

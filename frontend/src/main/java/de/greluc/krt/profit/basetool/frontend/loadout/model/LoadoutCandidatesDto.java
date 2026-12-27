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
 * The parts a slot takes (REQ-LOADOUT-028).
 *
 * @param slot the slot's path as the catalogue spells it
 * @param candidates the factory part first, then the parts that fit before the unverified ones,
 *     each by name
 */
@DtoMirror
public record LoadoutCandidatesDto(
    @NotNull String slot, @NotNull @Unmodifiable List<LoadoutCandidateDto> candidates) {

  /**
   * Copies the parts.
   *
   * @param slot the slot's path
   * @param candidates the parts
   */
  public LoadoutCandidatesDto {
    candidates = List.copyOf(candidates);
  }
}

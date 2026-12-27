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
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One mounted shield generator (REQ-LCALC-003).
 *
 * @param part the generator with its slot
 * @param capacity its health at the qualities of the entry, or {@code null} when unknown
 * @param facts its regeneration, delays, resistance and absorption, as far as they are stated
 */
@DtoMirror
public record LoadoutShieldDto(
    @NotNull SlotPartDto part,
    @Nullable Double capacity,
    @NotNull @Unmodifiable List<LoadoutFactDto> facts) {

  /**
   * Copies the lists.
   *
   * @param part the generator with its slot
   * @param capacity its health at the qualities of the entry
   * @param facts its regeneration
   */
  public LoadoutShieldDto {
    facts = List.copyOf(facts);
  }
}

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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * The member's choices of a hangar import, sent with a repeated import of the same file
 * (REQ-HANGAR-019): a ship for each upload name that may mean several ships, and the possible
 * loaners of a CCU Game Fleetview upload to import as own ships (REQ-HANGAR-015). A choice applies
 * only to an option of the run; anything else is ignored.
 *
 * @param choices one ship type per ambiguous upload name
 * @param importAsOwned the possible loaner types whose set-aside entry the member imports as an own
 *     ship; absent reads as none
 */
public record HangarImportChoicesDto(
    @NotNull @Size(max = HangarImportChoicesDto.MAX_CHOICES)
        List<@NotNull @Valid HangarImportChoiceDto> choices,
    @Size(max = HangarImportChoicesDto.MAX_CHOICES) List<@NotNull UUID> importAsOwned) {

  /** The most choices of each kind one import may carry. */
  public static final int MAX_CHOICES = 1000;

  /** The choices of a first import: none. */
  public static final HangarImportChoicesDto NONE =
      new HangarImportChoicesDto(List.of(), List.of());

  /**
   * Reads an absent list of possible loaners to import as none; its elements stay as sent, so the
   * validation refuses a {@code null} one.
   *
   * @param choices one ship type per ambiguous upload name
   * @param importAsOwned the possible loaner types to import as own ships, or {@code null} for none
   */
  public HangarImportChoicesDto {
    importAsOwned = importAsOwned == null ? List.of() : importAsOwned;
  }
}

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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code ShipTypeLoanersDto}: the loaners one concept ship type
 * grants, the ship dialog's hint „Gewährt Loaner: …" (REQ-HANGAR-042).
 *
 * @param shipTypeId the concept ship type
 * @param loaners the loaner types it grants, in name order
 */
@DtoMirror
public record ShipTypeLoanersDto(UUID shipTypeId, List<ShipTypeNameDto> loaners) {

  /**
   * Copies the list, an absent one as empty, so the record is immutable.
   *
   * @param shipTypeId the concept ship type
   * @param loaners the loaner types it grants
   */
  public ShipTypeLoanersDto {
    loaners = loaners == null ? List.of() : List.copyOf(loaners);
  }
}

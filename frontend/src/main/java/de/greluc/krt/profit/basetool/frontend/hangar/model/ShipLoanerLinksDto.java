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

/**
 * Frontend mirror of the backend {@code ShipLoanerLinksDto}: how one hangar entry relates to the
 * member's loaners (REQ-HANGAR-042).
 *
 * @param grantedBy for a loaner, the types of the member's ships that grant it, in name order
 * @param grants for a granting ship, the loaner types its type grants the member, in name order
 */
@DtoMirror
public record ShipLoanerLinksDto(List<ShipTypeNameDto> grantedBy, List<ShipTypeNameDto> grants) {

  /**
   * Copies the lists, an absent one as empty, so the record is immutable.
   *
   * @param grantedBy for a loaner, the types of the member's ships that grant it
   * @param grants for a granting ship, the loaner types its type grants the member
   */
  public ShipLoanerLinksDto {
    grantedBy = grantedBy == null ? List.of() : List.copyOf(grantedBy);
    grants = grants == null ? List.of() : List.copyOf(grants);
  }
}

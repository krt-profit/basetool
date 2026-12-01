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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * How one entry of a member's hangar relates to the member's loaners (REQ-HANGAR-042), computed per
 * page and never stored: a loaner names the distinct types of the member's ships that grant it, a
 * granting ship the loaners its type grants. Both lists are in name order.
 *
 * @param grantedBy for a loaner, the types of the member's ships that grant it; empty otherwise
 * @param grants for a granting ship, the loaner types its type grants the member; empty otherwise
 */
public record ShipLoanerLinksDto(
    @NotNull List<ShipTypeNameDto> grantedBy, @NotNull List<ShipTypeNameDto> grants) {

  /**
   * Copies the lists, so the record is immutable.
   *
   * @param grantedBy for a loaner, the types of the member's ships that grant it
   * @param grants for a granting ship, the loaner types its type grants the member
   */
  public ShipLoanerLinksDto {
    grantedBy = List.copyOf(grantedBy);
    grants = List.copyOf(grants);
  }
}

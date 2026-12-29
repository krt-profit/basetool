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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Takes a shared loadout over onto exactly one of an own ship and a loaner (REQ-LXCH-009). The text
 * of the record masks the code.
 *
 * @param code the code as typed; the lookup judges its text
 * @param shipId the member's own ship, or {@code null}
 * @param loanerId the member's loaner, or {@code null}
 * @param name the new loadout's name, or {@code null} for the shared one's; a taken one gets a
 *     number
 */
public record ExchangeLoadoutTakeOverRequest(
    @Nullable String code,
    @Nullable String shipId,
    @Nullable String loanerId,
    @Nullable String name) {

  /**
   * Names the ship and not the code (REQ-TRADE-089).
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "ExchangeLoadoutTakeOverRequest[shipId=" + shipId + ", loanerId=" + loanerId + "]";
  }
}

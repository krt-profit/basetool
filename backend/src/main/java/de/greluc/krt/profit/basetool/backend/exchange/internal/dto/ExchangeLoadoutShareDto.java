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

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How one of the member's loadouts is shared (REQ-LXCH-009). The text of the record masks the code.
 *
 * @param loadoutId the opaque loadout id
 * @param shareCode the code of the running share, or {@code null} for a loadout that is not shared
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeLoadoutShareDto(@NotNull String loadoutId, @Nullable String shareCode) {

  /**
   * Names the loadout and not the code (REQ-TRADE-089).
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "ExchangeLoadoutShareDto[loadoutId=" + loadoutId + "]";
  }
}

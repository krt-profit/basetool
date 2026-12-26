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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How many members report on one object.
 *
 * @param scale the scale
 * @param placeId the place, or {@code null}
 * @param terminalId the terminal, or {@code null}
 * @param commodityId the commodity, or {@code null}
 * @param side the terminal's side, or {@code null}
 * @param members the members, each once
 */
record RatingMemberCount(
    @NotNull RatingScale scale,
    @Nullable UUID placeId,
    @Nullable UUID terminalId,
    @Nullable UUID commodityId,
    @Nullable TradeSide side,
    long members) {

  /**
   * Names what they rate.
   *
   * @return the object
   */
  @NotNull
  RatingObject object() {
    return new RatingObject(scale, placeId, terminalId, commodityId, side);
  }
}

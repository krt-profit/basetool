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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * What a report rates: a place, a terminal, or a commodity on one side of a terminal
 * (REQ-TRADE-115).
 *
 * @param scale the scale
 * @param placeId the starmap object of the place, for danger only
 * @param terminalId the terminal, for bugs and availability
 * @param commodityId the commodity, for availability only
 * @param side the terminal's side, for availability only: its stock is on the purchase side
 */
public record RatingObject(
    @NotNull RatingScale scale,
    @Nullable UUID placeId,
    @Nullable UUID terminalId,
    @Nullable UUID commodityId,
    @Nullable TradeSide side) {

  /**
   * Names the danger of a place.
   *
   * @param placeId the starmap object of the place
   * @return the object
   */
  public static RatingObject danger(UUID placeId) {
    return new RatingObject(RatingScale.DANGER, placeId, null, null, null);
  }

  /**
   * Names the bugs of a terminal.
   *
   * @param terminalId the terminal
   * @return the object
   */
  public static RatingObject bugs(UUID terminalId) {
    return new RatingObject(RatingScale.BUGS, null, terminalId, null, null);
  }

  /**
   * Names the availability of a commodity at a terminal.
   *
   * @param terminalId the terminal
   * @param commodityId the commodity
   * @param side the terminal's side
   * @return the object
   */
  public static RatingObject availability(UUID terminalId, UUID commodityId, TradeSide side) {
    return new RatingObject(RatingScale.AVAILABILITY, null, terminalId, commodityId, side);
  }

  /**
   * Whether exactly the ids are there that the scale rates by.
   *
   * @return {@code true} for a complete object without anything beside it
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "The scale rates by other ids")
  public boolean isComplete() {
    return switch (scale) {
      case DANGER -> has(placeId != null, terminalId == null, commodityId == null, side == null);
      case BUGS -> has(placeId == null, terminalId != null, commodityId == null, side == null);
      case AVAILABILITY ->
          has(placeId == null, terminalId != null, commodityId != null, side != null);
      case null -> true;
    };
  }

  private static boolean has(boolean place, boolean terminal, boolean commodity, boolean side) {
    return place && terminal && commodity && side;
  }
}

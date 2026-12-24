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

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * A report about a stop.
 *
 * @param object what it rates
 * @param value the value: 1 to 5 for danger and bugs; 100, 50 or 0 for availability
 */
public record StopRatingRequest(
    @NotNull @Valid RatingObject object,
    @Schema(
            description =
                "1 to 5 for danger and bugs; for availability 100 as shown or more, 50 less, 0 "
                    + "nothing there.")
        @NotNull
        Integer value) {

  /**
   * Whether the scale has the value.
   *
   * @return {@code true} for one of the scale's steps
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "The scale has no such value")
  public boolean isValueOfScale() {
    return object == null
        || object.scale() == null
        || value == null
        || object.scale().steps().contains(value);
  }
}

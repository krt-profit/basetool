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
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A counting report as only its member sees it (REQ-TRADE-119).
 *
 * @param id its id
 * @param object what it rates
 * @param objectName the name of the place or the terminal; {@code null} when nothing names it
 * @param commodityName the name of the commodity, or {@code null} without one
 * @param value its value
 * @param reportedAt when it was made
 * @param weightPercent how much it still weighs
 * @param countsUntil until when it counts unless a patch change ends it earlier
 */
public record OwnStopRating(
    @NotNull UUID id,
    @NotNull RatingObject object,
    @Nullable String objectName,
    @Nullable String commodityName,
    int value,
    @NotNull Instant reportedAt,
    @Schema(description = "100 for a new report, 50 after one half-life.") int weightPercent,
    @NotNull Instant countsUntil) {}

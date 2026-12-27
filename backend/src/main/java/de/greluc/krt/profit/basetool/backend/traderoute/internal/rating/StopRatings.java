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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The aggregates of one data version.
 *
 * @param dataVersion the version they belong to
 * @param own the caller's newest counting report on each shown object, the newest first, also
 *     before an aggregate counts it
 * @param ratings the aggregates in a fixed order; an object without one has too few reports, or
 *     none
 * @param reportable the commodity sides the asked terminals trade, whose availability can be
 *     reported
 * @param rules how the reports of each scale count
 * @param minimumMembers from how many members on there is an aggregate, shown or used by a
 *     threshold
 * @param distributionMembers from how many members on an aggregate has a distribution
 */
public record StopRatings(
    @NotNull String dataVersion,
    @NotNull @Unmodifiable List<@NotNull OwnLatestRating> own,
    @With @NotNull @Unmodifiable List<@NotNull RatingAggregate> ratings,
    @NotNull @Unmodifiable List<@NotNull RatingObject> reportable,
    @NotNull @Unmodifiable List<@NotNull RatingRule> rules,
    int minimumMembers,
    int distributionMembers) {}

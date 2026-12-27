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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.channel;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.OwnStopRating;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingAggregates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

/** Serves the stop ratings to other modules through the service the web uses. */
@Service
@Validated
@RequiredArgsConstructor
class ChannelStopRatings implements MemberStopRatings {

  private final StopRatingService ratings;
  private final RatingDisclosure disclosure;

  @NotNull
  @Override
  public StopRatingAggregates aggregates() {
    return disclosure.of(
        ratings.aggregates(), (all, cut) -> all.withRatings(RatedAnswers.list(all.ratings(), cut)));
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<OwnStopRating> own(@NotNull UUID memberId) {
    return ratings.own(memberId);
  }

  @NotNull
  @Override
  public OwnStopRating report(
      @NotNull UUID memberId, @NotNull String clientId, @NotNull StopRatingRequest request) {
    ratings.report(memberId, request, clientId);
    return ratings.own(memberId).stream()
        .filter(report -> report.object().equals(request.object()))
        .findFirst()
        .orElseThrow();
  }

  @Override
  public void delete(@NotNull UUID memberId, @NotNull UUID reportId) {
    ratings.delete(memberId, reportId);
  }
}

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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingCut;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingReporters;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Counts the members whose stored reports count at present. An aggregate shows no more than both
 * these members and the ones it was made of allow (REQ-TRADE-125).
 */
@Component
@RequiredArgsConstructor
class StoredRatingReporters implements RatingReporters {

  private final StopRatingRepository reports;
  private final LatestPatchChange patches;
  private final TradeRouteProperties properties;
  private final Clock clock;

  @NotNull
  @Override
  public RatingCut cutFor(@NotNull Set<RatingObject> objects) {
    Instant now = clock.instant();
    RatingLife life =
        new RatingLife(properties.ratings(), now, patches.liveSince(now).orElse(null));
    Map<RatingObject, Long> reporting =
        reports
            .countMembers(
                idsOf(objects, RatingObject::placeId),
                idsOf(objects, RatingObject::terminalId),
                life.countsFrom(RatingScale.DANGER),
                life.countsFrom(RatingScale.BUGS),
                life.countsFrom(RatingScale.AVAILABILITY))
            .stream()
            .collect(Collectors.toMap(RatingMemberCount::object, RatingMemberCount::members));
    TradeRouteProperties.MinMembers minMembers = properties.ratings().minMembers();
    return rating -> {
      long members = Math.min(rating.members(), reporting.getOrDefault(rating.object(), 0L));
      if (!minMembers.allowValue(members)) {
        return null;
      }
      return minMembers.allowDistribution(members) ? rating : rating.withDistribution(null);
    };
  }

  @NotNull
  private static List<UUID> idsOf(
      @NotNull Set<RatingObject> objects, @NotNull Function<RatingObject, @Nullable UUID> id) {
    return objects.stream().map(id).filter(Objects::nonNull).distinct().toList();
  }
}

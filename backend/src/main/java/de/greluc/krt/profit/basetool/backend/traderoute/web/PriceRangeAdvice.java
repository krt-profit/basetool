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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerPriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteDetail;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Adds today's price ranges to every answer with a route that can still be flown (REQ-TRADE-199).
 */
@RestControllerAdvice(basePackageClasses = PriceRangeAdvice.class)
@RequiredArgsConstructor
class PriceRangeAdvice extends AnswerAdvice {

  private static final List<RouteAnswer<?>> PRICED =
      RouteAnswer.EVERY.stream()
          .filter(answer -> answer.type() != FlightHistoryDetail.class)
          .toList();

  private final AnswerPriceRanges ranges;

  @Override
  boolean changes(@NotNull Class<?> type) {
    return PRICED.stream().anyMatch(answer -> answer.type() == type);
  }

  @NotNull
  @Override
  Object changed(@NotNull Object answer) {
    if (answer instanceof MissionRouteDetail route && route.frozen()) {
      return answer;
    }
    return PRICED.stream()
        .filter(priced -> priced.type().isInstance(answer))
        .findFirst()
        .map(priced -> filled(priced, answer))
        .orElse(answer);
  }

  @NotNull
  private <T> Object filled(@NotNull RouteAnswer<T> priced, @NotNull Object answer) {
    return ranges.in(priced.type().cast(answer), priced.walk());
  }
}

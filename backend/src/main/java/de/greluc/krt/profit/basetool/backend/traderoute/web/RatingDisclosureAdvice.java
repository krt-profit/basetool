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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatings;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Cuts the aggregates in every answer of the tool's pages to what may be shown (REQ-TRADE-125). */
@RestControllerAdvice(basePackageClasses = RatingDisclosureAdvice.class)
@RequiredArgsConstructor
class RatingDisclosureAdvice extends AnswerAdvice {

  private static final List<Rated<?>> RATED =
      Stream.<Rated<?>>concat(
              RouteAnswer.EVERY.stream().map(Rated::of),
              Stream.of(
                  new Rated<>(
                      RouteChoicesResponse.class,
                      (choices, cut) ->
                          choices.withTerminals(
                              choices.terminals().stream()
                                  .map(terminal ->
                                      terminal
                                          .withDanger(RatedAnswers.rating(terminal.danger(), cut))
                                          .withBugs(RatedAnswers.rating(terminal.bugs(), cut)))
                                  .toList())),
                  new Rated<>(
                      StopRatings.class,
                      (ratings, cut) ->
                          ratings.withRatings(RatedAnswers.list(ratings.ratings(), cut)))))
          .toList();

  private final RatingDisclosure disclosure;

  @Override
  boolean changes(@NotNull Class<?> type) {
    return RATED.stream().anyMatch(rated -> rated.type() == type);
  }

  @NotNull
  @Override
  Object changed(@NotNull Object answer) {
    return RATED.stream()
        .filter(rated -> rated.type().isInstance(answer))
        .findFirst()
        .map(rated -> rated.shown(answer, disclosure))
        .orElse(answer);
  }

  /**
   * An answer that holds aggregates.
   *
   * @param type its type
   * @param walk how to reach them
   * @param <T> its type
   */
  private record Rated<T>(@NotNull Class<T> type, @NotNull RatingDisclosure.Walk<T> walk) {

    @NotNull
    private static <T> Rated<T> of(@NotNull RouteAnswer<T> answer) {
      return new Rated<>(
          answer.type(), (body, cut) -> answer.walk().over(body, RatedAnswers.stops(cut)));
    }

    @NotNull
    private Object shown(@NotNull Object body, @NotNull RatingDisclosure disclosure) {
      return disclosure.of(type.cast(body), walk);
    }
  }
}

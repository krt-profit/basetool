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
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteOpened;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Hides the aggregates of too few members in every answer of the tool's pages (REQ-TRADE-125). */
@RestControllerAdvice(basePackageClasses = RatingDisclosureAdvice.class)
@RequiredArgsConstructor
class RatingDisclosureAdvice implements ResponseBodyAdvice<Object> {

  private static final List<Rated<?>> RATED =
      List.of(
          new Rated<>(RouteJob.class, RatedAnswers::job),
          new Rated<>(
              SavedRouteOpened.class,
              (opened, shown) -> opened.withJob(RatedAnswers.job(opened.job(), shown))),
          new Rated<>(
              SharedRouteOpened.class,
              (opened, shown) -> opened.withJob(RatedAnswers.job(opened.job(), shown))),
          new Rated<>(
              UnitRouteOpened.class,
              (opened, shown) -> opened.withJob(RatedAnswers.job(opened.job(), shown))),
          new Rated<>(
              MemberFlight.class,
              (flight, shown) -> flight.withRoute(RatedAnswers.route(flight.route(), shown))),
          new Rated<>(
              FlightHistoryDetail.class,
              (flight, shown) -> flight.withRoute(RatedAnswers.route(flight.route(), shown))),
          new Rated<>(
              MissionRouteDetail.class,
              (route, shown) -> route.withPlan(RatedAnswers.route(route.plan(), shown))),
          new Rated<>(
              SavedRouteDetail.class,
              (route, shown) -> route.withPlan(RatedAnswers.route(route.plan(), shown))),
          new Rated<>(
              UnitRouteDetail.class,
              (route, shown) -> route.withPlan(RatedAnswers.route(route.plan(), shown))),
          new Rated<>(
              RouteChoicesResponse.class,
              (choices, shown) ->
                  choices.withTerminals(
                      choices.terminals().stream()
                          .map(terminal ->
                              terminal
                                  .withDanger(RatedAnswers.rating(terminal.danger(), shown))
                                  .withBugs(RatedAnswers.rating(terminal.bugs(), shown)))
                          .toList())),
          new Rated<>(
              StopRatings.class,
              (ratings, shown) ->
                  ratings.withRatings(ratings.ratings().stream().filter(shown).toList())));

  private final RatingDisclosure disclosure;

  @Override
  public boolean supports(
      @NotNull MethodParameter returnType,
      @NotNull Class<? extends HttpMessageConverter<?>> converterType) {
    return RATED.stream().anyMatch(rated -> rated.type() == returnType.getParameterType());
  }

  @Nullable
  @Override
  public Object beforeBodyWrite(
      @Nullable Object body,
      @NotNull MethodParameter returnType,
      @NotNull MediaType selectedContentType,
      @NotNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
      @NotNull ServerHttpRequest request,
      @NotNull ServerHttpResponse response) {
    if (body == null) {
      return null;
    }
    return RATED.stream()
        .filter(rated -> rated.type().isInstance(body))
        .findFirst()
        .map(rated -> rated.shown(body, disclosure))
        .orElse(body);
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
    private Object shown(@NotNull Object body, @NotNull RatingDisclosure disclosure) {
      return disclosure.of(type.cast(body), walk);
    }
  }
}

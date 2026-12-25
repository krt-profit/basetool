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

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * A trade-route rule that refuses the request, carrying its {@link TradeRouteProblemCode}; the
 * status and the RFC 7807 {@code code} follow from it.
 */
@Getter
public final class TradeRouteProblemException extends DomainProblem {

  /** The problem code the response carries. */
  private final TradeRouteProblemCode problemCode;

  /** The id an unknown-reference refusal is about; {@code null} for every other code. */
  private final @Nullable UnknownRouteReference unknownReference;

  /** The names of the systems out of reach; empty for every other code. */
  private final @NotNull @Unmodifiable List<String> unreachableSystems;

  /** The position of the refused ship in the request's list; {@code null} for every other code. */
  private final @Nullable Integer shipEntry;

  /** When asking again may help; {@code null} for a refusal that stays. */
  private final @Nullable Duration retryAfter;

  /**
   * Creates the exception.
   *
   * @param problemCode the code, which fixes the status
   * @param messageKey the bundle key of the detail
   */
  public TradeRouteProblemException(
      @NotNull TradeRouteProblemCode problemCode, @NotNull String messageKey) {
    this(problemCode, messageKey, null, List.of(), null, null);
  }

  private TradeRouteProblemException(
      @NotNull TradeRouteProblemCode problemCode,
      @NotNull String messageKey,
      @Nullable UnknownRouteReference unknownReference,
      @NotNull List<String> unreachableSystems,
      @Nullable Integer shipEntry,
      @Nullable Duration retryAfter) {
    super(messageKey);
    this.problemCode = problemCode;
    this.unknownReference = unknownReference;
    this.unreachableSystems = List.copyOf(unreachableSystems);
    this.shipEntry = shipEntry;
    this.retryAfter = retryAfter;
  }

  /**
   * Creates the refusal of an id that names nothing the member may use.
   *
   * @param messageKey the bundle key of the detail
   * @param pointer the JSON Pointer of the value or list in the {@link RouteRequest} that holds the
   *     id
   * @param id the id
   * @return the exception
   */
  @NotNull
  public static TradeRouteProblemException unknownReference(
      @NotNull String messageKey, @NotNull String pointer, @NotNull UUID id) {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_UNKNOWN_REFERENCE,
        messageKey,
        new UnknownRouteReference(pointer, id),
        List.of(),
        null,
        null);
  }

  /**
   * Creates the refusal of a ship that cannot fly the route.
   *
   * @param problemCode the code, which fixes the status
   * @param messageKey the bundle key of the detail
   * @param entry the position of its entry in the request's list
   * @return the exception
   */
  @NotNull
  public static TradeRouteProblemException ship(
      @NotNull TradeRouteProblemCode problemCode, @NotNull String messageKey, int entry) {
    return new TradeRouteProblemException(problemCode, messageKey, null, List.of(), entry, null);
  }

  /**
   * Creates the refusal of terminals that cannot all reach each other.
   *
   * @param systemNames the names of the star systems out of reach
   * @return the exception
   */
  @NotNull
  public static TradeRouteProblemException unreachable(@NotNull List<String> systemNames) {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_SYSTEM_UNREACHABLE,
        "error.traderoute.terminals.systemUnreachable",
        null,
        systemNames,
        null,
        null);
  }

  /**
   * Creates the refusal of a request that may work a little later.
   *
   * @param problemCode the code, which fixes the status
   * @param messageKey the bundle key of the detail
   * @param retryAfter when asking again may help
   * @return the exception
   */
  @NotNull
  public static TradeRouteProblemException retryLater(
      @NotNull TradeRouteProblemCode problemCode,
      @NotNull String messageKey,
      @NotNull Duration retryAfter) {
    return new TradeRouteProblemException(
        problemCode, messageKey, null, List.of(), null, retryAfter);
  }

  @Override
  public HttpStatus status() {
    return problemCode.status();
  }

  @Override
  public String code() {
    return problemCode.code();
  }

  @NotNull
  @Override
  public String logLabel() {
    return "Trade-route rule";
  }

  /**
   * Adds the systems out of reach to the problem body.
   *
   * @return {@code starSystems} with their names, or nothing for every other code
   */
  @NotNull
  @Unmodifiable
  @Override
  public Map<String, Object> extraProperties() {
    return unreachableSystems.isEmpty() ? Map.of() : Map.of("starSystems", unreachableSystems);
  }

  /**
   * Names the time to wait.
   *
   * @return {@code Retry-After} in whole seconds, at least one, or nothing for a lasting refusal
   */
  @NotNull
  @Unmodifiable
  @Override
  public Map<String, String> responseHeaders() {
    return retryAfter == null
        ? Map.of()
        : Map.of(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, retryAfter.toSeconds())));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<String, ?> logExtra() {
    return Map.of("tradeRouteCode", problemCode.code());
  }
}

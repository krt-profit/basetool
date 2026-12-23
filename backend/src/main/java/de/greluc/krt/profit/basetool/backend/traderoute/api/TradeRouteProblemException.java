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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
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

  /**
   * Creates the exception.
   *
   * @param problemCode the code, which fixes the status
   * @param messageKey the bundle key of the detail
   */
  public TradeRouteProblemException(
      @NotNull TradeRouteProblemCode problemCode, @NotNull String messageKey) {
    this(problemCode, messageKey, null, List.of());
  }

  private TradeRouteProblemException(
      @NotNull TradeRouteProblemCode problemCode,
      @NotNull String messageKey,
      @Nullable UnknownRouteReference unknownReference,
      @NotNull List<String> unreachableSystems) {
    super(messageKey);
    this.problemCode = problemCode;
    this.unknownReference = unknownReference;
    this.unreachableSystems = List.copyOf(unreachableSystems);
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
        List.of());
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
        systemNames);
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

  @NotNull
  @Unmodifiable
  @Override
  public Map<String, ?> logExtra() {
    return Map.of("tradeRouteCode", problemCode.code());
  }
}

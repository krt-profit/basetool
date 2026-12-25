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

package de.greluc.krt.profit.basetool.testsupport.exchange;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One operation of the relay seam.
 *
 * @param method the HTTP method on both sides
 * @param gatewayPath the gateway route below {@link ExchangeSeam#GATEWAY_PREFIX} that relays it,
 *     empty for the service document
 * @param relayPath the backend path below {@link ExchangeSeam#RELAY_PREFIX}
 * @param capability the capability both sides demand, or {@link ExchangeSeam#PER_KIND_CAPABILITY}
 * @param paged whether the relay passes {@link ExchangeSeam#PAGE_PARAMETERS} on
 * @param requestSchema the published schema of the body, or {@code null} for none
 * @param responseSchema the published schema of the backend's answer, or of its {@code
 *     answerMember}; {@code null} when the gateway stages the answer instead of relaying it
 * @param answerMember the one member of the answer the gateway takes over, or {@code null} when it
 *     relays the whole answer
 */
public record RelayOperation(
    @NotNull String method,
    @NotNull String gatewayPath,
    @NotNull String relayPath,
    @NotNull String capability,
    boolean paged,
    @Nullable String requestSchema,
    @Nullable String responseSchema,
    @Nullable String answerMember) {

  /**
   * Creates an operation whose whole answer the gateway relays.
   *
   * @param method the HTTP method on both sides
   * @param gatewayPath the gateway route below {@link ExchangeSeam#GATEWAY_PREFIX}
   * @param relayPath the backend path below {@link ExchangeSeam#RELAY_PREFIX}
   * @param capability the capability both sides demand, or {@link ExchangeSeam#PER_KIND_CAPABILITY}
   * @param paged whether the relay passes {@link ExchangeSeam#PAGE_PARAMETERS} on
   * @param requestSchema the published schema of the body, or {@code null} for none
   * @param responseSchema the published schema of the answer, or {@code null} when it is staged
   */
  public RelayOperation(
      @NotNull String method,
      @NotNull String gatewayPath,
      @NotNull String relayPath,
      @NotNull String capability,
      boolean paged,
      @Nullable String requestSchema,
      @Nullable String responseSchema) {
    this(method, gatewayPath, relayPath, capability, paged, requestSchema, responseSchema, null);
  }

  /**
   * Renders the backend side as {@code GET /api/v1/exchange/me/stock}.
   *
   * @return the method and the full backend path
   */
  public @NotNull String relayed() {
    return method + " " + ExchangeSeam.RELAY_PREFIX + relayPath;
  }

  /**
   * Renders the gateway side as {@code GET /exchange/v1/me/stock}.
   *
   * @return the method and the full gateway path
   */
  public @NotNull String gateway() {
    return method + " " + ExchangeSeam.GATEWAY_PREFIX + gatewayPath;
  }

  /**
   * Tells whether the operation admits any other usable capability until the end of the catalogue
   * scope transition.
   *
   * @return {@code true} when {@link ExchangeSeam#SCOPE_TRANSITION_PATHS} lists the gateway route
   */
  public boolean scopeTransition() {
    return ExchangeSeam.SCOPE_TRANSITION_PATHS.contains(gatewayPath);
  }
}

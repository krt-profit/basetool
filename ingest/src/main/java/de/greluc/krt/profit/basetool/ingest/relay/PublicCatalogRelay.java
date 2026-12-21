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

package de.greluc.krt.profit.basetool.ingest.relay;

import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Relays a public catalogue read to the backend in the gateway's own name (REQ-CATX-016), through
 * {@link ExchangeRelay#forwardAsGateway}: nothing of the caller is sent.
 *
 * <p>The route has its own circuit breaker ({@value #BREAKER}) and bulkhead ({@value #BULKHEAD}),
 * so anonymous load never takes the member relay's capacity.
 */
@Service
public class PublicCatalogRelay {

  /** The name of the public catalogue's circuit breaker. */
  public static final String BREAKER = "catalogPublic";

  /** The name of the bulkhead that bounds how many public reads are relayed at once. */
  public static final String BULKHEAD = "catalogPublic";

  /** The backend's public catalogue domains, the prefix of every relayed path. */
  public static final String BACKEND = "/api/v1/exchange/public/catalog/domains/";

  /** The detail of a read refused for want of a bulkhead slot. */
  static final String BUSY_DETAIL =
      "The gateway is relaying as many public catalogue reads as it admits at once; retry after"
          + " Retry-After.";

  private final CircuitBreaker circuitBreaker;
  private final Bulkhead bulkhead;
  private final ExchangeRelay exchangeRelay;
  private final ExchangeRefusals refusals;

  /**
   * Creates the relay with its own breaker and bulkhead.
   *
   * @param circuitBreakerRegistry supplies the {@value #BREAKER} breaker
   * @param bulkheadRegistry supplies the {@value #BULKHEAD} bulkhead
   * @param exchangeRelay sends the read and interprets and counts the backend's answer
   * @param refusals counts a read refused for want of a slot
   */
  public PublicCatalogRelay(
      @NotNull CircuitBreakerRegistry circuitBreakerRegistry,
      @NotNull BulkheadRegistry bulkheadRegistry,
      @NotNull ExchangeRelay exchangeRelay,
      @NotNull ExchangeRefusals refusals) {
    this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(BREAKER);
    this.bulkhead = bulkheadRegistry.bulkhead(BULKHEAD);
    this.exchangeRelay = exchangeRelay;
    this.refusals = refusals;
  }

  /**
   * Relays one public read within the {@value #BULKHEAD} bulkhead.
   *
   * @param path the path below {@link #BACKEND}, checked by the caller, without a query
   * @return the backend's answer as the exchange contract allows it, or {@code 503 RELAY_BUSY}
   */
  public @NotNull ExchangeRelay.Result forward(@NotNull String path) {
    if (!bulkhead.tryAcquirePermission()) {
      refusals.count(ExchangeRefusals.RELAY_BUSY, MetricNames.EXCHANGE_CLIENT_NONE);
      return new ExchangeRelay.Result(
          HttpStatus.SERVICE_UNAVAILABLE.value(), null, ExchangeRefusals.RELAY_BUSY, BUSY_DETAIL);
    }
    try {
      return exchangeRelay.forwardAsGateway(BACKEND + path, circuitBreaker);
    } finally {
      bulkhead.onComplete();
    }
  }

  /** Counts a usable answer the gateway passed on. */
  public void countPassedOn() {
    exchangeRelay.countPassedOn(MetricNames.EXCHANGE_CLIENT_NONE);
  }

  /** Counts a usable answer the gateway refused because it broke its public schema. */
  public void countContractBroken() {
    exchangeRelay.countContractBroken(MetricNames.EXCHANGE_CLIENT_NONE);
  }
}

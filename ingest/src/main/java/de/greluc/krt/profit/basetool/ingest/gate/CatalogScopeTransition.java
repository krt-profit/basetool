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

package de.greluc.krt.profit.basetool.ingest.gate;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeScopeTransitionProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Decides the catalogue scope transition of {@code catalog/resolve} and {@code catalog/locations}
 * (REQ-CATX-028): a request holding the catalogue domain's read scope is admitted; until the
 * configured end a request holding any other usable capability is admitted too and counted per
 * client and route; from the end on it is refused.
 */
@Component
public class CatalogScopeTransition {

  /** The {@code route} label of {@code POST /exchange/v1/catalog/resolve}. */
  public static final String ROUTE_RESOLVE = "resolve";

  /** The {@code route} label of {@code GET /exchange/v1/catalog/locations}. */
  public static final String ROUTE_LOCATIONS = "locations";

  /** Every {@code route} label, registered at zero. */
  static final @Unmodifiable List<String> ROUTE_LABELS = List.of(ROUTE_RESOLVE, ROUTE_LOCATIONS);

  private final ExchangeScopeTransitionProperties properties;
  private final MeterRegistry meterRegistry;
  private final Clock clock;

  /**
   * Creates the transition on the system clock.
   *
   * @param properties the end of the transition
   * @param meterRegistry holds the use counter and the end gauge
   */
  @Autowired
  public CatalogScopeTransition(
      @NotNull ExchangeScopeTransitionProperties properties, @NotNull MeterRegistry meterRegistry) {
    this(properties, meterRegistry, Clock.systemUTC());
  }

  /**
   * Creates the transition on the given clock, so a test can stand on either side of the end.
   *
   * @param properties the end of the transition
   * @param meterRegistry holds the use counter and the end gauge
   * @param clock the time source
   */
  CatalogScopeTransition(
      @NotNull ExchangeScopeTransitionProperties properties,
      @NotNull MeterRegistry meterRegistry,
      @NotNull Clock clock) {
    this.properties = properties;
    this.meterRegistry = meterRegistry;
    this.clock = clock;
  }

  /** Registers the use counter of every route at zero and the gauge of the end. */
  @PostConstruct
  void register() {
    ROUTE_LABELS.forEach(route -> counter(MetricNames.EXCHANGE_CLIENT_NONE, route));
    Gauge.builder(
            MetricNames.EXCHANGE_SCOPE_TRANSITION_END,
            properties,
            transition -> transition.end().getEpochSecond())
        .description("Epoch seconds at which the catalogue scope transition ends.")
        .baseUnit("seconds")
        .register(meterRegistry);
  }

  /**
   * Tells whether the transition still runs.
   *
   * @return {@code true} before the configured end
   */
  public boolean open() {
    return clock.instant().isBefore(properties.end());
  }

  /**
   * Returns the configured end.
   *
   * @return the instant from which a request without the domain scope is refused
   */
  public @NotNull Instant end() {
    return properties.end();
  }

  /**
   * Tells whether the registry gate lets a request through: its route's capability is usable, or
   * the route takes part in the transition, the transition runs and some capability is usable. A
   * request let through on the transition alone is decided and counted by {@link #admit}.
   *
   * @param route the matched route
   * @param usable the capabilities both the token and the registry hold
   * @return {@code true} when the request passes the gate's scope check
   */
  public boolean passesGate(@NotNull ExchangeRoutes.Route route, @NotNull Set<String> usable) {
    return route.admits(usable) || (route.scopeTransition() && open() && !usable.isEmpty());
  }

  /**
   * Decides one request of a transition route and counts it when only the transition admits it.
   *
   * @param scope the catalogue domain's read scope the request needs
   * @param usable the capabilities both the token and the registry hold
   * @param clientId the registry client, the counter's {@code client_id}
   * @param route {@link #ROUTE_RESOLVE} or {@link #ROUTE_LOCATIONS}
   * @return how the request is admitted, or {@link Admission#REFUSED}
   */
  public @NotNull Admission admit(
      @NotNull String scope,
      @NotNull Set<String> usable,
      @NotNull String clientId,
      @NotNull String route) {
    if (usable.contains(scope)) {
      return Admission.DOMAIN;
    }
    if (!open() || usable.isEmpty()) {
      return Admission.REFUSED;
    }
    counter(clientId, route).increment();
    return Admission.TRANSITION;
  }

  /**
   * Returns the use counter of one client and route.
   *
   * @param clientId the {@code client_id} label
   * @param route the {@code route} label
   * @return the counter
   */
  private @NotNull Counter counter(@NotNull String clientId, @NotNull String route) {
    return meterRegistry.counter(
        MetricNames.EXCHANGE_SCOPE_TRANSITION_USES,
        MetricNames.TAG_CLIENT_ID,
        clientId,
        MetricNames.TAG_ROUTE,
        route);
  }

  /** How a request of a transition route is admitted. */
  public enum Admission {

    /** The request holds the catalogue domain's read scope. */
    DOMAIN,

    /** Only the running transition admits the request; it was counted. */
    TRANSITION,

    /** Neither the domain scope nor the transition admits the request. */
    REFUSED
  }
}

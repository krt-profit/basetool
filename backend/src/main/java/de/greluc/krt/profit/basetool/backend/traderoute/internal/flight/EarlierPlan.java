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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Another route of a flight: an edit step to undo or to repeat (REQ-TRADE-147), or the route before
 * a deviating tick (REQ-TRADE-140).
 */
@Entity
@Immutable
@Table(name = "trade_route_flight_plan")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class EarlierPlan {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Column(name = "flight_id", nullable = false)
  private UUID flightId;

  /** Its place among the edit steps, or {@code null} for the route before a tick. */
  @Column(name = "edit_step")
  @Nullable
  private Integer editStep;

  /** The loading job whose tick replaced it, or {@code null} for an edit step. */
  @Column(name = "loading_id")
  @Nullable
  private UUID loadingId;

  /** The route counter once it was replaced. */
  @Column(name = "route_counter", nullable = false)
  private long routeCounter;

  @Embedded private FlightPlan plan;

  /** Keeps the route of an edit step. */
  @NotNull
  static EarlierPlan ofStep(@NotNull Flight flight, int step) {
    EarlierPlan kept = of(flight);
    kept.editStep = step;
    return kept;
  }

  /** Keeps the route before a tick re-plans it. */
  @NotNull
  static EarlierPlan beforeTick(@NotNull Flight flight, @NotNull UUID loadingId) {
    EarlierPlan kept = of(flight);
    kept.loadingId = loadingId;
    return kept;
  }

  @NotNull
  private static EarlierPlan of(@NotNull Flight flight) {
    EarlierPlan kept = new EarlierPlan();
    kept.flightId = flight.getId();
    kept.routeCounter = flight.getRouteCounter() + 1;
    kept.plan = flight.getPlan();
    return kept;
  }
}

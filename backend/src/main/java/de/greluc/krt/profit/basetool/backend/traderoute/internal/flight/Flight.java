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

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOrigin;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The one route a member or the fleet of a mission route flies. Every write locks the row first, so
 * that a step and a mark never collide; each names what it is based on itself (REQ-TRADE-143).
 */
@Entity
@Table(name = "trade_route_flight")
@Getter
@Setter
@NoArgsConstructor
class Flight extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The member; the row is deleted with the member. */
  @Column(name = "user_id", updatable = false)
  @Nullable
  private UUID userId;

  @Column(name = "mission_route_id", updatable = false)
  @Nullable
  private UUID missionRouteId;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, updatable = false)
  private List<FlownUnit> fleet = List.of();

  /** The id of the request that started it, or {@code null} when it carried none. */
  @Column(name = "start_id", updatable = false)
  @Nullable
  private UUID startId;

  /** The route job that request named, or {@code null} for a mission flight. */
  @Column(name = "start_job_id", updatable = false)
  @Nullable
  private UUID startJobId;

  /** The place of the route in the result of that job, or {@code null} without one. */
  @Column(name = "start_route_index", updatable = false)
  @Nullable
  private Integer startRouteIndex;

  /** What it was started from. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source_kind", nullable = false, updatable = false)
  private FlightSourceKind sourceKind;

  /** The saved or the unit route it was started from, or {@code null}; that route may be gone. */
  @Column(name = "source_id", updatable = false)
  @Nullable
  private UUID sourceId;

  /** What a saved route was called at the start, or {@code null} for any other source. */
  @Column(name = "source_name", updatable = false)
  @Nullable
  private String sourceName;

  @Column(name = "started_at", nullable = false, updatable = false)
  private Instant startedAt;

  /** When somebody last changed it; without a change it expires. */
  @Column(name = "last_write_at", nullable = false)
  private Instant lastWriteAt;

  /** The exchange client behind the last write, or {@code null} for the web. */
  @Column(name = "last_client")
  @Nullable
  private String lastClient;

  /**
   * The kind of device behind the last write to a member's own flight in the web, if it was named.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "last_device")
  @Nullable
  private FlightDevice lastDevice;

  /** Twice the position of the stop, one more on the leg after it. */
  @Column(name = "position_step", nullable = false)
  private int positionStep;

  /** The counter of the steps on and back. */
  @Column(name = "step_counter", nullable = false)
  private int stepCounter;

  /** The counter of the stops, the plan and the marks. */
  @Column(name = "route_counter", nullable = false)
  private long routeCounter;

  /** The place of {@link #plan} among the edit steps since the last tick. */
  @Column(name = "edit_cursor", nullable = false)
  private int editCursor;

  /** What the route counts with for each ship, frozen at the start. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<RouteJobShip> ships;

  /** The route as it stands. */
  @Embedded private FlightPlan plan;

  /** The profit planned at the start, in aUEC. */
  @Column(name = "planned_profit", nullable = false, updatable = false)
  private BigDecimal plannedProfit;

  /**
   * Lets a route be flown from its first stop on. It counts as a full plan of its own.
   *
   * @param request the request it answers
   * @param ships what it counts with for each ship
   * @param route the route
   * @param dataVersion the data it was computed on
   * @param at when it starts
   * @return the flight, still without a holder and a source
   */
  @NotNull
  static Flight of(
      @NotNull RouteRequest request,
      @NotNull List<RouteJobShip> ships,
      @NotNull TradeRoute route,
      @NotNull String dataVersion,
      @NotNull Instant at) {
    Flight flight = new Flight();
    flight.setStartedAt(at.truncatedTo(ChronoUnit.MICROS));
    flight.setShips(ships);
    flight.setPlan(new FlightPlan(request, route.withChange(null), dataVersion, 0));
    flight.setPlannedProfit(route.profit());
    return flight;
  }

  /**
   * Takes over a plan. Its route is marked as an estimate only as far as the ships tell a reason
   * (REQ-TRADE-104), so they are set first.
   *
   * @param plan the plan
   */
  void setPlan(@NotNull FlightPlan plan) {
    this.plan = plan.toldWith(ships);
  }

  /**
   * Names the computed route it was started with.
   *
   * @return the job and the place of the route, or {@code null} for a mission flight
   */
  @Nullable
  FlightOrigin startedFrom() {
    return startJobId == null || startRouteIndex == null
        ? null
        : new FlightOrigin(startJobId, startRouteIndex);
  }

  /**
   * Whether the fleet of a mission route flies it.
   *
   * @return {@code false} for a member's own flight
   */
  boolean isOfMission() {
    return missionRouteId != null;
  }

  /**
   * Finds the drives a member outside the mission's circle may not see (REQ-TRADE-104).
   *
   * @return none for a member's own flight
   */
  @NotNull
  ConcealedDrives loadoutDrives() {
    return isOfMission()
        ? ConcealedDrives.in(
            plan.getRequest().ships(), fleet.stream().map(FlownUnit::withLoadout).toList())
        : ConcealedDrives.NONE;
  }

  /**
   * Names the mission route of a mission flight.
   *
   * @return the route
   */
  @NotNull
  UUID flownRouteId() {
    return Objects.requireNonNull(missionRouteId);
  }

  /**
   * Names the member of a personal flight.
   *
   * @return the member
   */
  @NotNull
  UUID pilotId() {
    return Objects.requireNonNull(userId);
  }
}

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
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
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
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * The one route a member flies. Every write locks the row first, so that a step and a mark never
 * collide; each names what it is based on itself (REQ-TRADE-143).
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
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** What it was started from. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source_kind", nullable = false, updatable = false)
  private FlightSourceKind sourceKind;

  /** The saved or the unit route it was started from, or {@code null}; that route may be gone. */
  @Column(name = "source_id", updatable = false)
  @Nullable
  private UUID sourceId;

  /** What that route was called at the start, or {@code null} without one. */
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

  /** Twice the position of the stop, one more on the leg after it. */
  @Column(name = "position_step", nullable = false)
  private int positionStep;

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
}

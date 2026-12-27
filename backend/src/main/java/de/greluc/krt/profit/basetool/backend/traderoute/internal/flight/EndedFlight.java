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

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import jakarta.persistence.Column;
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
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * An ended flight in its member's history or with its mission route; nothing changes it
 * (REQ-TRADE-150, REQ-TRADE-152).
 */
@Entity
@Immutable
@Table(name = "trade_route_flight_history")
@Getter
@Setter
@NoArgsConstructor
class EndedFlight {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The member; the row is deleted with the member. */
  @Column(name = "user_id")
  @Nullable
  private UUID userId;

  @Column(name = "mission_route_id")
  @Nullable
  private UUID missionRouteId;

  /** The id of the request that started it, or {@code null} when it carried none. */
  @Column(name = "start_id")
  @Nullable
  private UUID startId;

  @Enumerated(EnumType.STRING)
  @Column(name = "source_kind", nullable = false)
  private FlightSourceKind sourceKind;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private FlightOutcome outcome;

  /** The stop the convoy was at or left last, counted from one. */
  @Column(name = "stop_reached", nullable = false)
  private int stopReached;

  @Column(name = "stop_count", nullable = false)
  private int stopCount;

  @Column(name = "ship_count", nullable = false)
  private int shipCount;

  /** The stop sequence. */
  @Column(nullable = false)
  private String title;

  /** The margin of what was sold, in aUEC. */
  @Column(name = "earned_profit", nullable = false)
  private BigDecimal earnedProfit;

  /** The profit planned at the start, in aUEC. */
  @Column(name = "planned_profit", nullable = false)
  private BigDecimal plannedProfit;

  @Column(name = "ended_at", nullable = false)
  private Instant endedAt;

  /** What the route counted with for each ship. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<RouteJobShip> ships;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private RouteRequest request;

  /** The final route without any time. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private TradeRoute route;

  /** The data the final route was planned on. */
  @Column(name = "data_version", nullable = false)
  private String dataVersion;

  /** The loading jobs with what was traded. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "loading_jobs", nullable = false)
  private List<FlightHistoryDetail.Trade> trades;
}

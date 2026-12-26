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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The stored loading job of a flight. Prices are hundredths of an aUEC per SCU. */
@Entity
@Table(name = "trade_route_flight_loading")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class FlightLoading extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Column(name = "flight_id", nullable = false, updatable = false)
  private UUID flightId;

  @Column(name = "stop_index", nullable = false, updatable = false)
  private int stopIndex;

  @Column(name = "ship_index", nullable = false, updatable = false)
  private int shipIndex;

  @Column(name = "commodity_id", nullable = false, updatable = false)
  private UUID commodityId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private TradeSide side;

  @Column(name = "planned_scu", nullable = false)
  private int plannedScu;

  @Column(name = "planned_price", nullable = false)
  private long plannedPrice;

  @Column(name = "actual_scu")
  @Nullable
  private Integer actualScu;

  @Column(name = "actual_price")
  @Nullable
  private Long actualPrice;

  @Column(name = "ticked_by")
  @Nullable
  private UUID tickedBy;

  /**
   * Stores a job nobody ticked yet.
   *
   * @param flightId the flight
   * @param job what is planned
   * @return the row
   */
  @NotNull
  static FlightLoading of(@NotNull UUID flightId, @NotNull FlownTrade job) {
    FlightLoading row = new FlightLoading();
    row.flightId = flightId;
    row.stopIndex = job.key().stop();
    row.shipIndex = job.key().ship();
    row.commodityId = job.key().commodityId();
    row.side = job.key().side();
    row.plan(job);
    return row;
  }

  /** Takes over the planned quantity and price; the version moves only when one of them changes. */
  void plan(@NotNull FlownTrade job) {
    this.plannedScu = job.plannedScu();
    this.plannedPrice = job.plannedPrice();
  }

  /**
   * Ticks the job, or unticks it without anything traded.
   *
   * @param actual what was traded, or {@code null}
   * @param memberId who ticked it, or {@code null} where nobody is named
   */
  void setActual(FlownTrade.@Nullable Actual actual, @Nullable UUID memberId) {
    this.actualScu = actual == null ? null : actual.scu();
    this.actualPrice = actual == null ? null : actual.price();
    this.tickedBy = actual == null ? null : memberId;
  }

  /** Whether the job is ticked. */
  boolean isTicked() {
    return actualScu != null;
  }

  @NotNull
  FlownTrade.Key key() {
    return new FlownTrade.Key(stopIndex, shipIndex, commodityId, side);
  }

  /** Describes the job without its row. */
  @NotNull
  FlownTrade job() {
    return new FlownTrade(
        key(),
        plannedScu,
        plannedPrice,
        actualScu == null || actualPrice == null
            ? null
            : new FlownTrade.Actual(actualScu, actualPrice));
  }
}

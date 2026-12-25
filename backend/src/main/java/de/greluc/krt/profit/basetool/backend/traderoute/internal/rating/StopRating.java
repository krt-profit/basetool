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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** One member's report about a stop; a report is replaced or deleted, never changed. */
@Entity
@Immutable
@Table(name = "trade_route_stop_rating")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StopRating {

  /** Surrogate primary key; a replacing report brings its own. */
  @Id private UUID id;

  /** The member who reports, for the weighting and the member's own list only. */
  @Column(name = "user_id", nullable = false)
  private UUID userId;

  /** The scale. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 12)
  private RatingScale scale;

  /** The starmap object of the place, for danger. */
  @Column(name = "place_id")
  @Nullable
  private UUID placeId;

  /** The terminal, for bugs and availability. */
  @Column(name = "terminal_id")
  @Nullable
  private UUID terminalId;

  /** The commodity, for availability. */
  @Column(name = "commodity_id")
  @Nullable
  private UUID commodityId;

  /** The terminal's side, for availability. */
  @Enumerated(EnumType.STRING)
  @Column(length = 8)
  @Nullable
  private TradeSide side;

  /** The value on the scale. */
  @Column(nullable = false)
  private short rating;

  /** When the member reported. */
  @Column(name = "reported_at", nullable = false)
  private Instant reportedAt;

  /** The UTC calendar day of the report. */
  @Column(name = "report_day", nullable = false)
  private LocalDate reportDay;

  /** Through which client the report came; no surface shows it. */
  @Column(nullable = false, length = 64)
  private String origin;

  /** The replaced value of the same day that counts until this one does. */
  @Column(name = "counted_rating")
  @Nullable
  private Short countedRating;

  /** When the replaced value was reported. */
  @Column(name = "counted_at")
  @Nullable
  private Instant countedAt;

  /**
   * Finds the value that counts at a full hour.
   *
   * @param hour the time the aggregates stand for
   * @return the report's own value once it is that old, else the one it replaced, or {@code null}
   *     when neither is
   */
  @Nullable
  Observation observedBy(@NotNull Instant hour) {
    if (!reportedAt.isAfter(hour)) {
      return new Observation(rating, reportedAt);
    }
    return countedRating == null || countedAt == null || countedAt.isAfter(hour)
        ? null
        : new Observation(countedRating, countedAt);
  }

  /**
   * Names what the report rates.
   *
   * @return the object
   */
  @NotNull
  public RatingObject object() {
    return new RatingObject(scale, placeId, terminalId, commodityId, side);
  }

  /**
   * What a member observed at one time.
   *
   * @param value the value on the scale
   * @param at when it was reported
   */
  record Observation(int value, @NotNull Instant at) {}
}

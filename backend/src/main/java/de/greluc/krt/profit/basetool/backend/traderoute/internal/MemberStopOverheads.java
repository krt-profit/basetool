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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The stop overheads and convoy surcharges a member set, one row per member with its own version
 * (REQ-TRADE-027). A missing row and an empty column both mean the default.
 */
@Entity
@Table(name = "trade_route_stop_overheads")
@Setter
@NoArgsConstructor
public class MemberStopOverheads extends AbstractEntity<UUID> {

  /** The member's id; the row is deleted with the member. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @Column(name = "user_id")
  @Setter(onParam_ = @__(@Nullable))
  private UUID id;

  @Nullable
  @Embedded
  @AttributeOverrides({
    @AttributeOverride(name = "spaceStation", column = @Column(name = "station_overhead_minutes")),
    @AttributeOverride(name = "outpost", column = @Column(name = "outpost_overhead_minutes")),
    @AttributeOverride(name = "city", column = @Column(name = "city_overhead_minutes")),
    @AttributeOverride(name = "other", column = @Column(name = "other_overhead_minutes"))
  })
  private KindMinutes overheads;

  @Nullable
  @Embedded
  @AttributeOverrides({
    @AttributeOverride(name = "spaceStation", column = @Column(name = "station_surcharge_minutes")),
    @AttributeOverride(name = "outpost", column = @Column(name = "outpost_surcharge_minutes")),
    @AttributeOverride(name = "city", column = @Column(name = "city_surcharge_minutes")),
    @AttributeOverride(name = "other", column = @Column(name = "other_surcharge_minutes"))
  })
  private KindMinutes surcharges;

  /**
   * Returns the member's overheads; the mapping reads a row without any as {@code null}.
   *
   * @return the values the member set
   */
  @NotNull
  public KindMinutes getOverheads() {
    return overheads == null ? KindMinutes.NONE : overheads;
  }

  /**
   * Returns the member's convoy surcharges.
   *
   * @return the values the member set
   */
  @NotNull
  public KindMinutes getSurcharges() {
    return surcharges == null ? KindMinutes.NONE : surcharges;
  }

  /**
   * Tells whether the row is new: the id is assigned by the caller, so the version decides.
   *
   * @return {@code true} while the row has never been persisted
   */
  @JsonIgnore
  @Override
  public boolean isNew() {
    return getVersion() == null;
  }
}

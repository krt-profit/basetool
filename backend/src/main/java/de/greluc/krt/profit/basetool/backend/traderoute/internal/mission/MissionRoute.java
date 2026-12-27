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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A trade route of a mission. Label and content carry a counter each; every write locks the row
 * first, so that a write to the one never collides with a write to the other. The order belongs to
 * the mission's own counter (REQ-TRADE-097, REQ-TRADE-098).
 */
@Entity
@Table(name = "trade_route_mission")
@Getter
@Setter
@NoArgsConstructor
class MissionRoute extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The mission the route belongs to; it never changes. */
  @Column(name = "mission_id", nullable = false, updatable = false)
  private UUID missionId;

  /** The route's place in the mission's order, counted from zero. */
  @Column(name = "order_index", nullable = false)
  private int orderIndex;

  /** What the mission calls it. */
  @Column(nullable = false, length = RouteLabel.MAX_NAME)
  private String name;

  /** The note every reader of the mission sees, or {@code null}. */
  @Column(length = RouteLabel.MAX_NOTE)
  @Nullable
  private String note;

  /** The counter of {@link #name} and {@link #note}. */
  @Column(name = "label_version", nullable = false)
  private long labelVersion;

  /** The counter of {@link #content} and {@link #fleet}. */
  @Column(name = "content_version", nullable = false)
  private long contentVersion;

  /** When {@link #content} was stored. */
  @Column(name = "snapshot_at", nullable = false)
  private Instant snapshotAt;

  /**
   * The units the plan was stored for, in the order of the plan's ships; empty while no fleet is
   * selected.
   */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<FleetMember> fleet;

  /** The request with its stop times, and the plan. */
  @Embedded private RouteContent content;

  /**
   * Replaces the plan together with the fleet it was made for. Without a fleet no unit says who may
   * see a loadout, so the plan tells nobody of one (REQ-TRADE-104).
   *
   * @param plan the request with its stop times and the route
   * @param members the units in the order of the plan's ships, or none
   * @param at when it is stored
   */
  void store(@NotNull RouteContent plan, @NotNull List<FleetMember> members, @NotNull Instant at) {
    content = members.isEmpty() ? plan.withoutForeignLoadouts() : plan;
    fleet = List.copyOf(members);
    snapshotAt = at;
  }

  /**
   * Finds the drives a reader outside the mission's circle may not see (REQ-TRADE-104).
   *
   * @return the ships whose drive comes out of a loadout, with a fleet or without one
   */
  @NotNull
  ConcealedDrives loadoutDrives() {
    return ConcealedDrives.in(
        content.getRequest().ships(), fleet.stream().map(FleetMember::withLoadout).toList());
  }

  /**
   * Freezes the fleet for a flight.
   *
   * @return the units that would fly the plan, empty while no fleet is chosen
   */
  @NotNull
  @Unmodifiable
  List<FlownUnit> flyingUnits() {
    return fleet.stream().map(FleetMember::flown).toList();
  }
}

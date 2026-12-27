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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A route a member keeps. Label and content carry a counter each; every write locks the row first,
 * so that a write to the one never collides with a write to the other (REQ-TRADE-082).
 */
@Entity
@Table(name = "trade_route_saved")
@Getter
@Setter
@NoArgsConstructor
public class SavedRoute extends AbstractEntity<UUID> {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The member; the row is deleted with the member. */
  @Column(name = "user_id", nullable = false, updatable = false)
  private UUID userId;

  /** What the member calls it. */
  @Column(nullable = false, length = RouteLabel.MAX_NAME)
  private String name;

  /** The member's note, or {@code null}. */
  @Column(length = RouteLabel.MAX_NOTE)
  @Nullable
  private String note;

  /** The counter of {@link #name} and {@link #note}. */
  @Column(name = "label_version", nullable = false)
  private long labelVersion;

  /** The counter of the request and the stops in {@link #content}. */
  @Column(name = "content_version", nullable = false)
  private long contentVersion;

  /** When the member last opened or saved it; orders the list. */
  @Column(name = "last_opened_at", nullable = false)
  private Instant lastOpenedAt;

  /** How much of the route still stood when it was last opened. */
  @Enumerated(EnumType.STRING)
  @Column(name = "last_open", nullable = false)
  private ReopenedRoute.State lastOpen = ReopenedRoute.State.COMPUTABLE;

  /** When the snapshot in {@link #content} was stored. */
  @Column(name = "snapshot_at", nullable = false)
  private Instant snapshotAt;

  /** The request and the snapshot. */
  @Embedded private RouteContent content;

  /**
   * Replaces the request and the snapshot. A ship copied out of a mission or from a shared route
   * keeps no word about its owner's loadout (REQ-TRADE-105).
   *
   * @param content the request and the snapshot
   */
  public void setContent(@NotNull RouteContent content) {
    this.content = content.withoutForeignLoadouts();
  }
}

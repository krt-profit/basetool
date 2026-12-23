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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Which loadout of a hangar ship is active, none or one (REQ-LOADOUT-002). A ship without a row has
 * never had a mark, which reads as a counter of zero.
 */
@Entity
@Table(name = "ship_active_loadout")
@Getter
@NoArgsConstructor
public class ActiveLoadout extends AbstractEntity<UUID> {

  /** The hangar ship, a {@code ship.id}; the row goes with it. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @Column(name = "ship_id")
  @Setter(onParam_ = @__(@Nullable))
  private UUID id;

  /** The active loadout, a {@code ship_loadout.id} of the same ship, or {@code null} for none. */
  @Column(name = "loadout_id")
  @Nullable
  private UUID loadoutId;

  /** When the active loadout was marked; without a meaning while none is active. */
  @Column(name = "marked_at")
  @Nullable
  private Instant markedAt;

  /** The ship's counter of the mark. */
  @Column(name = "mark_version", nullable = false)
  private long markVersion;

  /**
   * Builds the unmarked state of a ship.
   *
   * @param shipId the ship
   */
  ActiveLoadout(@NotNull UUID shipId) {
    this.id = shipId;
  }

  /**
   * Marks a loadout active and raises the counter.
   *
   * @param loadout the loadout, one of this ship
   * @param at the time of the mark
   */
  void mark(@NotNull UUID loadout, @NotNull Instant at) {
    loadoutId = loadout;
    markedAt = at;
    markVersion++;
  }

  /** Leaves the ship without an active loadout and raises the counter. */
  void clear() {
    loadoutId = null;
    markedAt = null;
    markVersion++;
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

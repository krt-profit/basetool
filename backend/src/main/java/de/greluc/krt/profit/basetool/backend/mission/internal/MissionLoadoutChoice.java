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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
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
 * The loadout the owner of a unit's ship chose for the mission (REQ-MISSION-040). A unit without a
 * row never had a choice, which reads as a counter of zero. A row counts only while the unit
 * carries its ship.
 */
@Entity
@Table(name = "mission_unit_loadout_choice")
@Getter
@NoArgsConstructor
public class MissionLoadoutChoice extends AbstractEntity<UUID> {

  /** The unit, a {@code mission_unit.id}; the row goes with it. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @Column(name = "mission_unit_id")
  @Setter(onParam_ = @__(@Nullable))
  private UUID id;

  /** The ship the choice was made for, a {@code ship.id}, or {@code null} without a choice. */
  @Column(name = "ship_id")
  @Nullable
  private UUID shipId;

  /** The chosen loadout, a {@code ship_loadout.id} of that ship, or {@code null} for none. */
  @Column(name = "loadout_id")
  @Nullable
  private UUID loadoutId;

  /** The counter of the choice. */
  @Column(name = "choice_version", nullable = false)
  private long choiceVersion;

  /**
   * Builds the state of a unit without a choice.
   *
   * @param unitId the unit
   */
  MissionLoadoutChoice(@NotNull UUID unitId) {
    this.id = unitId;
  }

  /**
   * Stores a choice and raises the counter.
   *
   * @param ship the unit's ship
   * @param loadout one of its loadouts
   */
  void choose(@NotNull UUID ship, @NotNull UUID loadout) {
    shipId = ship;
    loadoutId = loadout;
    choiceVersion++;
  }

  /** Takes the choice back and raises the counter. */
  void clear() {
    shipId = null;
    loadoutId = null;
    choiceVersion++;
  }

  /**
   * Reads the choice made for a ship.
   *
   * @param ship the ship the unit carries
   * @return the chosen loadout, or {@code null} when none was chosen for that ship
   */
  @Nullable
  UUID chosenFor(@NotNull UUID ship) {
    return ship.equals(shipId) ? loadoutId : null;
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

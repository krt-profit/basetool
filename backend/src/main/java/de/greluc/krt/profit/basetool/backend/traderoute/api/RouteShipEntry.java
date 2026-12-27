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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One entry of a request's ship list: some ships of a catalogue type, or one of the member's own
 * hangar ships (REQ-TRADE-017).
 *
 * @param shipTypeId the catalogue ship type, or {@code null} for a hangar ship
 * @param count how many ships of the type fly, each with this entry's values; {@code null} for one
 * @param hangarShipId the hangar ship, or {@code null} for a catalogue type
 * @param quantumDriveId the quantum drive to plan with, or {@code null} for the ship's own
 * @param reservedScu the SCU each ship keeps free (REQ-TRADE-018)
 * @param startingCapital the aUEC each ship starts with, or {@code null} for unlimited
 *     (REQ-TRADE-022)
 * @param loadout the loadout a hangar ship flies with, or {@code null} for the active one
 * @param values what the ship can do, for a type copied from another member's route; {@code null}
 *     for the values the catalogue or the hangar ship has (REQ-TRADE-087)
 */
public record RouteShipEntry(
    @Nullable UUID shipTypeId,
    @Nullable @Min(1) @Max(RouteRequestLimits.MAX_SHIPS) Integer count,
    @Nullable UUID hangarShipId,
    @Nullable UUID quantumDriveId,
    @Min(0) @Max(RouteRequestLimits.MAX_HOLD_SCU) int reservedScu,
    @With @Nullable @Min(0) @Max(RouteRequestLimits.MAX_AUEC) Long startingCapital,
    @Nullable @Valid RouteShipLoadout loadout,
    @With @Nullable @Valid RouteShipValues values) {

  /**
   * Returns how many ships the entry stands for.
   *
   * @return the count, one when the request leaves it out
   */
  @Schema(hidden = true)
  public int ships() {
    return count == null ? 1 : count;
  }

  /**
   * Replaces a hangar ship the member no longer has by its type; what the member chose stays.
   *
   * @param type the ship's type
   * @return the entry of one ship of the type
   */
  @NotNull
  public RouteShipEntry asType(@NotNull UUID type) {
    return new RouteShipEntry(
        type, null, null, quantumDriveId, reservedScu, startingCapital, null, null);
  }

  /**
   * Replaces the ships by their type with explicit values, so that nothing leads to a member's ship
   * or its loadout, or tells the money they set.
   *
   * @param type the ships' type
   * @param effective what each of them can do
   * @return the entry of as many ships of the type
   */
  @NotNull
  public RouteShipEntry frozen(@NotNull UUID type, @NotNull RouteShipValues effective) {
    return new RouteShipEntry(
        type, count, null, null, reservedScu, null, null, effective.withoutLoadoutReasons());
  }

  /**
   * Leaves out what explicit values, which were copied from somebody's ship, tell of its loadout:
   * the reasons of an estimate, and the ship's own drive once the route flies a chosen one
   * (REQ-TRADE-104).
   *
   * @return the entry, which keeps everything about a hangar ship
   */
  @NotNull
  public RouteShipEntry withoutForeignLoadout() {
    if (values == null) {
      return this;
    }
    return quantumDriveId == null ? withValues(values.withoutLoadoutReasons()) : withoutOwnDrive();
  }

  /**
   * Leaves the ship's own drive out of the explicit values; a chosen drive stays.
   *
   * @return the entry without a word about the drive the ship brings
   */
  @NotNull
  public RouteShipEntry withoutOwnDrive() {
    return values == null ? this : withValues(values.withDrive(null));
  }

  /**
   * Whether the entry names one ship source, a hangar ship only once.
   *
   * @return {@code true} when it names either a type or a single hangar ship
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "An entry names either a ship type or a single hangar ship")
  public boolean isOneSource() {
    return hangarShipId == null ? shipTypeId != null : shipTypeId == null && ships() == 1;
  }

  /**
   * Whether only a hangar ship has a loadout.
   *
   * @return {@code true} when a ship type names none
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Only a hangar ship has a loadout")
  public boolean isLoadoutOfHangarShip() {
    return loadout == null || hangarShipId != null;
  }

  /**
   * Whether only a ship type has explicit values.
   *
   * @return {@code true} when a hangar ship brings none
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Only a ship type has explicit values")
  public boolean isValuesOfType() {
    return values == null || hangarShipId == null;
  }
}

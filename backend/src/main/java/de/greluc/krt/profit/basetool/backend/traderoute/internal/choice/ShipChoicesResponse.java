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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.NoHoldReason;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The ships a member can plan a route with (REQ-TRADE-017).
 *
 * @param own their hangar ships that take a quantum drive, by name
 * @param types the ship types on offer, by name
 */
public record ShipChoicesResponse(
    @NotNull @Unmodifiable List<@NotNull OwnShipChoice> own,
    @NotNull @Unmodifiable List<@NotNull ShipTypeChoice> types) {

  /** Copies the lists. */
  public ShipChoicesResponse {
    own = List.copyOf(own);
    types = List.copyOf(types);
  }

  /**
   * A hangar ship with what it carries with each loadout.
   *
   * @param id the stored ship
   * @param shipTypeId its type
   * @param name the name the member gave it, or {@code null}
   * @param typeName the English name of its type
   * @param typeNameDe the German name of its type, or {@code null}
   * @param outfit what it flies with as its active loadout says
   * @param defaultOutfit what it flies with as its type's default loadout says
   * @param loadouts its stored loadouts, oldest first, empty when deferred
   * @param loadoutSummary eligibility when stored loadouts are deferred, otherwise {@code null}
   */
  public record OwnShipChoice(
      @NotNull UUID id,
      @NotNull UUID shipTypeId,
      @Nullable String name,
      @NotNull String typeName,
      @Nullable String typeNameDe,
      @NotNull ShipOutfitChoice outfit,
      @NotNull ShipOutfitChoice defaultOutfit,
      @NotNull @Unmodifiable List<@NotNull ShipLoadoutChoice> loadouts,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable RouteLoadoutSummary loadoutSummary) {

    /** Copies the loadouts. */
    public OwnShipChoice {
      loadouts = List.copyOf(loadouts);
    }
  }

  /**
   * The picker decision before loading the stored outfits.
   *
   * @param hasRoom whether any of the active, factory or stored outfits can carry cargo
   */
  public record RouteLoadoutSummary(boolean hasRoom) {}

  /**
   * A stored loadout of a hangar ship.
   *
   * @param id its id
   * @param name its name
   * @param outfit what the ship flies with
   */
  public record ShipLoadoutChoice(
      @NotNull UUID id, @NotNull String name, @NotNull ShipOutfitChoice outfit) {}

  /**
   * What a hangar ship flies with.
   *
   * @param scu its whole hold
   * @param scuEstimated whether the hold is an estimate, since the type's stands in for the
   *     loadout's or a factory part stands in for one that may change it
   * @param refusal why it cannot be planned with, or {@code null} when it can
   * @param drive how well its drive is known
   */
  public record ShipOutfitChoice(
      int scu,
      boolean scuEstimated,
      @Nullable NoHoldReason refusal,
      @NotNull DriveKnowledge drive) {}

  /**
   * A ship type.
   *
   * @param id its id
   * @param name its English name
   * @param nameDe its German name, or {@code null}
   * @param scu its whole hold
   * @param drive how well its factory drive is known
   */
  public record ShipTypeChoice(
      @NotNull UUID id,
      @NotNull String name,
      @Nullable String nameDe,
      int scu,
      @NotNull DriveKnowledge drive) {}
}

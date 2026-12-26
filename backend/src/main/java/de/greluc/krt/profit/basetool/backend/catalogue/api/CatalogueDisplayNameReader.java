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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads the English display names, ship roles and careers the member variant of the catalogue
 * exchange carries (REQ-CATX-021, REQ-CATX-023, REQ-CATX-024, REQ-CATX-026, ADR-0468); the only
 * seam through which a game text reaches the exchange. It never reads a description or a German
 * text, and the public variant never uses it. Every method runs inside the caller's read-only
 * transaction.
 */
public interface CatalogueDisplayNameReader {

  /**
   * Reads the English texts of every contract.
   *
   * @return the texts by the contract's P4K GUID
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ContractTexts> contractTexts();

  /**
   * Reads the English names of the faction reputations, the reputation scopes and standings, the
   * perks and the game factions.
   *
   * @return the names
   */
  @NotNull
  ReputationNames reputationNames();

  /**
   * Reads the English roles and careers of the ship types.
   *
   * @return the texts by the ship type's Basetool id; a type with neither is missing
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShipTexts> shipTexts();

  /**
   * Reads the English names of the starmap objects.
   *
   * @return the names by the object's P4K GUID; an object without a name is missing
   */
  @NotNull
  @Unmodifiable
  Map<UUID, String> starmapNames();

  /**
   * Reads the English names of some starmap objects.
   *
   * @param guids the objects' GUIDs
   * @return the names by GUID; an unknown or unnamed object is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, String> starmapNames(@NotNull Set<UUID> guids);

  /**
   * The English texts of one ship type.
   *
   * @param role the role, e.g. {@code Light Freight}, or {@code null}
   * @param career the career, e.g. {@code Transporter}, or {@code null}
   */
  record ShipTexts(@Nullable String role, @Nullable String career) {}

  /**
   * The English texts of one contract.
   *
   * @param title the title, or {@code null}
   * @param contractor the contractor's name, or {@code null}
   * @param missionType the mission type's name, or {@code null}
   * @param offerPlaceNames the names of the places that offer the contract, in the row's order, an
   *     unnamed place {@code null}
   * @param pickupPlaceNames the names of the pickup places, in the row's order, an unnamed place
   *     {@code null}
   */
  record ContractTexts(
      @Nullable String title,
      @Nullable String contractor,
      @Nullable String missionType,
      @NotNull @Unmodifiable List<String> offerPlaceNames,
      @NotNull @Unmodifiable List<String> pickupPlaceNames) {}

  /**
   * The English names of the reputation records, each map keyed by the record's P4K GUID; a record
   * without a name is missing from its map.
   *
   * @param factions the faction reputations' names
   * @param scopes the reputation scopes' names
   * @param standings the reputation standings' names
   * @param perks the perks' names by their perk list's GUID, in the list's order, an unnamed perk
   *     {@code null}
   * @param gameFactions the game factions' names
   */
  record ReputationNames(
      @NotNull @Unmodifiable Map<UUID, String> factions,
      @NotNull @Unmodifiable Map<UUID, String> scopes,
      @NotNull @Unmodifiable Map<UUID, String> standings,
      @NotNull @Unmodifiable Map<UUID, List<String>> perks,
      @NotNull @Unmodifiable Map<UUID, String> gameFactions) {}
}

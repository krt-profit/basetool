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

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads how trade catalogue rows are referenced outside the Basetool: their UEX ids, their short
 * names and the starmap GUIDs of their places. It reads no game text (REQ-TXCH-004, REQ-TXCH-006).
 */
public interface CatalogueTradeReferenceReader {

  /**
   * Reads terminals.
   *
   * @param ids the terminals' ids
   * @return the known terminals by id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, CatalogueTradeTerminal> terminals(@NotNull Set<UUID> ids);

  /**
   * Reads the places linked to starmap objects.
   *
   * @param starmapObjectIds the starmap objects' ids
   * @return the station, else the city, outpost, point of interest or terminal linked to each
   *     object; an object no place is linked to is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, CatalogueTradePlace> placesAt(@NotNull Set<UUID> starmapObjectIds);

  /**
   * Reads the gateways at orbits.
   *
   * @param orbitIds the gateway orbits' ids
   * @return the known gateways by orbit id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, CatalogueTradeGateway> gateways(@NotNull Set<UUID> orbitIds);

  /**
   * Reads the GUIDs of starmap objects that are part of the game.
   *
   * @param starmapObjectIds the starmap objects' ids
   * @return the GUIDs by object id; a removed or hidden object is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> starmapGuids(@NotNull Set<UUID> starmapObjectIds);

  /**
   * Reads rows of one kind.
   *
   * @param kind the kind of row
   * @param ids the rows' ids
   * @return the known rows by id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, CatalogueTradeName> names(@NotNull CatalogueTradeKind kind, @NotNull Set<UUID> ids);

  /**
   * Reads quantum drives.
   *
   * @param ids the items' ids
   * @return the known items by id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, CatalogueTradeDrive> drives(@NotNull Set<UUID> ids);

  /**
   * Finds rows of one kind by their UEX ids.
   *
   * @param kind the kind of row
   * @param uexIds the UEX ids
   * @return the rows' ids by UEX id; an unknown UEX id is absent
   */
  @NotNull
  @Unmodifiable
  Map<Integer, UUID> idsByUexId(@NotNull CatalogueTradeKind kind, @NotNull Set<Integer> uexIds);
}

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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the ship types and their default loadouts for the catalogue exchange's snapshots, hidden
 * and retired ones included (REQ-CATX-024, REQ-CATX-025).
 */
public interface CatalogueShipReader {

  /**
   * Returns the facts of every ship type in the caller's transaction, one query per table.
   *
   * @return the ship types, in no particular order
   */
  @NotNull
  List<CatalogueShipFacts> allShips();

  /**
   * Returns the stored default loadout of every ship type that has one, in the caller's
   * transaction, in one query; the ports carry no display names.
   *
   * @return the ports ordered by path, by ship type id
   */
  @NotNull
  Map<UUID, List<CatalogueLoadoutPortFacts>> defaultLoadouts();
}

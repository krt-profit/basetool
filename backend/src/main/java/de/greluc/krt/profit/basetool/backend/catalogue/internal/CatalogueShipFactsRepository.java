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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads the ship types and their paints for the catalogue exchange. */
interface CatalogueShipFactsRepository extends Repository<ShipType, UUID> {

  /**
   * Reads every ship type with its manufacturer.
   *
   * @return the ship types
   */
  @NotNull
  @Query("SELECT s FROM ShipType s LEFT JOIN FETCH s.manufacturer")
  List<ShipType> findAllWithManufacturer();

  /**
   * Reads every ship type without its associations.
   *
   * @return the ship types
   */
  @NotNull
  @Query("SELECT s FROM ShipType s")
  List<ShipType> findAllShipTypes();

  /**
   * Reads every paint link with its paint item's P4K GUID.
   *
   * @return the paint links
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.StoredShipPaint("
          + "p.shipTypeId, p.gameItemId, g.p4kUuid, p.p4kValueOrigin)"
          + " FROM ShipTypePaint p, GameItem g WHERE g.id = p.gameItemId")
  List<StoredShipPaint> findAllPaints();
}

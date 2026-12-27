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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads the names a route shows. */
interface TradeLabelRepository extends Repository<Terminal, UUID> {

  /**
   * Reads the names of terminals and of what they stand on.
   *
   * @param ids the terminals
   * @return one row per terminal found
   */
  @Query(
      """
      SELECT t.id AS id, t.name AS name, t.spaceStationName AS spaceStationName,
             t.cityName AS cityName, t.outpostName AS outpostName, t.moonName AS moonName,
             t.planetName AS planetName, t.starSystemName AS starSystemName
      FROM Terminal t WHERE t.id IN :ids
      """)
  List<TerminalNames> findTerminals(Collection<UUID> ids);

  /**
   * Reads the names of commodities.
   *
   * @param ids the commodities
   * @return one row per commodity found
   */
  @Query("SELECT m.id AS id, m.name AS name FROM Material m WHERE m.id IN :ids")
  List<CommodityName> findCommodities(Collection<UUID> ids);

  /** The names of a terminal and of what it stands on. */
  interface TerminalNames {

    /**
     * Returns the terminal.
     *
     * @return its id
     */
    UUID getId();

    /**
     * Returns what it is called.
     *
     * @return its name
     */
    String getName();

    /**
     * Returns its space station.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getSpaceStationName();

    /**
     * Returns its city.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getCityName();

    /**
     * Returns its outpost.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getOutpostName();

    /**
     * Returns its moon.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getMoonName();

    /**
     * Returns its planet.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getPlanetName();

    /**
     * Returns its star system.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getStarSystemName();
  }

  /** The name of a commodity. */
  interface CommodityName {

    /**
     * Returns the commodity.
     *
     * @return its id
     */
    UUID getId();

    /**
     * Returns what it is called.
     *
     * @return its name
     */
    String getName();
  }
}

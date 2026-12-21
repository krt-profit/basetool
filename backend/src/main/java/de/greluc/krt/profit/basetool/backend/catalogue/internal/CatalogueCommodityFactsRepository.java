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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads the commodities, resource groups and resource types for the catalogue exchange. */
interface CatalogueCommodityFactsRepository extends Repository<Material, UUID> {

  /**
   * Reads every commodity.
   *
   * @return the commodities
   */
  @NotNull
  @Query("SELECT m FROM Material m")
  List<Material> findAllCommodities();

  /**
   * Reads every resource group.
   *
   * @return the resource groups
   */
  @NotNull
  @Query("SELECT c FROM MaterialCategory c")
  List<MaterialCategory> findAllResourceGroups();

  /**
   * Reads every resource type with its cargo containers.
   *
   * @return the resource types
   */
  @NotNull
  @Query("SELECT DISTINCT t FROM ResourceType t LEFT JOIN FETCH t.cargoContainers")
  List<ResourceType> findAllResourceTypes();
}

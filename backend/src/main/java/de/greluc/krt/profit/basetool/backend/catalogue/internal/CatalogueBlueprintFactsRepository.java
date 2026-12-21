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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads the blueprints and pools of the catalogue exchange's snapshot, one query each. */
interface CatalogueBlueprintFactsRepository extends Repository<Blueprint, UUID> {

  /**
   * Reads every blueprint with its category.
   *
   * @return the blueprints
   */
  @NotNull
  @Query("SELECT b FROM Blueprint b LEFT JOIN FETCH b.category")
  List<Blueprint> findAllWithCategory();

  /**
   * Reads every pool with its slots.
   *
   * @return the pools
   */
  @NotNull
  @Query("SELECT DISTINCT p FROM BlueprintPool p LEFT JOIN FETCH p.slots")
  List<BlueprintPool> findAllPoolsWithSlots();
}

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
import org.jetbrains.annotations.NotNull;

/**
 * Reads the shops for the member variant of the catalogue exchange's snapshots, hidden and retired
 * ones included (REQ-CATX-027).
 */
public interface CatalogueShopReader {

  /**
   * Returns the facts of every shop in the caller's transaction, in one query each for the shops,
   * their starmap links and their item lists.
   *
   * @return the shops, in no particular order
   */
  @NotNull
  List<CatalogueShopFacts> allShops();
}

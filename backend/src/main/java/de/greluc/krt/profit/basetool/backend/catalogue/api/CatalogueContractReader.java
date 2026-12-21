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
 * Reads the P4K contracts and contract scenarios for the catalogue exchange (REQ-CATX-021,
 * REQ-CATX-022).
 */
public interface CatalogueContractReader {

  /**
   * Returns the facts of every contract and sub contract in the caller's transaction, the lists
   * batch-loaded.
   *
   * @return the contracts, in no particular order
   */
  @NotNull
  List<CatalogueContractFacts> allContracts();

  /**
   * Returns the facts of every contract scenario in the caller's transaction, one query per table.
   *
   * @return the scenarios, in no particular order
   */
  @NotNull
  List<CatalogueContractScenarioFacts> allScenarios();
}

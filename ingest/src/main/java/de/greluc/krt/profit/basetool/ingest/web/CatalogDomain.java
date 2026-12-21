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

package de.greluc.krt.profit.basetool.ingest.web;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A catalogue domain the gateway serves, with its backend slug and the page schema of each variant
 * (REQ-CATX-005, REQ-CATX-016).
 */
@Getter
@RequiredArgsConstructor
enum CatalogDomain {

  /** The manufacturers (REQ-CATX-011). */
  MANUFACTURERS(
      "manufacturers",
      "catalog-page.schema.json#/$defs/manufacturersPage",
      "catalog-page.schema.json#/$defs/manufacturersPublicPage"),

  /** The items (REQ-CATX-013). */
  ITEMS(
      "items",
      "catalog-page.schema.json#/$defs/itemsPage",
      "catalog-page.schema.json#/$defs/itemsPublicPage"),

  /** The blueprints with their recipes (REQ-CATX-018). */
  BLUEPRINTS(
      "blueprints",
      "catalog-page.schema.json#/$defs/blueprintsPage",
      "catalog-page.schema.json#/$defs/blueprintsPublicPage"),

  /** The commodities with their resource groups (REQ-CATX-019). */
  COMMODITIES(
      "commodities",
      "catalog-page.schema.json#/$defs/commoditiesPage",
      "catalog-page.schema.json#/$defs/commoditiesPublicPage"),

  /** The blueprint pools (REQ-CATX-020). */
  BLUEPRINT_POOLS(
      "blueprint-pools",
      "catalog-page.schema.json#/$defs/blueprintPoolsPage",
      "catalog-page.schema.json#/$defs/blueprintPoolsPublicPage"),

  /** The contracts (REQ-CATX-021). */
  CONTRACTS(
      "contracts",
      "catalog-page.schema.json#/$defs/contractsPage",
      "catalog-page.schema.json#/$defs/contractsPublicPage"),

  /** The contract scenarios (REQ-CATX-022). */
  CONTRACT_SCENARIOS(
      "contract-scenarios",
      "catalog-page.schema.json#/$defs/contractScenariosPage",
      "catalog-page.schema.json#/$defs/contractScenariosPublicPage"),

  /** The factions (REQ-CATX-023). */
  FACTIONS(
      "factions",
      "catalog-page.schema.json#/$defs/factionsPage",
      "catalog-page.schema.json#/$defs/factionsPublicPage"),

  /** The ships and vehicles with their paints (REQ-CATX-024). */
  SHIPS(
      "ships",
      "catalog-page.schema.json#/$defs/shipsPage",
      "catalog-page.schema.json#/$defs/shipsPublicPage"),

  /** The default loadouts of the ships and vehicles (REQ-CATX-025). */
  LOADOUTS(
      "loadouts",
      "catalog-page.schema.json#/$defs/loadoutsPage",
      "catalog-page.schema.json#/$defs/loadoutsPublicPage"),

  /** The starmap objects (REQ-CATX-026). */
  STARMAP(
      "starmap",
      "catalog-page.schema.json#/$defs/starmapPage",
      "catalog-page.schema.json#/$defs/starmapPublicPage"),

  /** The shops, member only (REQ-CATX-027). */
  SHOPS("shops", "catalog-page.schema.json#/$defs/shopsPage", null);

  /** The domain's name in the backend's paths. */
  private final @NotNull String slug;

  /** The schema of the domain's member pages. */
  private final @NotNull String memberPageSchema;

  /** The schema of the domain's public pages, {@code null} for a member-only domain. */
  private final @Nullable String publicPageSchema;
}

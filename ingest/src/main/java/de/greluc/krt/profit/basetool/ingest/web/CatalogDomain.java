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
      "catalog-page.schema.json#/$defs/itemsPublicPage");

  /** The domain's name in the backend's paths. */
  private final @NotNull String slug;

  /** The schema of the domain's member pages. */
  private final @NotNull String memberPageSchema;

  /** The schema of the domain's public pages. */
  private final @NotNull String publicPageSchema;
}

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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Supplies the rows of one catalogue domain to the snapshot build (REQ-CATX-005). */
public interface ExchangeCatalogRowSource {

  /**
   * Returns the domain the rows belong to.
   *
   * @return the domain
   */
  @NotNull
  ExchangeCatalogDomain domain();

  /**
   * Returns the kind of the catalogue merges the domain publishes as redirects.
   *
   * @return the redirect kind, empty for a domain whose rows are never merged
   */
  @NotNull
  Optional<CatalogueRedirectKind> redirectKind();

  /**
   * Reads the rows of one variant inside the build's transaction.
   *
   * @param variant the variant
   * @return the rows ordered by their Basetool id's text
   */
  @NotNull
  List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant);
}

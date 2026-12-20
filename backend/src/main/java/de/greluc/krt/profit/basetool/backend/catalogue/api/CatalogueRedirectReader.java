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
import org.jetbrains.annotations.Unmodifiable;

/** Reads the recorded catalogue merges of one kind as redirects (REQ-CATX-008). */
public interface CatalogueRedirectReader {

  /**
   * Returns every retired id of a kind with its final survivor, chains resolved and cycles left
   * out.
   *
   * @param kind the kind of row
   * @return the pairs ordered by the retired id's text
   */
  @NotNull
  @Unmodifiable
  List<CatalogueRedirectPair> redirects(@NotNull CatalogueRedirectKind kind);
}

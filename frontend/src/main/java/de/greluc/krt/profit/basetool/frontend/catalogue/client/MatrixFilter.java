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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The five filters of a materials-matrix slice (REQ-UI-014).
 *
 * @param materials material names to keep, or {@code null}/empty for all
 * @param systems star-system names to keep, or {@code null}/empty for all
 * @param loadingDock {@code true} to keep only terminals with a loading dock
 * @param autoLoad {@code true} to keep only terminals with automatic cargo loading
 * @param categoryId commodity category to keep with its subgroups, or {@code null} for all
 */
public record MatrixFilter(
    @Nullable List<String> materials,
    @Nullable List<String> systems,
    boolean loadingDock,
    boolean autoLoad,
    @Nullable UUID categoryId) {

  /**
   * Whether no filter is set, so the slice is the whole matrix.
   *
   * @return {@code true} without any filter
   */
  public boolean isUnfiltered() {
    return isEmpty(materials)
        && isEmpty(systems)
        && !loadingDock
        && !autoLoad
        && categoryId == null;
  }

  private static boolean isEmpty(@Nullable List<String> values) {
    return values == null || values.isEmpty();
  }
}

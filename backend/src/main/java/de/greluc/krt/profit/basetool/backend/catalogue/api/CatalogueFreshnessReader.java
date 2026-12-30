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

import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** Reads how current the catalogue is (REQ-CATX-004). */
public interface CatalogueFreshnessReader {

  /**
   * Returns the freshness of the latest applied P4K import run.
   *
   * @return the freshness, or empty before the first applied import
   */
  @NotNull
  Optional<CatalogueFreshness> latestApplied();

  /**
   * Reads just the build version for callers that need no import metadata.
   *
   * @return the build of the last applied run, or empty before the first import
   */
  @NotNull
  Optional<String> latestBuildVersion();
}

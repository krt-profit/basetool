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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Reads what the catalogue knows about one object of the starmap (REQ-MAP-015…018). */
public interface MapPlaceReader {

  /**
   * Reads an object as {@link MapCatalogueReader#read()} does, whether the map shows it or not.
   *
   * @param objectId the starmap object
   * @return the object, or empty when there is none
   */
  @NotNull
  Optional<MapObjectFacts> facts(@NotNull UUID objectId);

  /**
   * Reads an object's details, whether the map shows it or not.
   *
   * @param objectId the starmap object
   * @return the details, or empty when there is no such object
   */
  @NotNull
  Optional<MapPlaceDetails> details(@NotNull UUID objectId);
}

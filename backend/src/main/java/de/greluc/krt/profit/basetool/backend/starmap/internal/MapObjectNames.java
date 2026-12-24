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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** Names map objects. */
final class MapObjectNames {

  /** Non-instantiable holder of static helpers. */
  private MapObjectNames() {}

  /**
   * Names an object: by the game, else by its storage place, else by UEX, else by its record.
   *
   * @param facts the object
   * @return the name
   */
  @NotNull
  static String nameOf(@NotNull MapObjectFacts facts) {
    return Stream.of(
            Stream.ofNullable(facts.name()),
            Stream.ofNullable(facts.storagePlace()),
            facts.uexNames().stream().map(MapUexName::name),
            Stream.ofNullable(facts.className()))
        .flatMap(names -> names)
        .filter(name -> !name.isBlank())
        .findFirst()
        .orElseGet(() -> facts.id().toString());
  }
}

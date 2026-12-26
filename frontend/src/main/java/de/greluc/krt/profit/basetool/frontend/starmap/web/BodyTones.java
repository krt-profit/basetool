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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import de.greluc.krt.profit.basetool.frontend.catalogue.web.PlanetColorResolver;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemDto;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Picks the planet tone of the celestial bodies (REQ-MAP-029): a planet has the tone it has on the
 * materials matrix, a moon that of its planet.
 */
final class BodyTones {

  private static final String PLANET = "PLANET";
  private static final String MOON = "MOON";

  private BodyTones() {}

  /**
   * Finds the tones of a system's planets and moons.
   *
   * @param system the star system
   * @return the tone by the body's id; a moon without a planet has none
   */
  @NotNull
  @Unmodifiable
  static Map<UUID, String> of(@NotNull StarmapSystemDto system) {
    Map<UUID, String> tones = new HashMap<>();
    for (StarmapObjectDto object : system.objects()) {
      if (PLANET.equals(object.body())) {
        tones.put(object.id(), PlanetColorResolver.toneOf(system.name(), object.name()));
      }
    }
    for (StarmapObjectDto object : system.objects()) {
      String tone = object.bodyId() == null ? null : tones.get(object.bodyId());
      if (MOON.equals(object.body()) && tone != null) {
        tones.put(object.id(), tone);
      }
    }
    return Map.copyOf(tones);
  }
}

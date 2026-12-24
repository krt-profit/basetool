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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The tones of the celestial bodies on the starmap (REQ-MAP-029). */
class BodyTonesTest {

  private final Map<UUID, String> tones = BodyTones.of(StarmapFixtures.STARMAP.systems().getLast());

  @Test
  void aKnownPlanetHasItsOwnToneAndItsMoonTakesIt() {
    assertThat(tones)
        .containsEntry(StarmapFixtures.HURSTON, "hurston")
        .containsEntry(StarmapFixtures.ARIAL, "hurston");
  }

  @Test
  void anUnknownPlanetTakesAHashTone() {
    assertThat(tones.get(StarmapFixtures.NAMELESS)).matches("hash-\\d+");
  }

  @Test
  void aPlaceAndAMoonWithoutAPlanetHaveNone() {
    assertThat(tones).doesNotContainKeys(StarmapFixtures.LORVILLE, StarmapFixtures.STRAY);
  }
}

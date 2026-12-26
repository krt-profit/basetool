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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which jump lines a sphere of radius 10 around the origin blocks (REQ-TRADE-012). */
class SphereTest {

  private static final Sphere SPHERE =
      new Sphere(UUID.randomUUID(), new StarmapPosition(0, 0, 0), 10);

  @ParameterizedTest
  @CsvSource({
    "-20, 0, 20, 0, true",
    "-20, 9, 20, 9, true",
    "-20, 10, 20, 10, false",
    "-20, 11, 20, 11, false",
    "11, 0, 20, 0, false",
    "-20, 0, -11, 0, false",
    "-20, 0, 0, 0, true",
    "10, 0, 20, 0, false"
  })
  @DisplayName("a line that comes nearer to the centre than the radius is blocked")
  void aLineThroughTheSphereIsBlocked(double x1, double y1, double x2, double y2, boolean blocks) {
    StarmapPosition from = new StarmapPosition(x1, y1, 0);
    StarmapPosition to = new StarmapPosition(x2, y2, 0);

    assertThat(SPHERE.blocks(from, to)).isEqualTo(blocks);
    assertThat(SPHERE.blocks(to, from)).isEqualTo(blocks);
  }

  @ParameterizedTest
  @CsvSource({
    "13, -17, 30, 2.9999, false",
    "13, -17, 30, 3.0001, true",
    "9, -19, 34, 4.2426, false",
    "9, -19, 34, 4.2427, true"
  })
  @DisplayName("a slanted line passes the centre at three metres, or ends before it does")
  void aSlantedLineIsMeasuredInSpace(double x, double y, double z, double radius, boolean blocks) {
    Sphere sphere = new Sphere(UUID.randomUUID(), new StarmapPosition(10, -20, 30), radius);
    StarmapPosition from = new StarmapPosition(7, -20, 36);
    StarmapPosition to = new StarmapPosition(x, y, z);

    assertThat(sphere.blocks(from, to)).isEqualTo(blocks);
    assertThat(sphere.blocks(to, from)).isEqualTo(blocks);
  }

  @Test
  @DisplayName("a line without a length is blocked only inside")
  void aLineWithoutALengthIsAPoint() {
    StarmapPosition inside = new StarmapPosition(1, 2, 3);
    StarmapPosition outside = new StarmapPosition(10, 10, 10);

    assertThat(SPHERE.blocks(inside, inside)).isTrue();
    assertThat(SPHERE.blocks(outside, outside)).isFalse();
  }
}

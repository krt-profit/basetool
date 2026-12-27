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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How cargo is packed into boxes (REQ-TRADE-015). */
class BoxSizesTest {

  private static final List<Integer> ALL = List.of(1, 2, 4, 8, 16, 24, 32);

  @Test
  void theLargestBoxesComeFirst() {
    assertThat(packed(ALL, 75).boxes()).isEqualTo(Map.of(32, 2, 8, 1, 2, 1, 1, 1));
  }

  @Test
  void everyCommodityHasBoxesOfItsOwn() {
    BoxMix mix = packed(ALL, 33, 33);

    assertThat(mix.boxes()).isEqualTo(Map.of(32, 2, 1, 2));
    assertThat(mix.count()).isEqualTo(4);
  }

  @Test
  void theSmallestBoxesAreListedFirst() {
    BoxMix mix = new BoxMix(Map.of(32, 1, 24, 1, 16, 1, 8, 1, 4, 1, 2, 1, 1, 1));

    assertThat(mix.boxes().keySet()).containsExactlyElementsOf(ALL);
  }

  @Test
  void whatNoSizeFitsGoesIntoSingleBoxes() {
    assertThat(packed(List.of(8, 4), 11).boxes()).isEqualTo(Map.of(8, 1, 1, 3));
  }

  private static BoxMix packed(List<Integer> sizes, int... scuPerCommodity) {
    BoxSizes boxSizes = new BoxSizes(sizes);
    int[] boxes = new int[boxSizes.count()];
    for (int scu : scuPerCommodity) {
      boxSizes.pack(scu, boxes);
    }
    return boxSizes.mix(boxes);
  }
}

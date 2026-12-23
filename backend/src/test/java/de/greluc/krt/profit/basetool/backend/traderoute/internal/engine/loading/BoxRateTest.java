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
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The values of the box sizes of a job (REQ-TRADE-015). */
class BoxRateTest {

  private static final BoxRate RATE = new BoxRate(100, Map.of(1, 2.0, 8, 5.0, 16, 9.0));

  @Test
  void aSizeWithoutAnEntryTakesTheNextLargerOneAndTheLastAboveAll() {
    assertThat(RATE.per(new BoxSizes(List.of(32, 16, 4, 1)))).containsExactly(9, 9, 5, 2);
  }

  @Test
  void aRateNeedsAnEntry() {
    assertThatIllegalArgumentException().isThrownBy(() -> new BoxRate(100, Map.of()));
  }
}

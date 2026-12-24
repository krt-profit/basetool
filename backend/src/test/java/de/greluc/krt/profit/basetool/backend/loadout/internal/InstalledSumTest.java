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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An installed sum names what it lacks and what it assumes (REQ-LCALC-001, REQ-LCALC-004). */
class InstalledSumTest {

  private static final ValueAssumption ASSUMED = ValueAssumption.UNDEFINED_PART_DRAWS_NOTHING;

  private final InstalledSum<Double> sum = new InstalledSum<>(Double::sum);

  @Test
  void withoutAnyPart_thereIsNoSum() {
    assertThat(sum.total()).isNull();
  }

  @Test
  void anAssumptionAlone_isToldWithoutAValue() {
    sum.assume(ASSUMED);

    assertThat(sum.total())
        .isEqualTo(new LoadoutSumDto<Double>(SumState.COMPLETE, null, List.of(ASSUMED), List.of()));
  }

  @Test
  void anAssumptionBesideAPartWithoutAValue_isKept() {
    SlotPartDto cooler = new SlotPartDto("cooler", null);
    sum.assume(ASSUMED);
    sum.add(cooler, null, List.of());

    assertThat(sum.total())
        .isEqualTo(
            new LoadoutSumDto<Double>(
                SumState.UNAVAILABLE, null, List.of(ASSUMED), List.of(cooler)));
  }
}

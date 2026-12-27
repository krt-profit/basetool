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

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** The cargo of a loadout is what its freight grids hold (REQ-LCALC-003). */
class CargoGridsTest {

  @Test
  void onlyFreightCounts_alsoOnAGridThatDoesNotStateItsRestriction() {
    assertThat(
            CargoGrids.capacity(
                List.of(
                    CountedPartFixtures.grid("hold", 12.0, null, CargoPurpose.FREIGHT),
                    CountedPartFixtures.grid("bench", 2.0, false, CargoPurpose.CRAFTING),
                    CountedPartFixtures.grid("ore", 32.0, false, CargoPurpose.MINING))))
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 12.0, List.of(), List.of()));
  }

  @Test
  void aGridOfUnstatedUse_isLeftOutWhenItTakesMinedGoodsOnly_andNamedOtherwise() {
    CountedPart ore = CountedPartFixtures.grid("ore", 32.0, true, null);
    CountedPart open = CountedPartFixtures.grid("open", 8.0, false, null);
    CountedPart hold = CountedPartFixtures.grid("hold", 12.0, false, CargoPurpose.FREIGHT);

    assertThat(CargoGrids.capacity(List.of(ore))).isNull();
    assertThat(CargoGrids.capacity(List.of(ore, open, hold)))
        .isEqualTo(new LoadoutSumDto<>(SumState.PARTIAL, 12.0, List.of(), List.of(open.named())));
  }

  @Test
  void aGridWithoutACapacity_isMissingInTheFreightHold_andNowhereElse() {
    CountedPart hold = CountedPartFixtures.grid("hold", null, false, CargoPurpose.FREIGHT);
    CountedPart bench = CountedPartFixtures.grid("bench", null, false, CargoPurpose.CRAFTING);

    assertThat(CargoGrids.capacity(List.of(hold, bench)))
        .isEqualTo(
            new LoadoutSumDto<Double>(
                SumState.UNAVAILABLE, null, List.of(), List.of(hold.named())));
  }

  @Test
  void theUseBelongsToTheFactoryGrid_notToAnotherOnTheSamePort() {
    CountedPart hold = CountedPartFixtures.grid("hold", 12.0, false, CargoPurpose.FREIGHT);
    CountedPart same = replacing(hold, hold.slot().item());
    CountedPart other = replacing(hold, CountedPartFixtures.item("CargoGrid"));

    assertThat(CargoGrids.capacity(List.of(same)))
        .isEqualTo(new LoadoutSumDto<>(SumState.COMPLETE, 12.0, List.of(), List.of()));
    assertThat(CargoGrids.capacity(List.of(other)))
        .isEqualTo(
            new LoadoutSumDto<Double>(
                SumState.UNAVAILABLE, null, List.of(), List.of(other.named())));
  }

  private static @NotNull CountedPart replacing(
      @NotNull CountedPart part, @NotNull LoadoutItem item) {
    return new CountedPart(part.slot().mounting(item), part.values(), QualityEffect.NONE, false);
  }
}

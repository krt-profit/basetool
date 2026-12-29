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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Covers which reconcile tells a member of lost loadouts (REQ-LOADOUT-055). */
class LoanerTriggerTest {

  @Test
  void onlyWritesOfTheMemberAndTheErasure_areSilent() {
    assertThat(triggersWith(LoadoutLossNotice.NEVER))
        .containsExactlyInAnyOrder(
            LoanerTrigger.IMPORT,
            LoanerTrigger.EXCHANGE,
            LoanerTrigger.EXCHANGE_UNDO,
            LoanerTrigger.ERASURE);
    assertThat(triggersWith(LoadoutLossNotice.UNLESS_OWNER_ACTS))
        .containsExactly(LoanerTrigger.SHIP_WRITE);
    assertThat(triggersWith(LoadoutLossNotice.ALWAYS)).contains(LoanerTrigger.EXCHANGE_BULK_UNDO);
  }

  private static EnumSet<LoanerTrigger> triggersWith(LoadoutLossNotice notice) {
    return Arrays.stream(LoanerTrigger.values())
        .filter(trigger -> trigger.lossNotice() == notice)
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(LoanerTrigger.class)));
  }
}

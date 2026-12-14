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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Folding the storage slots of one starmap object into one registration (REQ-P4K-083), and whether
 * players can use it (REQ-P4K-088).
 */
class P4kStorageRegistrationTest {

  @Test
  void aFlagAnySlotStatesTrue_isTrue() {
    P4kStorageRegistration folded =
        P4kStorageRegistration.slot(false, null, false)
            .plus(P4kStorageRegistration.slot(true, false, true));

    assertThat(folded).isEqualTo(new P4kStorageRegistration(2, true, null, true));
  }

  @Test
  void aFlagEverySlotStatesFalse_isFalse() {
    P4kStorageRegistration folded =
        P4kStorageRegistration.slot(false, false, false)
            .plus(P4kStorageRegistration.slot(false, false, false));

    assertThat(folded).isEqualTo(new P4kStorageRegistration(2, false, false, false));
  }

  @Test
  void aFlagNoSlotStates_staysUnknown() {
    P4kStorageRegistration folded =
        P4kStorageRegistration.slot(null, null, null)
            .plus(P4kStorageRegistration.slot(null, null, null));

    assertThat(folded).isEqualTo(new P4kStorageRegistration(2, null, null, null));
  }

  @Test
  void aStorageHiddenFromPlayersOrHoldingImpoundedGoods_isNotOffered() {
    assertThat(P4kStorageRegistration.slot(true, true, false).offeredToPlayers()).isTrue();
    assertThat(P4kStorageRegistration.slot(null, null, null).offeredToPlayers()).isTrue();
    assertThat(P4kStorageRegistration.slot(false, true, false).offeredToPlayers()).isFalse();
    assertThat(P4kStorageRegistration.slot(true, true, true).offeredToPlayers()).isFalse();
  }

  @Test
  void theLabel_namesTheSlotsAndEveryFlag() {
    assertThat(new P4kStorageRegistration(2, true, null, false).label())
        .isEqualTo("slots=2, visibleToPlayer=true, lawful=null, impoundLocation=false");
  }
}

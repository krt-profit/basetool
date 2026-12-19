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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Which accounts an earlier reset stopped at zero (REQ-PATCH-041): its leg took off less than the
 * account's positive balance before that reset's live time.
 */
class BankWipeEarlierClampsTest {

  private static final UUID FULL = UUID.randomUUID();
  private static final UUID STOPPED = UUID.randomUUID();
  private static final UUID UNTOUCHED = UUID.randomUUID();
  private static final UUID OWED = UUID.randomUUID();

  @Test
  void onlyAnAccountWhoseLegTookOffLessThanItsBalanceWasStoppedAtZero() {
    assertThat(
            BankWipeEarlierClamps.stoppedAtZero(
                Map.of(
                    FULL, new BigDecimal("100"),
                    STOPPED, new BigDecimal("1000"),
                    UNTOUCHED, new BigDecimal("50"),
                    OWED, new BigDecimal("-30")),
                Map.of(
                    FULL, new BigDecimal("-100"),
                    STOPPED, new BigDecimal("-600"),
                    OWED, new BigDecimal("30"))))
        .containsExactlyInAnyOrder(STOPPED, UNTOUCHED);
  }
}

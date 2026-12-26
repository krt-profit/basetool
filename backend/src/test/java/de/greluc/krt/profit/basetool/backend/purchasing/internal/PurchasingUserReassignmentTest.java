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

package de.greluc.krt.profit.basetool.backend.purchasing.internal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Two active trade-delegate appointments refuse an account merge. */
@ExtendWith(MockitoExtension.class)
class PurchasingUserReassignmentTest {

  @Mock private OwnedRowsMover mover;
  @Mock private PurchasingDelegateRepository delegates;
  @InjectMocks private PurchasingUserReassignment participant;

  private final UUID source = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();

  @Test
  void twoActiveAppointmentsRefuseTheMerge() {
    when(delegates.findFirstByUserIdAndRevokedAtIsNull(source))
        .thenReturn(Optional.of(new PurchasingDelegate()));
    when(delegates.findFirstByUserIdAndRevokedAtIsNull(target))
        .thenReturn(Optional.of(new PurchasingDelegate()));

    assertThatThrownBy(() -> participant.assertMergeable(source, target))
        .isInstanceOf(BadRequestException.class)
        .hasMessage("error.account_merge.two_trade_delegates");
  }

  @Test
  void oneActiveAppointmentDoesNot() {
    when(delegates.findFirstByUserIdAndRevokedAtIsNull(source))
        .thenReturn(Optional.of(new PurchasingDelegate()));
    when(delegates.findFirstByUserIdAndRevokedAtIsNull(target)).thenReturn(Optional.empty());

    assertThatCode(() -> participant.assertMergeable(source, target)).doesNotThrowAnyException();
  }
}

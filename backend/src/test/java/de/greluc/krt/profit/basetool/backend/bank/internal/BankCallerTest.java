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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.bank.api.BankActor;
import de.greluc.krt.profit.basetool.backend.bank.api.BankActors;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link BankCaller}: the caller's actor drops the stored Admin role while the
 * caller's token withholds it (REQ-SEC-082), and another member's actor never does.
 */
@ExtendWith(MockitoExtension.class)
class BankCallerTest {

  @Mock private AuthHelperService authHelperService;
  @Mock private BankActors bankActors;

  private BankCaller caller;
  private final UUID callerId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    caller = new BankCaller(authHelperService, bankActors);
    lenient().when(authHelperService.currentUserId()).thenReturn(Optional.of(callerId));
  }

  @Test
  void theCallersActor_whileTheTokenWithholdsAdmin_dropsTheAdminRole() {
    when(authHelperService.adminSecondFactorRequired()).thenReturn(true);
    BankActor withoutAdmin = BankActor.NOBODY;
    when(bankActors.ofCaller(callerId, true)).thenReturn(withoutAdmin);

    assertThat(caller.actor()).isSameAs(withoutAdmin);
    verify(bankActors, never()).ofCaller(callerId, false);
  }

  @Test
  void theCallersActor_withTheSecondFactor_keepsEveryStoredRole() {
    when(authHelperService.adminSecondFactorRequired()).thenReturn(false);

    caller.freshActorOf(callerId);

    verify(bankActors).ofCaller(callerId, false);
  }

  @Test
  void anotherMembersActor_keepsTheirAdminRoleWhileTheCallersIsWithheld() {
    lenient().when(authHelperService.adminSecondFactorRequired()).thenReturn(true);
    UUID other = UUID.randomUUID();

    caller.freshActorOf(other);

    verify(bankActors).ofCaller(other, false);
    verify(bankActors, never()).ofCaller(other, true);
  }
}

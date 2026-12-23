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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchKind;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Pins the trigger's lock order: the bound on its lock waits (REQ-PATCH-005), the history, then the
 * Profit hierarchy exclusively, then the effects (REQ-PATCH-065).
 */
@ExtendWith(MockitoExtension.class)
class PatchChangeTriggerLockOrderTest {

  @Mock private PatchChangeRepository repository;
  @Mock private PatchChangeEffects effects;
  @Mock private WipePreview wipePreview;
  @Mock private WipeExceptionCatalogue exceptionCatalogue;
  @Mock private HomeLocationOffer homeLocationOffer;
  @Mock private PatchChangeHistory history;
  @Mock private PatchChangeLiveSync liveSync;
  @Mock private AuditRecorder auditRecorder;
  @Mock private AuthHelperService authHelper;
  @Mock private PlatformTransactionManager transactionManager;
  @Mock private ProfitHierarchyService profitHierarchy;
  @InjectMocks private PatchChangeTrigger trigger;

  @Test
  void theTriggerBoundsItsLockWaitsThenHoldsTheHistoryAndTheHierarchyBeforeAnyEffect() {
    when(effects.apply(any())).thenThrow(new IllegalStateException("effects reached"));

    assertThatThrownBy(() ->
            trigger.trigger(
                new TriggerPatchChangeRequest(
                    "5.0.0",
                    PatchKind.REBUILD,
                    null,
                    new PatchChangeOptions(Set.of(), false, false, false, false, false),
                    "5.0.0")))
        .hasMessage("effects reached");

    InOrder order = inOrder(repository, profitHierarchy, effects);
    order.verify(repository).boundLockWaits("20000ms");
    order.verify(repository).lockHistory();
    order.verify(profitHierarchy).lockExclusively();
    order.verify(effects).apply(any());
  }
}

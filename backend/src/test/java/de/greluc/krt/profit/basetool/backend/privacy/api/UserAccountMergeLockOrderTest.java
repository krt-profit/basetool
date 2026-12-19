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

package de.greluc.krt.profit.basetool.backend.privacy.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pins the account merge's lock order: the Profit hierarchy before any participant's lock
 * (REQ-PATCH-065).
 */
@ExtendWith(MockitoExtension.class)
class UserAccountMergeLockOrderTest {

  @Mock private UserRepository userRepository;
  @Mock private AuditRecorder auditRecorder;
  @Mock private EntityManager entityManager;
  @Mock private PreparedUserReassignmentParticipant participant;
  @Mock private ProfitHierarchyService profitHierarchy;

  @Test
  void aMergeTakesTheProfitHierarchyBeforeTheParticipantsAndTheAccountRows() {
    UUID source = UUID.randomUUID();
    UUID target = UUID.randomUUID();
    UserAccountMergeService service =
        new UserAccountMergeService(
            userRepository, auditRecorder, entityManager, List.of(participant), profitHierarchy);

    assertThatThrownBy(() -> service.merge(source, target, UUID.randomUUID()))
        .isInstanceOf(NotFoundException.class);

    InOrder order = inOrder(profitHierarchy, participant, userRepository);
    order.verify(profitHierarchy).lockForOrderWrite();
    order.verify(participant).prepareMerge(source, target);
    order.verify(userRepository).lockAccountsForMerge(List.of(source, target));
  }
}

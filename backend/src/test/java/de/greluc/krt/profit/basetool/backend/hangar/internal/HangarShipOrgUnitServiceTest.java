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

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.squadron;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import de.greluc.krt.profit.basetool.backend.support.GrantedShipLocks;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** A unit change announces every unit it touched to the unit overviews (REQ-HANGAR-013). */
@ExtendWith(MockitoExtension.class)
class HangarShipOrgUnitServiceTest {

  @Mock private ShipRepository shipRepository;
  @Mock private OrgUnitStampingService orgUnitStampingService;
  @Mock private AuditRecorder auditRecorder;
  @Mock private HangarUnitLiveSync unitLiveSync;
  @Mock private UserService userService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private HangarRelocationGuard relocationGuard;

  private HangarShipOrgUnitService service;

  @BeforeEach
  void setUp() {
    service =
        new HangarShipOrgUnitService(
            shipRepository,
            new GrantedShipLocks(),
            orgUnitStampingService,
            auditRecorder,
            unitLiveSync,
            new HangarAdminNotifier(userService, eventPublisher),
            relocationGuard);
  }

  @Test
  void bulkUnitChange_announcesTheOldUnitsAndTheTarget() {
    UUID userId = UUID.randomUUID();
    User owner = new User();
    owner.setId(userId);
    Squadron from = squadron(UUID.randomUUID());
    Squadron target = squadron(UUID.randomUUID());
    Ship inFrom = new Ship();
    inFrom.setId(UUID.randomUUID());
    inFrom.setOwner(owner);
    inFrom.setOwningOrgUnit(from);
    Ship unitless = new Ship();
    unitless.setId(UUID.randomUUID());
    unitless.setOwner(owner);
    List<UUID> ids = List.of(inFrom.getId(), unitless.getId());
    when(shipRepository.lockAllByIdOrderById(ids)).thenReturn(List.of(inFrom, unitless));
    when(orgUnitStampingService.resolveOwnerMembershipTarget(owner, target.getId()))
        .thenReturn(target);

    service.bulkChangeShipOrgUnit(userId, ids, target.getId());

    verify(unitLiveSync).shipsChanged(Arrays.asList(target, from, null));
  }
}

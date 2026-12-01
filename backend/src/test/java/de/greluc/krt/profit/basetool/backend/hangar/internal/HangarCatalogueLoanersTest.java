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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Which members the hangar reconciles for a catalogue trigger (REQ-HANGAR-036, ADR-0421 amendment
 * 3): the owners of the concept types the trigger regranted and of the types whose concept mark it
 * moved, which a trigger without a known start cannot list among the regranted; a ship-type merge,
 * which moves ships between types, reconciles every member it may concern.
 */
@ExtendWith(MockitoExtension.class)
class HangarCatalogueLoanersTest {

  private static final UUID KRAKEN = UUID.fromString("5e1f0000-0000-4000-8000-0000000002c1");
  private static final UUID HULL_D = UUID.fromString("5e1f0000-0000-4000-8000-0000000002c2");

  @Mock private LoanerHoldings holdings;
  @Mock private ShipRepository shipRepository;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private UserService userService;
  @Mock private HangarOwnLiveSync ownLiveSync;

  private HangarCatalogueLoaners observer;

  @BeforeEach
  void setUp() {
    observer =
        new HangarCatalogueLoaners(
            holdings, shipRepository, shipTypeRepository, eventPublisher, userService, ownLiveSync);
  }

  @Test
  void aTriggerReconcilesTheOwnersOfTheRegrantedTypesAndOfTheTypesWhoseMarkItMoved() {
    ShipTypeStatusChange lifted =
        new ShipTypeStatusChange(HULL_D, ShipTypeStatus.CONCEPT_SHIP, ShipTypeStatus.FLIGHT_READY);
    when(shipRepository.findAllByShipTypeId(HULL_D)).thenReturn(List.of());
    when(holdings.reconcileHoldersOf(Set.of(KRAKEN, HULL_D), LoanerTrigger.CONCEPT_MARK))
        .thenReturn(LoanerReconcile.NONE);

    observer.loanerGrantsChanged(LoanerGrantTrigger.CONCEPT_MARK, List.of(lifted), Set.of(KRAKEN));

    verify(holdings, never()).reconcileAffected(any());
  }

  @Test
  void aTriggerThatRegrantedNothingAndMovedNoMarkReconcilesNobody() {
    when(holdings.reconcileHoldersOf(Set.of(), LoanerTrigger.MAPPING))
        .thenReturn(LoanerReconcile.NONE);

    observer.loanerGrantsChanged(LoanerGrantTrigger.MAPPING, List.of(), Set.of());

    verify(holdings, never()).reconcileAffected(any());
  }

  @Test
  void aShipTypeMergeReconcilesEveryMemberItMayConcern() {
    when(holdings.reconcileAffected(LoanerTrigger.SHIP_TYPE_MERGE))
        .thenReturn(LoanerReconcile.NONE);

    observer.loanerGrantsChanged(LoanerGrantTrigger.SHIP_TYPE_MERGE, List.of(), Set.of());

    verify(holdings, never()).reconcileHoldersOf(any(), any());
  }
}

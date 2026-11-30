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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * An APPLY that will merge ship-type twins takes the loaner-grants lock before its first ship-type
 * write, and an APPLY without twins or a preview takes none (REQ-HANGAR-041, ADR-0421).
 */
@ExtendWith(MockitoExtension.class)
class P4kShipTwinsLockTest {

  @Mock private ShipTypeMergeService merges;
  @Mock private ShipTypeRepository shipTypes;

  private P4kShipTwins twins;

  @BeforeEach
  void setUp() {
    twins = new P4kShipTwins(merges, shipTypes);
  }

  @Test
  void anApplyWithTwinsTakesTheLoanerGrantsLock() {
    twins.lockBeforeMerging(List.of(twin()), context(true));

    verify(shipTypes).lockLoanerGrants();
  }

  @Test
  void anApplyWithoutTwinsTakesNoLock() {
    twins.lockBeforeMerging(List.of(), context(true));

    verifyNoInteractions(shipTypes);
  }

  @Test
  void aPreviewWithTwinsTakesNoLock() {
    twins.lockBeforeMerging(List.of(twin()), context(false));

    verifyNoInteractions(shipTypes);
  }

  /**
   * Builds a run that is an APPLY or a preview.
   *
   * @param apply whether it is an APPLY
   * @return the run
   */
  private static @NotNull P4kImportContext context(boolean apply) {
    P4kImportContext context = mock(P4kImportContext.class);
    when(context.isApply()).thenReturn(apply);
    return context;
  }

  /**
   * Builds a twin of two unsaved rows.
   *
   * @return the twin
   */
  private static @NotNull P4kShipTwins.Twin twin() {
    return new P4kShipTwins.Twin(
        new ShipType(),
        new ShipType(),
        mock(P4kShipDto.class),
        ShipTypeMergeReason.WIKI_UUID_IS_P4K_GUID);
  }
}

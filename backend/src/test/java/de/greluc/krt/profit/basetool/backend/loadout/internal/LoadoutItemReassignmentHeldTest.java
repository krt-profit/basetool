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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueReconciliationBusyException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which loadouts a merge could not lock is told by their ids (REQ-LOADOUT-020). */
class LoadoutItemReassignmentHeldTest {

  @Test
  void aLockedLoadoutThatDroppedTheItemMeanwhile_doesNotHideAHeldOne() {
    UUID retired = UUID.randomUUID();
    LoadoutItemReassignmentRepository repository = mock(LoadoutItemReassignmentRepository.class);
    when(repository.lockFreeNaming(retired)).thenReturn(List.of(UUID.randomUUID()));
    when(repository.naming(retired)).thenReturn(List.of(UUID.randomUUID()));

    assertThatThrownBy(() ->
            new LoadoutItemReassignment(repository).reassignGameItem(retired, UUID.randomUUID()))
        .isInstanceOf(CatalogueReconciliationBusyException.class);
  }
}

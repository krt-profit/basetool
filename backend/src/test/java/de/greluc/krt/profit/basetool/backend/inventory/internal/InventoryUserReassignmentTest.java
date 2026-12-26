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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.UserReassignmentParticipant.Moved;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** An account merge that moves Lager entries reaches the open pages and starmaps (REQ-MAP-014). */
@ExtendWith(MockitoExtension.class)
class InventoryUserReassignmentTest {

  @Mock private OwnedRowsMover mover;
  @Mock private LagerLiveSync liveSync;

  @InjectMocks private InventoryUserReassignment participant;

  private final UUID source = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();

  @Test
  void movedRowsAreAnnounced() {
    List<Moved> moved = List.of(new Moved("inventory_item", 2, 0));
    when(mover.move(anyList(), eq(source), eq(target))).thenReturn(moved);

    assertThat(participant.reassign(source, target)).isEqualTo(moved);
    verify(liveSync).stockChanged();
  }

  @Test
  void aMergeThatMovesNothingAnnouncesNothing() {
    when(mover.move(anyList(), eq(source), eq(target))).thenReturn(List.of());

    participant.reassign(source, target);

    verifyNoInteractions(liveSync);
  }
}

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pins the SCU storage-precision invariant of {@link InventoryItem}: the
 * {@code @PrePersist}/{@code @PreUpdate} hook rounds every persisted amount to three decimals; and
 * its earmark slices, read through views and changed only through the row's mutators.
 */
class InventoryItemTest {

  @Test
  void lifecycleCallbackRoundsTheAmountField() {
    InventoryItem item = new InventoryItem();
    item.setAmount(37.160000000000004);

    item.roundAmountToScuScale();

    assertEquals(37.16, item.getAmount());
  }

  @Test
  void jobOrderSlices_changeOnlyThroughTheRowsMutators() {
    InventoryItem item = new InventoryItem();
    InventoryJobOrderAllocation kept = new InventoryJobOrderAllocation();
    kept.setJobOrderId(UUID.randomUUID());
    InventoryJobOrderAllocation filtered = new InventoryJobOrderAllocation();
    filtered.setJobOrderId(UUID.randomUUID());
    InventoryJobOrderAllocation removed = new InventoryJobOrderAllocation();

    item.addJobOrderAllocation(kept);
    item.addJobOrderAllocation(filtered);
    item.addJobOrderAllocation(removed);

    assertThat(item.removeJobOrderAllocation(removed)).isTrue();
    assertThat(item.removeJobOrderAllocationsIf(slice -> slice == filtered)).isTrue();
    assertThat(item.getJobOrderAllocations()).containsExactly(kept);
    assertThatThrownBy(() -> item.getJobOrderAllocations().add(removed))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void missionSlices_changeOnlyThroughTheRowsMutators() {
    InventoryItem item = new InventoryItem();
    InventoryMissionAllocation kept = new InventoryMissionAllocation();
    kept.setMissionId(UUID.randomUUID());
    InventoryMissionAllocation filtered = new InventoryMissionAllocation();
    filtered.setMissionId(UUID.randomUUID());
    InventoryMissionAllocation removed = new InventoryMissionAllocation();

    item.addMissionAllocation(kept);
    item.addMissionAllocation(filtered);
    item.addMissionAllocation(removed);

    assertThat(item.removeMissionAllocation(removed)).isTrue();
    assertThat(item.removeMissionAllocationsIf(slice -> slice == filtered)).isTrue();
    assertThat(item.getMissionAllocations()).containsExactly(kept);
    assertThatThrownBy(() -> item.getMissionAllocations().add(removed))
        .isInstanceOf(UnsupportedOperationException.class);
  }
}

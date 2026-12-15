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

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Create payload of one stock booking with several entries (REQ-INV-073): each entry is booked as
 * its own {@link InventoryItemCreateDto} would be, all of them in one transaction and none of them
 * allocated to a job order or mission.
 *
 * @param items the entries in the order the member entered them; one to {@link #MAX_ITEMS}
 */
public record InventoryItemBatchCreateDto(
    @NotNull @NotEmpty @Size(max = InventoryItemBatchCreateDto.MAX_ITEMS)
        List<@NotNull @Valid InventoryItemCreateDto> items) {

  /** The most entries one booking may carry. */
  public static final int MAX_ITEMS = 50;

  /**
   * Validates that no entry names a job order or mission, which only a booking of one entry may.
   *
   * @return {@code true} when every entry is free of allocations
   */
  @Schema(hidden = true)
  @AssertTrue(message = "{error.validation.inventory_batch_unallocated}")
  public boolean isFreeOfAllocations() {
    return items == null
        || items.stream()
            .allMatch(item ->
                item == null
                    || (item.jobOrderId() == null
                        && item.missionId() == null
                        && isEmpty(item.jobOrderAllocations())
                        && isEmpty(item.missionAllocations())));
  }

  /**
   * Whether an allocation list names nothing.
   *
   * @param allocations the list, or {@code null}
   * @return {@code true} when the list is absent or empty
   */
  private static boolean isEmpty(@Nullable List<InventoryAllocationInput> allocations) {
    return allocations == null || allocations.isEmpty();
  }
}

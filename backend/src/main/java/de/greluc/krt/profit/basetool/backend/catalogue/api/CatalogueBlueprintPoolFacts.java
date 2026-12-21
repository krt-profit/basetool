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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one blueprint pool the catalogue exchange delivers, each value with its own attested
 * origin (REQ-CATX-020).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID
 * @param className the record name ({@code class_name})
 * @param totalWeight the sum of the slot weights ({@code total_weight})
 * @param slots every slot in the catalogue's order, slots without a blueprint kept
 * @param p4kDeletedAt when the P4K import last missed the pool, or {@code null}
 * @param p4kHiddenAt when a review hid the pool, or {@code null}
 */
public record CatalogueBlueprintPoolFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<Double> totalWeight,
    @NotNull @Unmodifiable List<Slot> slots,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the slots. */
  public CatalogueBlueprintPoolFacts {
    slots = List.copyOf(slots);
  }

  /**
   * One slot of the pool.
   *
   * @param blueprintGuid the P4K GUID of the blueprint it names, or {@code null}
   * @param blueprintId the Basetool id of that blueprint, or {@code null} when the Basetool holds
   *     none of that GUID
   * @param weight the slot's weight, or {@code null}
   * @param origin the stricter origin of the blueprint link and the weight
   */
  public record Slot(
      @Nullable UUID blueprintGuid,
      @Nullable UUID blueprintId,
      @Nullable Double weight,
      @NotNull P4kValueOrigin origin) {}
}

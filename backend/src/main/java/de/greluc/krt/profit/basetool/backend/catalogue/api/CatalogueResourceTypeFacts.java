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
 * The facts of one P4K {@code ResourceType} the catalogue exchange delivers with its commodities,
 * each value with its own attested origin (REQ-CATX-019, REQ-P4K-113).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID
 * @param className the record name ({@code class_name})
 * @param validateDefaultCargoBox whether the game checks the default cargo box ({@code
 *     validate_default_cargo_box})
 * @param cargoContainers the default cargo containers, in the catalogue's order
 * @param p4kDeletedAt when the P4K import last missed the type, or {@code null}
 * @param p4kHiddenAt when a review hid the type, or {@code null}
 */
public record CatalogueResourceTypeFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<Boolean> validateDefaultCargoBox,
    @NotNull @Unmodifiable List<CargoContainer> cargoContainers,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the containers. */
  public CatalogueResourceTypeFacts {
    cargoContainers = List.copyOf(cargoContainers);
  }

  /**
   * One default cargo container.
   *
   * @param slot the container size slot, e.g. {@code oneSCU}
   * @param entityClassGuid the GUID of the container's entity class, or {@code null}
   * @param origin the stricter origin of the slot and the entity link
   */
  public record CargoContainer(
      @NotNull String slot, @Nullable UUID entityClassGuid, @NotNull P4kValueOrigin origin) {}
}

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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Create and update payload for a ship.
 *
 * <p>On create, {@link #owningOrgUnitId} is validated against the target user's memberships; when
 * {@code null} the user's single membership is stamped. It is ignored on update.
 *
 * <p>{@link #origin} is required on a create from the web form, where it must be {@code PLEDGE} or
 * {@code IN_GAME}; a connected application's create without one stores {@code UNKNOWN}. On update,
 * {@code null} keeps the stored origin (REQ-HANGAR-017).
 *
 * <p>{@link #insurance} is required on every write through the REST API; only the edit of a loaner,
 * which has none, carries {@code null} (REQ-HANGAR-035, REQ-HANGAR-042).
 */
public record ShipRequestDto(
    @Nullable String name,
    @NotNull(message = "{validation.shiptype.required}") UUID shipTypeId,
    @NotBlank(message = "{validation.insurance.required}")
        @Pattern(
            regexp = "^(0|([1-9]|[1-9][0-9]|1[0-1][0-9]|120)|LTI)$",
            message = "{validation.insurance.pattern}")
        @Nullable
        String insurance,
    @Nullable UUID locationId,
    boolean fitted,
    @Nullable Long version,
    @Nullable UUID owningOrgUnitId,
    @Nullable ShipOrigin origin) {

  /**
   * Builds the edit of a loaner's location and fitted mark: it keeps the loaner's type and names no
   * name, insurance, unit or origin, which a loaner edit may not set (REQ-HANGAR-042).
   *
   * @param shipTypeId the loaner's own type
   * @param locationId the location, or {@code null} for none
   * @param fitted whether the loaner is fitted
   * @param version the loaner's version the member last saw
   * @return the update payload
   */
  public static ShipRequestDto loanerEdit(
      UUID shipTypeId, @Nullable UUID locationId, boolean fitted, @Nullable Long version) {
    return new ShipRequestDto(null, shipTypeId, null, locationId, fitted, version, null, null);
  }
}

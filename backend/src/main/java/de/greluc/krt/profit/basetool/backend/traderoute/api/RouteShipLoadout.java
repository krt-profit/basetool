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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The loadout a member picks for a hangar ship (REQ-TRADE-017).
 *
 * @param kind which loadout counts
 * @param loadoutId the stored loadout, or {@code null} for the other kinds
 */
public record RouteShipLoadout(@NotNull RouteLoadoutKind kind, @Nullable UUID loadoutId) {

  /**
   * Whether a stored loadout is named, and only then.
   *
   * @return {@code true} when the id goes with the kind
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A stored loadout has an id, any other choice has none")
  public boolean isLoadoutNamed() {
    return (kind == RouteLoadoutKind.STORED) == (loadoutId != null);
  }
}

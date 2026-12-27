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

import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO that takes a shared loadout over (REQ-LOADOUT-039). The name is stripped.
 *
 * @param code the code as typed; the lookup judges its text
 * @param shipId the member's ship
 * @param name the new loadout's name, 1 to 60 characters; a taken one gets a number
 */
public record LoadoutTakeOverRequest(
    @Nullable String code,
    @NotNull UUID shipId,
    @NotBlank @Size(max = LoadoutLimits.MAX_NAME) String name) {

  /** Strips and composes the name. */
  public LoadoutTakeOverRequest {
    name = StringNormalization.stripAndCompose(name);
  }

  /**
   * Names the ship and not the code (REQ-TRADE-089).
   *
   * @return the masked text
   */
  @Override
  public @org.jetbrains.annotations.NotNull String toString() {
    return "LoadoutTakeOverRequest[shipId=" + shipId + "]";
  }
}

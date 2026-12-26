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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Reads a loadout with the part that counts on every slot (REQ-LXCH-004). */
public interface ResolvedLoadoutReader {

  /**
   * Resolves one of the member's loadouts as the editor does.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return the resolved loadout, or empty when no ship of the member has such a loadout
   */
  @NotNull
  Optional<ResolvedLoadoutView> read(@NotNull UUID memberId, @NotNull UUID loadoutId);
}

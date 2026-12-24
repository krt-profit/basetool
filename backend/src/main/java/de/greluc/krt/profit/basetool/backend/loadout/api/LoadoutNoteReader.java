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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Reads private notes for a caller with the right to them (REQ-LOADOUT-009, REQ-LXCH-007). */
public interface LoadoutNoteReader {

  /**
   * Lists the notes of one of the member's loadouts, those of gone slots included.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return its notes, by slot path; every note of a dormant loadout is without a slot
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  @NotNull
  LoadoutNotesDto view(@NotNull UUID userId, @NotNull UUID loadoutId);
}

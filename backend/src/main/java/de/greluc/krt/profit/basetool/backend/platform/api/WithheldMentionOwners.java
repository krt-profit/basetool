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

package de.greluc.krt.profit.basetool.backend.platform.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Names the members behind the rows of a table whose text the person search withholds, so an admin
 * turns to the member instead of reading it (REQ-LOADOUT-051).
 */
public interface WithheldMentionOwners {

  /**
   * Returns the table whose rows it knows.
   *
   * @return the physical table of a {@link PersonMentionSource.Target#textWithheld() withheld}
   *     target
   */
  @NotNull
  String table();

  /**
   * Finds the members some rows belong to.
   *
   * @param rowIds the rows, by the target's id column; never empty
   * @return the {@code app_user.id} by row; a row without a member is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> ownersOf(@NotNull Collection<UUID> rowIds);
}

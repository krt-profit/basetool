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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a new loadout starts with.
 *
 * @param sets the slots, the paint and the weapon assignments
 * @param buildVersion the Build they were last saved with, or {@code null}
 * @param origin where they come from
 */
record LoadoutContent(
    @NotNull LoadoutEquipment sets, @Nullable String buildVersion, @NotNull LoadoutOrigin origin) {

  /** Nothing, for a loadout the member creates empty. */
  static final LoadoutContent EMPTY =
      new LoadoutContent(LoadoutEquipment.NONE, null, LoadoutOrigin.CREATED);
}

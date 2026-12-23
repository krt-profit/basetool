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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Which loadout a hangar ship flies with on a journey (REQ-LOADOUT-044). */
public sealed interface LoadoutChoice {

  /** The loadout the member marked as active, the default one without a mark. */
  record Active() implements LoadoutChoice {}

  /** The default loadout of the ship's type. */
  record Default() implements LoadoutChoice {}

  /**
   * One loadout of the ship; the active one counts when the ship no longer has it.
   *
   * @param loadoutId the loadout
   */
  record Stored(@NotNull UUID loadoutId) implements LoadoutChoice {}
}

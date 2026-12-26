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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A hangar ship with the loadout it flies with, resolved.
 *
 * @param ship the ship
 * @param loadoutId the loadout that counts, or {@code null} for the default one
 * @param chosenGone whether the ship no longer has the chosen loadout
 * @param flown the resolved loadout, {@link ResolvedLoadout#EMPTY} for the default one
 * @param factory the resolved default loadout to compare it with, likewise
 * @param parts the mounted parts the reader asked for
 */
record ResolvedOutfit(
    @NotNull FlownShip ship,
    @Nullable UUID loadoutId,
    boolean chosenGone,
    @NotNull ResolvedLoadout flown,
    @NotNull ResolvedLoadout factory,
    @NotNull @Unmodifiable List<CountedPart> parts) {

  /**
   * Copies the parts.
   *
   * @param ship the ship
   * @param loadoutId the loadout that counts
   * @param chosenGone whether the chosen loadout is gone
   * @param flown the resolved loadout
   * @param factory the resolved default loadout
   * @param parts the mounted parts
   */
  ResolvedOutfit {
    parts = List.copyOf(parts);
  }
}

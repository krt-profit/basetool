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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** The assumptions behind the effect of crafting quality on an item's values (REQ-LCALC-001). */
final class QualityAssumptions {

  private QualityAssumptions() {}

  /**
   * Lists the assumptions behind the effect of quality on an item's fire rate; the formula contract
   * shows that effect for personal weapons only.
   *
   * @param item the crafted item, or {@code null} when the recipe names none
   * @return the assumptions, empty when the effect is evidenced
   */
  static @NotNull @Unmodifiable List<ValueAssumption> ofFireRate(@Nullable GameItem item) {
    return item != null && isShipWeapon(item)
        ? List.of(ValueAssumption.SHIP_WEAPON_FIRE_RATE)
        : List.of();
  }

  /**
   * Tests whether an item is a ship weapon. An item only the P4K names has no kind of its own, but
   * a type.
   *
   * @param item the item
   * @return {@code true} for a ship weapon
   */
  private static boolean isShipWeapon(@NotNull GameItem item) {
    return item.getKind() == GameItemKind.VEHICLE_WEAPON
        || ShipComponentType.fromWikiType(item.getWikiType()) == ShipComponentType.WEAPON_GUN;
  }
}

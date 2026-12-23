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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mounted part the calculator counts, a fixed or hidden one included.
 *
 * @param slot the port with the part that counts
 * @param values the part's stored values, {@link LoadoutItemValues#NONE} for a factory part the
 *     catalogue does not know
 * @param quality what the qualities of the entry make of them
 */
record CountedPart(
    @NotNull ResolvedSlot slot, @NotNull LoadoutItemValues values, @NotNull QualityEffect quality) {

  /**
   * Names the part with its slot.
   *
   * @return the slot's path and the part, without a part when the catalogue does not know it
   */
  @NotNull
  SlotPartDto named() {
    return new SlotPartDto(slot.path(), LoadoutPartDto.ofNullable(slot.item()));
  }

  /**
   * Returns the equipment the part is.
   *
   * @return the kind of its item type, that of its port when no type is known, or {@code null} when
   *     it is no equipment
   */
  @Nullable
  LoadoutSlotKind kind() {
    String type = itemType();
    return type == null ? slot.kind() : LoadoutSlotKind.ofType(type);
  }

  /**
   * Tells whether the part is of an item type that is no equipment.
   *
   * @param type the item type as the game files spell it
   * @return whether its item has the type; when no item type is known, whether its port takes it
   */
  boolean isOfType(@NotNull String type) {
    String itemType = itemType();
    if (itemType != null) {
      return type.equals(itemType);
    }
    Set<String> taken =
        slot.port().types().stream()
            .map(LoadoutSlotKind::withoutSubType)
            .collect(Collectors.toSet());
    return taken.contains(type);
  }

  private @Nullable String itemType() {
    return slot.item() == null ? null : slot.item().type();
  }

  /**
   * Returns a base value at the qualities of the entry.
   *
   * @param property the base value's property
   * @return the value, none when the catalogue does not state it
   */
  @NotNull
  CraftedValue stat(@NotNull BlueprintStatProperty property) {
    return quality.valueOf(property, values.stats().get(property));
  }
}

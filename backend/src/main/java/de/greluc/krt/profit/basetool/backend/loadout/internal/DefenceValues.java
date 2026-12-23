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
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Computes the shields of a loadout and lists its armour (REQ-LCALC-003, REQ-LCALC-004). */
final class DefenceValues {

  /** The item type of a ship's armour, which no slot takes. */
  private static final String ARMOUR = "Armor";

  /** Regeneration and delays, then resistance and absorption per damage type. */
  private static final Set<GameItemFact> SHIELD_FACTS = shieldFacts();

  private static final Set<GameItemFact> ARMOUR_FACTS =
      Arrays.stream(GameItemFact.values())
          .filter(fact -> fact.getGroup() == GameItemFactGroup.VEHICLE_ARMOR)
          .collect(Collectors.toUnmodifiableSet());

  private DefenceValues() {}

  /**
   * Computes what protects a ship.
   *
   * @param parts the mounted parts
   * @param hullHealth the health of the ship type's hull, or {@code null}
   * @return the installed shield capacity, the shields and the armour
   */
  static @NotNull LoadoutDefenceDto of(
      @NotNull List<CountedPart> parts, @Nullable Double hullHealth) {
    InstalledSum<Double> capacity = new InstalledSum<>(Double::sum);
    List<LoadoutShieldDto> shields = new ArrayList<>();
    List<LoadoutArmourDto> armour = new ArrayList<>();
    for (CountedPart part : parts) {
      if (part.kind() == LoadoutSlotKind.SHIELD) {
        CraftedValue health = part.stat(BlueprintStatProperty.SHIELD_MAX_HEALTH);
        capacity.add(part.named(), health.value(), health.assumptions());
        shields.add(
            new LoadoutShieldDto(
                part.named(), health.value(), LoadoutFactDto.of(part.values(), SHIELD_FACTS)));
      } else if (part.slot().holds(ARMOUR)) {
        armour.add(
            new LoadoutArmourDto(
                part.named(),
                part.stat(BlueprintStatProperty.HEALTH_MAX_HEALTH).value(),
                LoadoutFactDto.of(part.values(), ARMOUR_FACTS)));
      }
    }
    return new LoadoutDefenceDto(capacity.total(), shields, armour, hullHealth);
  }

  private static @NotNull Set<GameItemFact> shieldFacts() {
    Set<GameItemFact> shown =
        EnumSet.range(GameItemFact.SHIELD_MAX_REGEN, GameItemFact.SHIELD_DOWNED_REGEN_DELAY);
    shown.addAll(
        EnumSet.range(
            GameItemFact.SHIELD_RESISTANCE_PHYSICAL_MIN, GameItemFact.SHIELD_ABSORPTION_STUN_MAX));
    return Collections.unmodifiableSet(shown);
  }
}

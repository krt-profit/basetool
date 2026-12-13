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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import com.google.common.collect.ImmutableSet;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The groups of catalogue item types the Lager books as item stock beside every blueprint output
 * (REQ-INV-029, ADR-0370), keyed on the item's P4K type ({@code GameItem#wikiType}) and sub-type,
 * and for some groups on a shop's item list or a vehicle's default loadout as well.
 *
 * <p>Clothing, paints, decoration, consumables, a ship's fixed parts and every turret that neither
 * a shop sells nor an offered ship type carries on an editable port belong to no group, so the
 * Lager books them only when a blueprint produces them.
 */
@RequiredArgsConstructor
enum StockableItemGroup {

  /** Hand-held weapons, knives and gadgets such as multi-tools; grenades and flares are used up. */
  FPS_WEAPONS(ImmutableSet.of("WeaponPersonal"), ImmutableSet.of("Grenade"), Admission.TYPE),

  /**
   * Optics, barrels, underbarrel and utility attachments; magazines and missiles are ammunition.
   */
  WEAPON_ATTACHMENTS(
      ImmutableSet.of("WeaponAttachment"), ImmutableSet.of("Magazine", "Missile"), Admission.TYPE),

  /** Helmets, torso, arm and leg armour, backpacks and undersuits. */
  ARMOUR(
      ImmutableSet.of(
          "Char_Armor_Helmet",
          "Char_Armor_Torso",
          "Char_Armor_Arms",
          "Char_Armor_Legs",
          "Char_Armor_Backpack",
          "Char_Armor_Undersuit"),
      ImmutableSet.of(),
      Admission.TYPE),

  /** Jetpacks. */
  JETPACKS(ImmutableSet.of("Suit"), ImmutableSet.of(), Admission.TYPE),

  /**
   * Every ship component and ship weapon the Lager labels as a component (REQ-INV-061) except
   * turrets, which {@link #OBTAINABLE_TURRETS} covers, plus ground-vehicle missile launchers.
   */
  SHIP_COMPONENTS(
      shipComponentTypesWithoutTurrets("GroundVehicleMissileLauncher"),
      ImmutableSet.of(),
      Admission.TYPE),

  /**
   * Turrets and utility turrets a shop sells or an offered ship type's default loadout mounts on an
   * editable port, such as the VariPuck gimbal mounts (ADR-0370 Amendments 2 and 3); a ship's fixed
   * turrets are neither.
   */
  OBTAINABLE_TURRETS(
      ImmutableSet.of(ShipComponentType.TURRET.getWikiType(), "UtilityTurret"),
      ImmutableSet.of(),
      Admission.SHOP_OR_EDITABLE_MOUNT),

  /** Mining modules, mining gadgets and salvage modifiers. */
  MINING_AND_SALVAGE_MODULES(
      ImmutableSet.of("MiningModifier", "Gadget", "SalvageModifier"),
      ImmutableSet.of(),
      Admission.TYPE),

  /** Self-storage containers such as the Stor*All boxes. */
  STORAGE_CONTAINERS(ImmutableSet.of("InventoryContainer"), ImmutableSet.of(), Admission.TYPE),

  /** Comp-boards, server blades, passcode disks, keycards, access cards and data drives. */
  ACCESS_CHIPS(ImmutableSet.of("RemovableChip"), ImmutableSet.of(), Admission.TYPE),

  /**
   * Loot and collectibles such as artifacts, medals, ingots and creature parts; mineable gems are
   * materials and food is used up.
   */
  LOOT(ImmutableSet.of("Misc"), ImmutableSet.of("Mineable", "Consumable"), Admission.TYPE);

  /**
   * Every item type a group books by its type alone, for {@link GameItemRepository#STOCKED_ITEM}.
   */
  @Unmodifiable static final Set<String> TYPES = typesAdmittedBy(Admission.TYPE);

  /**
   * Every item type a group books only when a listed shop's item list names the item or an offered
   * ship type's default loadout mounts it on an editable port, for {@link
   * GameItemRepository#STOCKED_ITEM}; never empty, as that predicate requires.
   */
  @Unmodifiable
  static final Set<String> SHOP_OR_MOUNT_TYPES = typesAdmittedBy(Admission.SHOP_OR_EDITABLE_MOUNT);

  /**
   * The type and sub-type keys the groups leave out, for {@link GameItemRepository#STOCKED_ITEM};
   * never empty, as that predicate requires.
   */
  @Unmodifiable
  static final Set<String> EXCLUDED_TYPE_SUB_TYPES =
      Arrays.stream(values())
          .flatMap(StockableItemGroup::excludedTypeSubTypes)
          .collect(Collectors.toUnmodifiableSet());

  /** The P4K item types of the group. */
  @Unmodifiable private final ImmutableSet<String> types;

  /** The sub-types of the group's types that stay out of the Lager. */
  @Unmodifiable private final ImmutableSet<String> excludedSubTypes;

  /** What an item of the group's types needs beside its type and sub-type. */
  private final Admission admission;

  /** What, beside its type and sub-type, a group asks of an item before the Lager books it. */
  enum Admission {

    /** Nothing: the type and sub-type alone. */
    TYPE,

    /**
     * A listed shop's known item list naming the item (REQ-P4K-044), or an offered ship type's
     * default loadout mounting it on an editable port (REQ-P4K-084).
     */
    SHOP_OR_EDITABLE_MOUNT
  }

  /**
   * Collects the item types of the groups with one admission.
   *
   * @param admission the admission
   * @return the types of every group with that admission
   */
  @NotNull
  @Unmodifiable
  private static Set<String> typesAdmittedBy(@NotNull Admission admission) {
    return Arrays.stream(values())
        .filter(group -> group.admission == admission)
        .flatMap(group -> group.types.stream())
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Pairs each of the group's types with each of its excluded sub-types.
   *
   * @return the {@link GameItemRepository#typeSubTypeKey(String, String)} keys of the group
   */
  @NotNull
  private Stream<String> excludedTypeSubTypes() {
    return types.stream()
        .flatMap(type ->
            excludedSubTypes.stream()
                .map(subType -> GameItemRepository.typeSubTypeKey(type, subType)));
  }

  /**
   * Collects the item types of every ship component type except the turret, plus further types.
   *
   * @param furtherTypes item types the group books beside the component types
   * @return the item types
   */
  @NotNull
  @Unmodifiable
  private static ImmutableSet<String> shipComponentTypesWithoutTurrets(
      @NotNull String... furtherTypes) {
    return Stream.concat(
            Arrays.stream(ShipComponentType.values())
                .filter(type -> type != ShipComponentType.TURRET)
                .map(ShipComponentType::getWikiType),
            Arrays.stream(furtherTypes))
        .collect(ImmutableSet.toImmutableSet());
  }
}

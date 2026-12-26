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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedStatEvidence.Evidence;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Collects the configuration rows an item's {@code stats} come from, keyed by their owner's GUID,
 * and builds the model's stat blocks from them (REQ-P4K-030). Of several rows for one owner,
 * ammunition record or resistance macro, the first counts; of a weapon's ammunition selections, the
 * first primary one that names an ammunition, else the first that names one. A weapon that takes
 * its ammunition from an attached magazine names the ammunition its default attachments agree on.
 */
final class P4kReducedItemStats {

  /**
   * The datasets this part reads that the items' completeness depends on; it also reads {@link
   * Paths#VEHICLE_ARMOR}.
   */
  static final Set<String> PATHS =
      Set.of(
          Paths.WEAPON_ACTIONS,
          Paths.AMMO_SELECTIONS,
          Paths.COMBAT_BASES,
          Paths.AMMO_DEFINITIONS,
          Paths.SHIELDS,
          Paths.QUANTUM_DRIVES,
          Paths.RESOURCE_COMPONENTS,
          Paths.SUIT_ARMOR,
          Paths.RESISTANCE_MACROS,
          Paths.CLOTHING,
          Paths.RADARS,
          Paths.MODIFIERS,
          Paths.DURABILITY);

  /** The datasets whose rows name the item they belong to. */
  static final Set<String> OWNED =
      Set.of(
          Paths.WEAPON_ACTIONS,
          Paths.AMMO_SELECTIONS,
          Paths.COMBAT_BASES,
          Paths.SHIELDS,
          Paths.QUANTUM_DRIVES,
          Paths.RESOURCE_COMPONENTS,
          Paths.SUIT_ARMOR,
          Paths.CLOTHING,
          Paths.RADARS,
          Paths.MODIFIERS,
          Paths.DURABILITY,
          Paths.VEHICLE_ARMOR);

  /** The ammunition selections that state a weapon fires no ammunition of its own. */
  private static final Set<String> NO_AMMUNITION = Set.of("noAdmittedOwnContainer", "noAmmunition");

  /** The ammunition selection of a weapon's declared primary ammunition. */
  private static final String DECLARED_PRIMARY = "declaredPrimary";

  /** The role of an ammunition selection that feeds a weapon's primary fire. */
  private static final String PRIMARY_ROLE = "primary";

  /**
   * The reason of an ammunition selection whose weapon ignores its own magazine and fires the
   * ammunition of the magazine attached to it.
   */
  private static final String ATTACHMENT_MAGAZINE = "attachmentMagazine";

  /** The field of an ammunition selection naming the ammunition. */
  private static final String AMMO_RECORD_INDEX = "ammoRecordIndex";

  /** The field of a default attachment naming the weapon's container its magazine matches. */
  private static final String DECLARED_CONTAINER = "declaredContainer";

  /**
   * The container type of a default attachment whose magazine matches the weapon's primary
   * container, which it stands in for on a weapon that ignores its own magazine.
   */
  private static final String PRIMARY_CONTAINER = "primary";

  /**
   * The reasons p4kx gives for a default attachment it could not place that the game cannot mount
   * either: a port the weapon does not declare and an entity the Build does not hold.
   */
  private static final Set<String> UNMOUNTABLE = Set.of("undeclaredPort", "unknownEntity");

  /**
   * The source types of an authored attachable effect that may hold a weapon modifier, since p4kx
   * types every other weapon modifier and item-port traversal it reads.
   */
  private static final Set<String> WEAPON_MODIFIER_SOURCES =
      Set.of("ItemWeaponModifiersParams", "ItemportTraversingModifiersParams");

  /** The item type of a mining laser, which fires its mining beam and no ammunition. */
  private static final String MINING_LASER = "WeaponMining";

  /** What is not told of an item whose type the catalogue cannot give. */
  private static final String ITEM_TYPE = "itemType";

  /** The sources whose values count for some item types only. */
  private static final Set<P4kStatSource> TYPED =
      Set.of(P4kStatSource.RESOURCE_FLOWS, P4kStatSource.DURABILITY);

  /** The item type of a power plant. */
  private static final String POWER_PLANT = "PowerPlant";

  /** The item type of a cooler. */
  private static final String COOLER = "Cooler";

  /** The item type of a missile, whose health counts as a stat block. */
  private static final String MISSILE = "Missile";

  /** The field naming a configuration row's owner. */
  private static final String OWNER = "ownerGuid";

  /** The field of a tagged union holding its type. */
  private static final String TYPE = "type";

  /** The field of a tagged union holding its payload. */
  private static final String VALUE = "value";

  /** The attachable effect p4kx keeps as authored data, naming only its source type. */
  private static final String AUTHORED = "authored";

  /** The attachable effect that applies further effects through item ports. */
  private static final String TRAVERSAL = "itemPortTraversal";

  /** The attachable effect of a weapon modifier. */
  private static final String WEAPON = "weapon";

  /** The message of a path that names no stat source, followed by the path. */
  private static final String NOT_A_STAT_SOURCE = "Not a stat source: ";

  private final Map<String, P4kReducedWeaponActions.Read> weapons = new HashMap<>();
  private final Map<String, AmmoSelection> ammoSelections = new HashMap<>();
  private final Map<Long, P4kItemStats.Ammo> ammoDefinitions = new HashMap<>();
  private final Map<String, P4kItemStats.Shield> shields = new HashMap<>();
  private final Map<String, P4kItemStats.QuantumDrive> quantumDrives = new HashMap<>();
  private final Map<String, Flows> flows = new HashMap<>();
  private final Map<String, Armor> armors = new HashMap<>();
  private final Map<String, P4kItemStats.Resistance> resistances = new HashMap<>();
  private final Map<String, P4kItemStats.Clothing> clothing = new HashMap<>();
  private final Map<String, P4kItemStats.Radar> radars = new HashMap<>();
  private final Map<String, Modifier> modifiers = new HashMap<>();
  private final Map<String, Double> health = new HashMap<>();
  private final P4kReducedWeaponModes weaponModes = new P4kReducedWeaponModes();
  private final P4kReducedWeaponPlaces weaponPlaces = new P4kReducedWeaponPlaces();
  private final P4kReducedItemFacts itemFacts = new P4kReducedItemFacts();

  private final P4kReducedStatEvidence evidence = new P4kReducedStatEvidence();

  /** The dataset paths of the stat sources. */
  static final class Paths {

    /** The weapon action graphs. */
    static final String WEAPON_ACTIONS = "configurations.weaponActions";

    /** The ammunition each projectile action fires. */
    static final String AMMO_SELECTIONS = "projections.weaponProjectileAmmoSelections";

    /** The base values of each fire mode and ammunition. */
    static final String COMBAT_BASES = "projections.weaponCombatBases";

    /** The ammunition records. */
    static final String AMMO_DEFINITIONS = "definitions.ammoDefinitions";

    /** The shield generators. */
    static final String SHIELDS = "configurations.shieldGenerators";

    /** The quantum drives. */
    static final String QUANTUM_DRIVES = "configurations.quantumDrives";

    /** The resource flows of power plants and coolers. */
    static final String RESOURCE_COMPONENTS = "configurations.resourceComponents";

    /** The suit armours. */
    static final String SUIT_ARMOR = "configurations.suitArmor";

    /** The damage resistance macros a suit armour links. */
    static final String RESISTANCE_MACROS = "definitions.damageResistanceMacros";

    /** The clothing resistances. */
    static final String CLOTHING = "configurations.clothing";

    /** The radars. */
    static final String RADARS = "configurations.itemRadars";

    /** The attachable modifiers. */
    static final String MODIFIERS = "configurations.attachableModifiers";

    /** The health of items. */
    static final String DURABILITY = "configurations.durability";

    /**
     * The vehicle armours, read into item facts only; not in {@link #PATHS}, so the items'
     * completeness does not depend on them; their own completeness key is {@code vehicleArmor}.
     */
    static final String VEHICLE_ARMOR = "configurations.vehicleArmor";

    /** Non-instantiable holder of constants. */
    private Paths() {}
  }

  /**
   * The ammunition selections of one weapon.
   *
   * @param ammoRecordIndex the record index of the ammunition the weapon's stats take: of the first
   *     primary selection that names one, else of the first selection that names one; or {@code
   *     null}
   * @param primary whether that ammunition comes from a primary selection
   * @param types the selection types of all its actions
   */
  private record AmmoSelection(
      @Nullable Long ammoRecordIndex, boolean primary, @NotNull Set<String> types) {

    /** The selections of a weapon before its first row. */
    private static final AmmoSelection NONE = new AmmoSelection(null, false, Set.of());

    /**
     * Adds one selection: its type, and its ammunition when no ammunition is taken yet or it is the
     * first primary one.
     *
     * @param type the selection's type, or {@code null}
     * @param index the record index of the ammunition it names, or {@code null}
     * @param isPrimary whether the selection feeds the weapon's primary fire
     * @return the selections with this one added
     */
    @NotNull
    private AmmoSelection plus(@Nullable String type, @Nullable Long index, boolean isPrimary) {
      Set<String> all = new HashSet<>(types);
      all.add(type);
      boolean takes = index != null && (ammoRecordIndex == null || (isPrimary && !primary));
      return takes
          ? new AmmoSelection(index, isPrimary, all)
          : new AmmoSelection(ammoRecordIndex, primary, all);
    }
  }

  /**
   * The first generation flows of a resource component.
   *
   * @param power the first {@code Power} generation amount
   * @param coolant the first {@code Coolant} generation amount
   */
  private record Flows(@Nullable Double power, @Nullable Double coolant) {}

  /**
   * A suit armour.
   *
   * @param macroGuid the GUID of the linked damage resistance macro, or {@code null}
   */
  private record Armor(@Nullable String macroGuid) {}

  /**
   * An attachable modifier.
   *
   * @param salvage the first salvage modifier in slot order, or {@code null}
   * @param hidden whether an effect before it, or any effect when there is none, is authored and
   *     may hold a weapon modifier the catalogue does not state
   */
  private record Modifier(@Nullable P4kItemStats.Salvage salvage, boolean hidden) {}

  /**
   * Takes one row of a stat source.
   *
   * @param path the dataset path, one of {@link #PATHS} or {@link Paths#VEHICLE_ARMOR}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (Paths.AMMO_DEFINITIONS.equals(path)) {
      Long index = P4kReducedCells.whole(row.get("recordIndex"));
      if (index != null) {
        ammoDefinitions.computeIfAbsent(index, _ -> ammo(row));
        weaponModes.acceptAmmunition(index, row);
        evidence.acceptAmmunition(index, path, row);
      }
      return;
    }
    if (Paths.RESISTANCE_MACROS.equals(path)) {
      String guid = macroGuid(row);
      if (guid != null) {
        resistances.computeIfAbsent(guid, _ -> resistance(row));
        itemFacts.acceptMacro(guid, row);
        evidence.acceptMacro(guid, path, row);
      }
      return;
    }
    String owner = P4kReducedCells.text(row.get(OWNER));
    if (owner == null) {
      return;
    }
    P4kStatSource source = source(path);
    evidence.acceptOwned(owner, source, path, row);
    switch (source) {
      case AMMO_SELECTIONS -> {
        acceptAmmoSelection(owner, row);
        weaponModes.acceptSelection(owner, row);
        weaponPlaces.acceptSelection(owner, row);
      }
      case COMBAT_BASES -> {
        weaponModes.acceptBase(owner, row);
        weaponPlaces.acceptBase(owner, row);
      }
      case WEAPON_ACTIONS -> {
        weapons.computeIfAbsent(owner, _ -> P4kReducedWeaponActions.read(row));
        weaponModes.acceptActions(owner, row);
        weaponPlaces.acceptActions(owner, row);
      }
      case SHIELD -> {
        shields.computeIfAbsent(
            owner, _ -> new P4kItemStats.Shield(P4kReducedCells.number(row.get("maxHealth"))));
        itemFacts.acceptShield(owner, row);
      }
      case QUANTUM_DRIVE -> {
        quantumDrives.computeIfAbsent(owner, _ -> quantumDrive(row));
        itemFacts.acceptQuantumDrive(owner, row);
      }
      case RESOURCE_FLOWS -> {
        flows.computeIfAbsent(
            owner, _ -> new Flows(generated(row, "Power"), generated(row, "Coolant")));
        itemFacts.acceptFlows(owner, row);
      }
      case VEHICLE_ARMOR -> itemFacts.acceptVehicleArmor(owner, row);
      case SUIT_ARMOR ->
          armors.computeIfAbsent(
              owner, _ -> new Armor(P4kReducedCells.link(row.get("damageResistance"))));
      case CLOTHING -> clothing.computeIfAbsent(owner, _ -> clothing(row));
      case RADAR -> radars.computeIfAbsent(owner, _ -> radar(row));
      case MODIFIER -> modifiers.computeIfAbsent(owner, _ -> modifier(row));
      case DURABILITY -> {
        if (!health.containsKey(owner)) {
          health.put(owner, P4kReducedCells.number(row.get("health")));
        }
      }
      case AMMUNITION, DAMAGE_RESISTANCE ->
          throw new IllegalStateException(NOT_A_STAT_SOURCE + path);
      case null -> throw new IllegalStateException(NOT_A_STAT_SOURCE + path);
    }
  }

  /**
   * Reads the GUID of a damage resistance macro.
   *
   * @param row the {@code definitions.damageResistanceMacros} row
   * @return the GUID, or {@code null} when it cannot be read
   */
  @Nullable
  static String macroGuid(@NotNull JsonNode row) {
    return P4kReducedCells.guid(P4kReducedCells.value(row.get("source")).get("guid"));
  }

  /**
   * Names the stat source of an owned dataset.
   *
   * @param path the dataset path, one of {@link #PATHS} other than the linked ammunition records
   *     and resistance macros, or {@link Paths#VEHICLE_ARMOR}
   * @return the stat source
   * @throws IllegalArgumentException when the path is no owned stat source
   */
  @NotNull
  private static P4kStatSource source(@NotNull String path) {
    return switch (path) {
      case Paths.WEAPON_ACTIONS -> P4kStatSource.WEAPON_ACTIONS;
      case Paths.AMMO_SELECTIONS -> P4kStatSource.AMMO_SELECTIONS;
      case Paths.COMBAT_BASES -> P4kStatSource.COMBAT_BASES;
      case Paths.SHIELDS -> P4kStatSource.SHIELD;
      case Paths.QUANTUM_DRIVES -> P4kStatSource.QUANTUM_DRIVE;
      case Paths.RESOURCE_COMPONENTS -> P4kStatSource.RESOURCE_FLOWS;
      case Paths.SUIT_ARMOR -> P4kStatSource.SUIT_ARMOR;
      case Paths.CLOTHING -> P4kStatSource.CLOTHING;
      case Paths.RADARS -> P4kStatSource.RADAR;
      case Paths.MODIFIERS -> P4kStatSource.MODIFIER;
      case Paths.DURABILITY -> P4kStatSource.DURABILITY;
      case Paths.VEHICLE_ARMOR -> P4kStatSource.VEHICLE_ARMOR;
      default -> throw new IllegalArgumentException(NOT_A_STAT_SOURCE + path);
    };
  }

  /**
   * Builds the stat blocks of one item; health counts only for an item with another stat block. The
   * stats keep the origin of each stat source the item owns rows in, and of the ammunition record
   * and the resistance macro they link. A weapon whose fire modes have no certain place states
   * none.
   *
   * @param guid the item's GUID
   * @param type the item's type; without one the catalogue cannot give, the values that count for
   *     some types only are unusable
   * @return the stats, or {@code null} when the item has none
   */
  @Nullable
  P4kItemStats build(@NotNull String guid, @NotNull P4kSourced<String> type) {
    String itemType = type.value();
    Set<P4kStatGap> gaps = EnumSet.noneOf(P4kStatGap.class);
    Map<P4kStatSource, Evidence> sources = evidence.owned(guid);
    if (type.gap() == P4kGap.UNREADABLE) {
      Evidence untold = Evidence.untold(ITEM_TYPE);
      TYPED.forEach(source -> sources.computeIfPresent(source, (_, rows) -> rows.and(untold)));
    }
    int blocks = 0;
    P4kItemStats.Weapon weapon = null;
    P4kItemStats.TractorBeam tractorBeam = null;
    P4kReducedWeaponActions.Read actions = weapons.get(guid);
    if (actions != null) {
      AmmoSelection selection = ammoSelections.get(guid);
      Long ammoIndex = selection == null ? null : selection.ammoRecordIndex();
      if (ammoIndex != null) {
        sources.put(P4kStatSource.AMMUNITION, evidence.ammunition(ammoIndex));
      }
      for (Long index : weaponModes.ammunition(guid)) {
        sources.merge(P4kStatSource.AMMUNITION, evidence.ammunition(index), Evidence::and);
      }
      addUnread(sources, P4kStatSource.COMBAT_BASES, weaponPlaces.lackingKeys(guid));
      addUnread(sources, P4kStatSource.WEAPON_ACTIONS, weaponModes.unreadSequences(guid));
      P4kItemStats.Ammo ammo = ammoIndex == null ? null : ammoDefinitions.get(ammoIndex);
      weapon =
          new P4kItemStats.Weapon(
              actions.fireActions(),
              ammo,
              weaponPlaces.isPlaced(guid)
                  ? weaponModes.build(guid, actions.modeKinds(), actions.modeTools())
                  : null);
      if (ammo == null
          && !MINING_LASER.equalsIgnoreCase(itemType)
          && mayFireAmmunition(selection)) {
        gaps.add(P4kStatGap.WEAPON_AMMO);
      }
      tractorBeam = actions.tractorBeam();
      blocks++;
    }
    P4kItemStats.Shield shield = shields.get(guid);
    P4kItemStats.QuantumDrive quantumDrive = quantumDrives.get(guid);
    blocks += (shield == null ? 0 : 1) + (quantumDrive == null ? 0 : 1);
    Flows flow = flows.get(guid);
    P4kItemStats.PowerPlant powerPlant = null;
    if (POWER_PLANT.equalsIgnoreCase(itemType)) {
      powerPlant = new P4kItemStats.PowerPlant(flow == null ? null : flow.power());
      blocks++;
    }
    P4kItemStats.Cooler cooler = null;
    if (COOLER.equalsIgnoreCase(itemType)) {
      cooler = new P4kItemStats.Cooler(flow == null ? null : flow.coolant());
      blocks++;
    }
    Modifier modifier = modifiers.get(guid);
    if (modifier != null && modifier.hidden()) {
      gaps.add(P4kStatGap.WEAPON_MODIFIER);
    }
    P4kItemStats.Radar radar = radars.get(guid);
    if (radar != null || modifier != null || MISSILE.equalsIgnoreCase(itemType)) {
      blocks++;
    }
    Double itemHealth = blocks > 0 ? health.get(guid) : null;
    Armor armorRow = armors.get(guid);
    String macroGuid = armorRow == null ? null : armorRow.macroGuid();
    if (macroGuid != null) {
      sources.put(P4kStatSource.DAMAGE_RESISTANCE, evidence.macro(macroGuid));
    }
    P4kItemStats stats =
        new P4kItemStats(
            itemHealth,
            weapon,
            shield,
            quantumDrive,
            powerPlant,
            cooler,
            armor(armorRow),
            clothing.get(guid),
            radar,
            tractorBeam,
            modifier == null || modifier.salvage() == null
                ? null
                : new P4kItemStats.WeaponModifier(modifier.salvage()),
            gaps.isEmpty() ? null : Set.copyOf(gaps),
            P4kReducedStatEvidence.origins(sources),
            P4kReducedStatEvidence.unreadable(sources));
    return isEmpty(stats) ? null : stats;
  }

  /**
   * Adds values the catalogue does not give, which no cell marks as unreadable.
   *
   * @param sources the evidence by stat source
   * @param source the source of the values
   * @param paths the values' paths
   */
  private static void addUnread(
      @NotNull Map<P4kStatSource, Evidence> sources,
      @NotNull P4kStatSource source,
      @NotNull Set<String> paths) {
    if (!paths.isEmpty()) {
      sources.merge(source, new Evidence(P4kValueOrigin.UNENCRYPTED, paths, true), Evidence::and);
    }
  }

  /**
   * Builds the item facts of one item (REQ-P4K-111); they add no stat block. Each fact keeps the
   * origin of the rows it is read from: a suit armour's that of its row and the linked macro's.
   *
   * @param guid the item's GUID
   * @return the facts, or {@code null} when the item has none
   */
  @Nullable
  P4kItemFacts facts(@NotNull String guid) {
    Armor armorRow = armors.get(guid);
    String macroGuid = armorRow == null ? null : armorRow.macroGuid();
    return itemFacts.build(
        guid,
        macroGuid,
        evidence.owned(guid),
        macroGuid == null ? Evidence.NONE : evidence.macro(macroGuid));
  }

  /**
   * Records one ammunition selection of a weapon: its type, and its ammunition when the weapon has
   * none yet or this is its first primary selection with one.
   *
   * @param owner the weapon's GUID
   * @param row the selection row
   */
  private void acceptAmmoSelection(@NotNull String owner, @NotNull JsonNode row) {
    JsonNode selection = P4kReducedCells.value(row.get("selection"));
    String type = P4kReducedCells.text(selection.get(TYPE));
    boolean primary =
        DECLARED_PRIMARY.equals(type)
            || PRIMARY_ROLE.equals(P4kReducedCells.text(selection.get("role")));
    Long named = P4kReducedCells.whole(selection.get(AMMO_RECORD_INDEX));
    ammoSelections.put(
        owner,
        ammoSelections
            .getOrDefault(owner, AmmoSelection.NONE)
            .plus(type, named == null ? attachedAmmunition(selection) : named, primary));
  }

  /**
   * Reads the ammunition of a weapon that ignores its own magazine and fires that of the magazine
   * attached to it: the ammunition its default attachments agree on. Where the attachments name the
   * container they match ({@code declaredContainer}), those standing in for the primary container
   * count alone when there are any, and every attachment p4kx could not place must be one the game
   * cannot mount either; otherwise the list must be complete.
   *
   * @param selection the selection's value
   * @return the ammunition's record index, or {@code null} when the selection is of another reason,
   *     the attachments that count name no ammunition, another one each, or are listed incompletely
   */
  @Nullable
  private static Long attachedAmmunition(@NotNull JsonNode selection) {
    if (!ATTACHMENT_MAGAZINE.equals(P4kReducedCells.text(selection.get("reason")))) {
      return null;
    }
    List<JsonNode> attachments = P4kReducedCells.list(selection.get("defaultAttachments"));
    boolean complete =
        Boolean.TRUE.equals(P4kReducedCells.bool(selection.get("defaultAttachmentsComplete")));
    boolean matched =
        attachments.stream().anyMatch(attachment -> attachment.has(DECLARED_CONTAINER));
    List<JsonNode> counted;
    if (matched) {
      if (!complete && !unplacedAreUnmountable(selection)) {
        return null;
      }
      List<JsonNode> standIns =
          attachments.stream()
              .filter(attachment -> PRIMARY_CONTAINER.equals(declaredContainer(attachment)))
              .toList();
      counted = standIns.isEmpty() ? attachments : standIns;
    } else {
      if (!complete) {
        return null;
      }
      counted = attachments;
    }
    List<Long> named =
        counted.stream()
            .map(attachment -> P4kReducedCells.whole(attachment.get(AMMO_RECORD_INDEX)))
            .distinct()
            .toList();
    return named.size() == 1 ? named.getFirst() : null;
  }

  /**
   * Reads the type of the container a default attachment matches.
   *
   * @param attachment the default attachment
   * @return {@code primary}, {@code secondary}, {@code none}, or {@code null} when not stated
   */
  @Nullable
  private static String declaredContainer(@NotNull JsonNode attachment) {
    return P4kReducedCells.text(
        P4kReducedCells.value(attachment.get(DECLARED_CONTAINER)).get(TYPE));
  }

  /**
   * Whether an incomplete list of default attachments names only attachments the game cannot mount
   * either: each unplaced one's port is not declared on the weapon or its entity does not exist in
   * the Build.
   *
   * @param selection the selection's value
   * @return {@code true} when the list names unplaced attachments and each carries a reason in
   *     {@link #UNMOUNTABLE}; {@code false} when it names none or one of another reason only
   */
  private static boolean unplacedAreUnmountable(@NotNull JsonNode selection) {
    List<JsonNode> unplaced = P4kReducedCells.list(selection.get("unplacedAttachments"));
    return !unplaced.isEmpty()
        && unplaced.stream()
            .allMatch(attachment ->
                P4kReducedCells.list(attachment.get("reasons")).stream()
                    .map(P4kReducedCells::text)
                    .anyMatch(UNMOUNTABLE::contains));
  }

  /**
   * Whether a weapon without a selected ammunition may still fire one the catalogue does not link:
   * every weapon except one whose actions all state that it fires no ammunition of its own.
   *
   * @param selection the weapon's ammunition selections, or {@code null} when it has none
   * @return {@code true} unless every selection is one of {@link #NO_AMMUNITION}
   */
  private static boolean mayFireAmmunition(@Nullable AmmoSelection selection) {
    return selection == null
        || selection.types().stream()
            .anyMatch(type -> type == null || !NO_AMMUNITION.contains(type));
  }

  /**
   * Builds the armour block of an item from its link to a damage resistance macro.
   *
   * @param armor the item's suit armour, or {@code null}
   * @return the block, or {@code null} when the item has no suit armour
   */
  @Nullable
  private P4kItemStats.Armor armor(@Nullable Armor armor) {
    if (armor == null) {
      return null;
    }
    P4kItemStats.Resistance physical =
        armor.macroGuid() == null ? null : resistances.get(armor.macroGuid());
    return new P4kItemStats.Armor(
        physical == null ? null : new P4kItemStats.DamageResistance(physical));
  }

  /**
   * Reads the damage of one projectile from an ammunition row.
   *
   * @param row the {@code definitions.ammoDefinitions} row
   * @return the ammunition, with no damage for a projectile kind that states none
   */
  @NotNull
  private static P4kItemStats.Ammo ammo(@NotNull JsonNode row) {
    JsonNode kind = P4kReducedCells.field(row.get("projectileParams"), "kind");
    return new P4kItemStats.Ammo(
        P4kReducedWeaponActions.damage(P4kReducedCells.value(kind.get("value")).get("damage")));
  }

  /**
   * Reads the physical resistance of a damage resistance macro row.
   *
   * @param row the {@code definitions.damageResistanceMacros} row
   * @return the resistance
   */
  @NotNull
  private static P4kItemStats.Resistance resistance(@NotNull JsonNode row) {
    JsonNode physical =
        P4kReducedCells.field(P4kReducedCells.value(row.get("damageResistance")), "physical");
    return new P4kItemStats.Resistance(P4kReducedCells.number(physical.get("multiplier")));
  }

  /**
   * Reads a quantum drive row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.QuantumDrive quantumDrive(@NotNull JsonNode row) {
    return new P4kItemStats.QuantumDrive(
        P4kReducedCells.number(P4kReducedCells.field(row, "standard").get("driveSpeed")),
        P4kReducedCells.number(row.get("fuelRequirement")));
  }

  /**
   * Reads a clothing row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.Clothing clothing(@NotNull JsonNode row) {
    JsonNode temperature = P4kReducedCells.field(row, "temperatureResistance");
    JsonNode radiation = P4kReducedCells.field(row, "radiationResistance");
    return new P4kItemStats.Clothing(
        P4kReducedCells.number(temperature.get("minResistance")),
        P4kReducedCells.number(temperature.get("maxResistance")),
        P4kReducedCells.number(radiation.get("maximumRadiationCapacity")),
        P4kReducedCells.number(radiation.get("radiationDissipationRate")));
  }

  /**
   * Reads a radar row.
   *
   * @param row the row
   * @return the block
   */
  @NotNull
  private static P4kItemStats.Radar radar(@NotNull JsonNode row) {
    JsonNode aimAssist = P4kReducedCells.field(row, "aimAssist");
    return new P4kItemStats.Radar(
        P4kReducedCells.number(aimAssist.get("distanceMinAssignment")),
        P4kReducedCells.number(aimAssist.get("distanceMaxAssignment")));
  }

  /**
   * Reads an attachable modifier row up to its first salvage modifier.
   *
   * @param row the row
   * @return the modifier
   */
  @NotNull
  private static Modifier modifier(@NotNull JsonNode row) {
    return modifier(P4kReducedCells.list(row.get("modifiers")), false);
  }

  /**
   * Reads attachable effects in slot order up to the first salvage modifier, an item-port
   * traversal's effects in its place.
   *
   * @param effects the effects, each a tagged union of {@code type} and {@code value}
   * @param hidden whether an effect read before them may hold a weapon modifier the catalogue does
   *     not state
   * @return the modifier the effects hold
   */
  @NotNull
  private static Modifier modifier(@NotNull List<JsonNode> effects, boolean hidden) {
    boolean mayHide = hidden;
    for (JsonNode effect : effects) {
      String type = P4kReducedCells.text(effect.get(TYPE));
      JsonNode value = P4kReducedCells.value(effect.get(VALUE));
      if (AUTHORED.equals(type)) {
        mayHide = mayHide || mayHoldWeaponModifier(value);
      } else if (TRAVERSAL.equals(type)) {
        Modifier inner = modifier(P4kReducedCells.list(value.get("modifiers")), mayHide);
        if (inner.salvage() != null) {
          return inner;
        }
        mayHide = inner.hidden();
      } else if (WEAPON.equals(type)) {
        P4kItemStats.Salvage salvage = salvage(value);
        if (salvage != null) {
          return new Modifier(salvage, mayHide);
        }
      }
    }
    return new Modifier(null, mayHide);
  }

  /**
   * Whether an authored effect may hold a weapon modifier: when it names no source type, or one of
   * {@link #WEAPON_MODIFIER_SOURCES}.
   *
   * @param authored the authored effect's value
   * @return {@code true} when the effect may hold a weapon modifier
   */
  private static boolean mayHoldWeaponModifier(@NotNull JsonNode authored) {
    String source = P4kReducedCells.text(authored.get("sourceType"));
    return source == null || WEAPON_MODIFIER_SOURCES.contains(source);
  }

  /**
   * Reads the salvage modifier of a weapon effect.
   *
   * @param weapon the effect's value
   * @return the salvage modifier, or {@code null} when the effect holds none
   */
  @Nullable
  private static P4kItemStats.Salvage salvage(@NotNull JsonNode weapon) {
    JsonNode stats =
        P4kReducedCells.field(P4kReducedCells.field(weapon, "weaponModifier"), "weaponStats");
    JsonNode salvage = P4kReducedCells.field(stats, "salvageModifier");
    if (!salvage.isObject()) {
      return null;
    }
    return new P4kItemStats.Salvage(
        P4kReducedCells.number(salvage.get("radiusMultiplier")),
        P4kReducedCells.number(salvage.get("salvageSpeedMultiplier")),
        P4kReducedCells.number(salvage.get("extractionEfficiency")));
  }

  /**
   * Reads the amount of the first generation flow of one resource.
   *
   * @param row the resource component row
   * @param resource the resource
   * @return the amount per second, or {@code null} when the first such flow states none or there is
   *     none
   */
  @Nullable
  private static Double generated(@NotNull JsonNode row, @NotNull String resource) {
    return amount(P4kReducedCells.value(P4kReducedFlowFacts.generated(row, resource)));
  }

  /**
   * Reads the amount of a resource unit union: its first field besides the type tags.
   *
   * @param unit the union
   * @return the amount, or {@code null}
   */
  @Nullable
  private static Double amount(@NotNull JsonNode unit) {
    for (Map.Entry<String, JsonNode> field : unit.properties()) {
      if (!"sourceType".equals(field.getKey()) && !"kind".equals(field.getKey())) {
        return P4kReducedCells.number(field.getValue());
      }
    }
    return null;
  }

  /**
   * Whether stats carry nothing at all.
   *
   * @param stats the stats
   * @return {@code true} when every block is {@code null}, no gap is named and every row can be
   *     read
   */
  private static boolean isEmpty(@NotNull P4kItemStats stats) {
    return stats.health() == null
        && stats.weapon() == null
        && stats.shield() == null
        && stats.quantumDrive() == null
        && stats.powerPlant() == null
        && stats.cooler() == null
        && stats.armor() == null
        && stats.clothing() == null
        && stats.radar() == null
        && stats.tractorBeam() == null
        && stats.weaponModifier() == null
        && stats.gaps() == null
        && stats.unreadable().isEmpty();
  }
}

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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A blueprint of the catalogue, with the fields the import writes or matches on.
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path (REQ-P4K-085)
 * @param key the blueprint key, e.g. {@code BP_CRAFT_cds_armor_heavy_arms_01_01_01}
 * @param name the localised name, almost always a placeholder; a blueprint is named through its
 *     produced item
 * @param categoryGuid the GUID of the {@code blueprintCategories} entry
 * @param producedItemGuid the GUID of the item the blueprint produces
 * @param craftTimeSeconds the craft time of the first tier in seconds
 * @param ingredients the cost lines of the first tier, flattened, or why the catalogue does not
 *     tell all of them
 * @param tiers every tier in stored order; {@code null} when the file has none
 * @param defaultAvailable whether a player has the blueprint by default
 * @param dismantle the dismantle process and the tier the produced item returns
 */
public record P4kBlueprintDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable String key,
    @Nullable P4kLocalisedText name,
    @NotNull P4kSourced<String> categoryGuid,
    @NotNull P4kSourced<String> producedItemGuid,
    @NotNull P4kSourced<Integer> craftTimeSeconds,
    @NotNull P4kSourced<List<Ingredient>> ingredients,
    @Nullable List<Tier> tiers,
    @NotNull P4kSourced<Boolean> defaultAvailable,
    @NotNull P4kSourced<Dismantle> dismantle)
    implements P4kRecord {

  /**
   * One flattened cost line of the first tier, bound to the commodity join (REQ-P4K-026).
   *
   * @param resourceGuid the {@code ResourceType} of a resource line, joined to a commodity's {@code
   *     subtypeGuid}; {@code null} on an item line
   */
  public record Ingredient(@Nullable String resourceGuid) {}

  /**
   * One {@code CraftingBlueprintTier}.
   *
   * @param craftTimeSeconds the tier's craft time in whole seconds
   * @param mandatory the mandatory cost, or {@code null}
   * @param optional the optional costs in stored order, or {@code null}
   * @param origin the strictest origin of every sourced cell of the tier (REQ-P4K-085)
   * @param unread the costs of the tier the catalogue names but does not give
   */
  public record Tier(
      @NotNull P4kSourced<Integer> craftTimeSeconds,
      @Nullable CostLine mandatory,
      @Nullable List<CostLine> optional,
      @NotNull P4kValueOrigin origin,
      @JsonIgnore @NotNull Set<String> unread)
      implements P4kPartlyRead {

    /** Takes the unread values as they are; a part read from a correction has none. */
    public Tier {
      unread = Set.copyOf(Objects.requireNonNullElse(unread, Set.of()));
    }

    /**
     * Whether the tier gives every cost it names with every value of it (REQ-P4K-003).
     *
     * @return {@code false} when a cost or one of its values is unread
     */
    public boolean whole() {
      return unread.isEmpty()
          && (mandatory == null || mandatory.whole())
          && P4kBlueprintDto.whole(optional, CostLine::whole);
    }

    /**
     * Whether the tier gives a recipe: it is whole and has a mandatory cost.
     *
     * @return {@code true} when the import can store its costs
     */
    public boolean givesRecipe() {
      return mandatory != null && whole();
    }
  }

  /**
   * One cost line of a tier: a selection, a resource line or an item line.
   *
   * @param kind {@code select}, {@code resource} or {@code item}; a tier with another one gives no
   *     recipe
   * @param count {@code select}: how many options the player chooses
   * @param slot {@code select}: the selection's debug name, e.g. {@code CASING}
   * @param options {@code select}: the options in stored order
   * @param resourceGuid {@code resource}: the {@code ResourceType} GUID
   * @param itemGuid {@code item}: the entity GUID
   * @param quantityScu {@code resource}: the quantity in SCU before the multiplier
   * @param quantityUnits {@code item}: the number of units before the multiplier
   * @param minQuality {@code resource} and {@code item}: the minimum quality
   * @param quantityMultiplier the factor the Basetool applies to the quantity, or {@code null}
   * @param modifiers the stat modifiers of the line
   * @param position the line's position in its tier, or {@code null} when the catalogue states none
   * @param unread the values of the line the catalogue cannot read
   */
  public record CostLine(
      @Nullable String kind,
      @Nullable Integer count,
      @Nullable String slot,
      @Nullable List<CostLine> options,
      @Nullable String resourceGuid,
      @Nullable String itemGuid,
      @Nullable Double quantityScu,
      @Nullable Integer quantityUnits,
      @Nullable Integer minQuality,
      @Nullable Double quantityMultiplier,
      @Nullable List<Modifier> modifiers,
      @Nullable Position position,
      @JsonIgnore @NotNull Set<String> unread)
      implements P4kPartlyRead {

    /** The {@code kind} of a selection. */
    public static final String SELECT = "select";

    /** The {@code kind} of a resource line. */
    public static final String RESOURCE = "resource";

    /** The {@code kind} of an item line. */
    public static final String ITEM = "item";

    /** The length of the column that stores a slot. */
    private static final int SLOT_LENGTH = 255;

    /** Takes the unread values as they are; a part read from a correction has none. */
    public CostLine {
      unread = Set.copyOf(Objects.requireNonNullElse(unread, Set.of()));
    }

    /**
     * Whether the Basetool knows what the line is.
     *
     * @return {@code false} without a kind and for one it does not know
     */
    public boolean isKindKnown() {
      return SELECT.equals(kind) || RESOURCE.equals(kind) || ITEM.equals(kind);
    }

    /**
     * Returns what a craft takes of a resource.
     *
     * @return the quantity in SCU with its multiplier, or {@code null} without one and for one
     *     beyond the range of its column
     */
    @Nullable
    public Double craftScu() {
      return quantityScu == null ? null : P4kQuantities.product(quantityScu, multiplier());
    }

    /**
     * Returns how many units a craft takes of an item.
     *
     * @return the units with their multiplier, or {@code null} without any and for a number beyond
     *     the range of its column
     */
    @Nullable
    public Integer craftUnits() {
      return quantityUnits == null ? null : P4kQuantities.units(quantityUnits, multiplier());
    }

    private double multiplier() {
      return quantityMultiplier == null ? 1.0d : quantityMultiplier;
    }

    /**
     * Whether the line and those below it are all there, each has a known kind and each resource
     * and item line the GUID of what it costs, and a column can hold each value.
     *
     * @return {@code false} when a value of one of them is unread or a kind is unknown
     */
    private boolean whole() {
      boolean named =
          switch (kind) {
            case RESOURCE -> P4kGuids.parse(resourceGuid) != null;
            case ITEM -> P4kGuids.parse(itemGuid) != null;
            case null, default -> isKindKnown();
          };
      boolean fits =
          (slot == null || slot.length() <= SLOT_LENGTH)
              && (quantityScu == null || craftScu() != null)
              && (quantityUnits == null || craftUnits() != null)
              && (position == null || position.isPlace());
      return named
          && fits
          && unread.isEmpty()
          && P4kBlueprintDto.whole(options, CostLine::whole)
          && P4kBlueprintDto.whole(modifiers, Modifier::whole);
    }
  }

  /**
   * The position of a cost line in its tier: the tier, the root cost and the option indices from
   * there down, all zero-based indices of the original source arrays.
   *
   * @param tierIndex the original tier index
   * @param root the root cost's kind as written, {@code mandatory} or an optional cost
   * @param rootIndex the index of an optional root cost, {@code null} for the mandatory cost
   * @param options the option indices from the root down
   */
  public record Position(
      @Nullable Integer tierIndex,
      @Nullable String root,
      @Nullable Integer rootIndex,
      @Nullable List<Integer> options) {

    /** The {@code root} of the mandatory cost. */
    public static final String MANDATORY = "mandatory";

    /** The {@code root} of an optional cost. */
    public static final String OPTIONAL = "optional";

    /**
     * Whether the Basetool knows the kind of the root cost.
     *
     * @return {@code false} for a kind it does not know
     */
    public boolean isRootKnown() {
      return root == null || MANDATORY.equals(root) || OPTIONAL.equals(root);
    }

    private boolean isPlace() {
      return isRootKnown()
          && isIndex(tierIndex)
          && isIndex(rootIndex)
          && (options == null || options.stream().allMatch(Position::isIndex));
    }

    private static boolean isIndex(@Nullable Integer index) {
      return index == null || index >= 0;
    }
  }

  /**
   * One stat modifier of a cost line.
   *
   * @param propertyGuid the {@code gameplayProperties} GUID of the stat
   * @param ranges the value ranges, linear in the quality between their ends
   * @param unread the values of the modifier the catalogue cannot read
   */
  public record Modifier(
      @Nullable String propertyGuid,
      @Nullable List<Range> ranges,
      @JsonIgnore @NotNull Set<String> unread)
      implements P4kPartlyRead {

    /** Takes the unread values as they are; a part read from a correction has none. */
    public Modifier {
      unread = Set.copyOf(Objects.requireNonNullElse(unread, Set.of()));
    }

    private boolean whole() {
      return unread.isEmpty() && P4kBlueprintDto.whole(ranges, Range::whole);
    }
  }

  /**
   * One value range of a modifier.
   *
   * @param kind {@code multiplier} or {@code additive}; a tier with another one gives no recipe
   * @param startQuality the quality the range starts at
   * @param endQuality the quality the range ends at
   * @param atStart the value at the start quality
   * @param atEnd the value at the end quality
   * @param unread the values of the range the catalogue cannot read
   */
  public record Range(
      @Nullable String kind,
      @Nullable Double startQuality,
      @Nullable Double endQuality,
      @Nullable Double atStart,
      @Nullable Double atEnd,
      @JsonIgnore @NotNull Set<String> unread)
      implements P4kPartlyRead {

    /** The {@code kind} of a range whose values multiply the stat. */
    public static final String MULTIPLIER = "multiplier";

    /** The {@code kind} of a range whose values add to the stat. */
    public static final String ADDITIVE = "additive";

    /** Takes the unread values as they are; a part read from a correction has none. */
    public Range {
      unread = Set.copyOf(Objects.requireNonNullElse(unread, Set.of()));
    }

    /**
     * Whether the Basetool knows what the values of the range do.
     *
     * @return {@code false} for a kind it does not know
     */
    public boolean isKindKnown() {
      return kind == null || MULTIPLIER.equals(kind) || ADDITIVE.equals(kind);
    }

    private boolean whole() {
      return unread.isEmpty() && isKindKnown();
    }
  }

  /**
   * The dismantle link of a blueprint.
   *
   * @param processGuid the {@code dismantleProcesses} GUID
   * @param tierIndex the index into {@code tiers} of the tier the produced item returns
   */
  public record Dismantle(@Nullable String processGuid, @Nullable Integer tierIndex) {}

  /**
   * Whether every entry of a list is there and whole.
   *
   * @param parts the entries, an unread one {@code null}
   * @param whole tells whether an entry is whole
   * @param <T> the entry type
   * @return {@code true} for a list the catalogue leaves out as well
   */
  private static <T> boolean whole(@Nullable List<T> parts, @NotNull Predicate<T> whole) {
    return parts == null || parts.stream().allMatch(part -> part != null && whole.test(part));
  }
}

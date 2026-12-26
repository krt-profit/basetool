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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto.CostLine;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto.Range;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingReferences;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDismantleProcessDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameplayPropertyDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kQuantities;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.kernel.Quality;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the recipe and the dismantle returns of one P4K blueprint from its cost tree (REQ-P4K-027,
 * contract "Tiers" and "Dismantle returns"). The first tier is the recipe. The mandatory cost's
 * root selection decides how many of its options a craft fills and its own modifiers are the
 * recipe-wide modifiers; each option becomes a requirement group, a selection of resource and item
 * lines a group of those lines, and the lines of nested selections join the group they sit in.
 * Every optional cost becomes an optional group. Quantities carry the {@code quantityMultiplier};
 * minimum qualities are clamped (REQ-DATA-023).
 */
final class P4kBlueprintRecipeReader {

  /** The {@code field_name} of an unknown cost-line kind in the change report. */
  static final String COST_KIND_FIELD = "costLine.kind";

  /** The {@code field_name} of an unknown modifier-range kind in the change report. */
  static final String RANGE_KIND_FIELD = "modifier.range.kind";

  /** The {@code field_name} of an unknown cost-position root in the change report. */
  static final String POSITION_ROOT_FIELD = "costLine.position.root";

  /** The prefix of a gameplay property's class name the stat key leaves out. */
  private static final String PROPERTY_PREFIX = "GPP_";

  /** The blueprint read. */
  @NotNull private final P4kBlueprintDto blueprint;

  /** The crafting records the cost tree refers to. */
  @NotNull private final P4kCraftingReferences crafting;

  /** Resolves the lines' resources and items. */
  @NotNull private final P4kRecipeLinks links;

  /** The run, for the unknown values. */
  @NotNull private final P4kImportContext context;

  /** The recipe or its gap, {@code null} until it is read. */
  @Nullable private P4kSourced<P4kBlueprintRecipe> recipe;

  /**
   * Creates the reader of one blueprint.
   *
   * @param blueprint the blueprint
   * @param crafting the crafting records
   * @param links resolves the lines' resources and items
   * @param context the run
   */
  P4kBlueprintRecipeReader(
      @NotNull P4kBlueprintDto blueprint,
      @NotNull P4kCraftingReferences crafting,
      @NotNull P4kRecipeLinks links,
      @NotNull P4kImportContext context) {
    this.blueprint = blueprint;
    this.crafting = crafting;
    this.links = links;
    this.context = context;
  }

  /**
   * Returns the recipe of the first tier; it is read once, so its unknown values are reported once.
   *
   * @return the recipe with the strictest origin of the tier's cells (REQ-P4K-085); {@link
   *     P4kGap#UNREADABLE} when the catalogue does not give every cost of the tier or a stat one of
   *     them changes (REQ-P4K-003), {@link P4kGap#UNKNOWN} without a tier with a mandatory cost
   */
  @NotNull
  P4kSourced<P4kBlueprintRecipe> recipe() {
    if (recipe == null) {
      recipe = readRecipe();
    }
    return recipe;
  }

  /**
   * Reads the recipe of the first tier.
   *
   * @return the recipe as {@link #recipe} returns it
   */
  @NotNull
  private P4kSourced<P4kBlueprintRecipe> readRecipe() {
    P4kBlueprintDto.Tier tier = tier(0);
    reportUnknown(tier);
    if (tier == null || !tier.givesRecipe()) {
      return P4kSourced.missing(gap(tier));
    }
    if (!givesEveryStat(tier.mandatory())
        || (tier.optional() != null && !tier.optional().stream().allMatch(this::givesEveryStat))) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    CostLine root = Objects.requireNonNull(tier.mandatory());
    List<P4kBlueprintRecipe.Group> groups = new ArrayList<>();
    List<P4kBlueprintRecipe.Modifier> recipeModifiers = List.of();
    Integer requiredGroupCount = null;
    if (CostLine.SELECT.equals(root.kind())) {
      List<CostLine> options = options(root);
      if (root.count() != null && root.count() < options.size()) {
        requiredGroupCount = root.count();
      }
      if (root.modifiers() != null) {
        recipeModifiers = modifiersOf(root);
      }
      options.forEach(option -> addGroup(groups, option, false));
    } else {
      addGroup(groups, root, false);
    }
    if (tier.optional() != null) {
      tier.optional().stream()
          .filter(Objects::nonNull)
          .forEach(line -> addGroup(groups, line, true));
    }
    return new P4kSourced<>(
        new P4kBlueprintRecipe(requiredGroupCount, recipeModifiers, groups), tier.origin());
  }

  /**
   * Reads the dismantle returns: the resource lines of the tier the dismantle names, each the
   * process's {@code efficiency} share of its stored quantity, without the excluded resources; a
   * selection is not resolved and the multiplier not applied (contract "Dismantle returns").
   *
   * @return the returns with the strictest origin of the dismantle link, the process's efficiency,
   *     the cells of the named tier and the excluded resources (REQ-P4K-085); {@link
   *     P4kGap#UNREADABLE} when one of them cannot be read or a return is beyond the range of its
   *     column (REQ-P4K-003), the gap of the efficiency without one and {@link P4kGap#UNKNOWN}
   *     without the named tier or its mandatory cost
   */
  @NotNull
  P4kSourced<List<P4kBlueprintRecipe.Return>> returns() {
    P4kSourced<Double> share = dismantleValue(P4kDismantleProcessDto::efficiency);
    Double efficiency = share.value();
    if (efficiency == null) {
      return P4kSourced.missing(Objects.requireNonNullElse(share.gap(), P4kGap.UNKNOWN));
    }
    P4kBlueprintDto.Dismantle link = blueprint.dismantle().value();
    Integer tierIndex = link == null ? null : link.tierIndex();
    P4kBlueprintDto.Tier tier = tierIndex == null ? null : tier(tierIndex);
    if (tierIndex != null && tierIndex > 0) {
      reportUnknown(tier);
    }
    if (tier == null || !tier.givesRecipe()) {
      return P4kSourced.missing(gap(tier));
    }
    P4kSourced<Set<UUID>> exclusion = crafting.dismantleExcludedResources();
    if (exclusion.keepsStored()) {
      return P4kSourced.missing(Objects.requireNonNull(exclusion.gap()));
    }
    Set<UUID> excluded = Objects.requireNonNullElse(exclusion.value(), Set.of());
    List<CostLine> leaves = new ArrayList<>();
    collectLeaves(Objects.requireNonNull(tier.mandatory()), leaves);
    List<P4kBlueprintRecipe.Return> returns = new ArrayList<>();
    for (CostLine leaf : leaves) {
      UUID resource = P4kGuids.parse(leaf.resourceGuid());
      if (!CostLine.RESOURCE.equals(leaf.kind())
          || resource == null
          || leaf.quantityScu() == null
          || excluded.contains(resource)) {
        continue;
      }
      Double quantity = P4kQuantities.product(leaf.quantityScu(), efficiency);
      if (quantity == null) {
        return P4kSourced.missing(P4kGap.UNREADABLE);
      }
      Material material = links.material(resource);
      returns.add(
          new P4kBlueprintRecipe.Return(
              resource,
              material,
              material != null ? context.getRows().name(material) : links.resourceName(resource),
              quantity));
    }
    return new P4kSourced<>(returns, share.origin().and(tier.origin()).and(exclusion.origin()));
  }

  /**
   * Reads a value of the dismantle process the blueprint names.
   *
   * @param value reads the process's value
   * @param <T> the value type
   * @return the value with the stricter origin of the link and of the value; a link the catalogue
   *     does not give yields its gap, one naming no process {@link P4kGap#UNKNOWN} and one naming a
   *     process the catalogue does not list {@link P4kGap#UNREADABLE}
   */
  @NotNull
  <T> P4kSourced<T> dismantleValue(@NotNull Function<P4kDismantleProcessDto, P4kSourced<T>> value) {
    P4kSourced<P4kBlueprintDto.Dismantle> link = blueprint.dismantle();
    P4kDismantleProcessDto process = process();
    if (process != null) {
      return value.apply(process).and(link.origin());
    }
    if (link.value() != null && link.value().processGuid() != null) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    return P4kSourced.missing(Objects.requireNonNullElse(link.gap(), P4kGap.UNKNOWN));
  }

  /**
   * Returns the dismantle process the blueprint names.
   *
   * @return the process, or {@code null}
   */
  @Nullable
  private P4kDismantleProcessDto process() {
    P4kBlueprintDto.Dismantle link = blueprint.dismantle().value();
    UUID guid = link == null ? null : P4kGuids.parse(link.processGuid());
    return guid == null ? null : crafting.dismantleProcesses().get(guid);
  }

  /**
   * Tells why a tier gives no recipe.
   *
   * @param tier the tier, or {@code null}
   * @return {@link P4kGap#UNREADABLE} when the catalogue names a cost it does not give or one the
   *     Basetool does not know, {@link P4kGap#UNKNOWN} without the tier or its mandatory cost
   */
  @NotNull
  private static P4kGap gap(P4kBlueprintDto.@Nullable Tier tier) {
    return tier == null || tier.whole() ? P4kGap.UNKNOWN : P4kGap.UNREADABLE;
  }

  /**
   * Returns one tier.
   *
   * @param index the tier's index
   * @return the tier, or {@code null} when the blueprint has none at the index
   */
  @Nullable
  private P4kBlueprintDto.Tier tier(int index) {
    List<P4kBlueprintDto.Tier> tiers = blueprint.tiers();
    return tiers == null || index < 0 || index >= tiers.size() ? null : tiers.get(index);
  }

  /**
   * Whether the catalogue names every stat the modifiers of a cost line and of its options change.
   *
   * @param line the cost line, or {@code null}
   * @return {@code false} for a stat that is not listed and one without a readable name
   */
  private boolean givesEveryStat(@Nullable CostLine line) {
    if (line == null) {
      return true;
    }
    return modifiers(line)
            .map(modifier -> P4kGuids.parse(modifier.propertyGuid()))
            .filter(Objects::nonNull)
            .map(crafting.gameplayProperties()::get)
            .allMatch(stat ->
                stat != null
                    && stat.className() != null
                    && !P4kLocalisedText.isUnreadable(stat.name()))
        && options(line).stream().allMatch(this::givesEveryStat);
  }

  @NotNull
  private static Stream<P4kBlueprintDto.Modifier> modifiers(@NotNull CostLine line) {
    return Stream.ofNullable(line.modifiers()).flatMap(List::stream).filter(Objects::nonNull);
  }

  /**
   * Adds the group of one option of the root selection, or of one optional cost.
   *
   * @param groups the groups so far
   * @param line the cost line
   * @param optional whether the line is an optional cost
   */
  private void addGroup(
      @NotNull List<P4kBlueprintRecipe.Group> groups, @NotNull CostLine line, boolean optional) {
    List<CostLine> modifierHolders = new ArrayList<>();
    List<CostLine> leaves = new ArrayList<>();
    collect(line, modifierHolders, leaves);
    boolean select = CostLine.SELECT.equals(line.kind());
    groups.add(
        new P4kBlueprintRecipe.Group(
            select ? line.slot() : null,
            optional,
            select ? line.count() : Integer.valueOf(1),
            modifierHolders.stream().flatMap(h -> modifiersOf(h).stream()).toList(),
            leaves.stream().map(this::line).filter(Objects::nonNull).toList(),
            position(line)));
  }

  /**
   * Collects, depth first in stored order, the lines carrying modifiers and the resource and item
   * lines under a cost line.
   *
   * @param line the cost line
   * @param modifierHolders receives every line with modifiers
   * @param leaves receives every resource and item line
   */
  private void collect(
      @NotNull CostLine line,
      @NotNull List<CostLine> modifierHolders,
      @NotNull List<CostLine> leaves) {
    if (line.modifiers() != null && !line.modifiers().isEmpty()) {
      modifierHolders.add(line);
    }
    if (CostLine.SELECT.equals(line.kind())) {
      options(line).forEach(option -> collect(option, modifierHolders, leaves));
    } else {
      leaves.add(line);
    }
  }

  /**
   * Collects the resource and item lines under a cost line, depth first.
   *
   * @param line the cost line
   * @param leaves receives every resource and item line
   */
  private static void collectLeaves(@NotNull CostLine line, @NotNull List<CostLine> leaves) {
    if (CostLine.SELECT.equals(line.kind())) {
      options(line).forEach(option -> collectLeaves(option, leaves));
    } else {
      leaves.add(line);
    }
  }

  /**
   * Reports what the Basetool does not know about the costs of a tier, which therefore gives no
   * recipe (REQ-P4K-003).
   *
   * @param tier the tier, or {@code null}
   */
  private void reportUnknown(P4kBlueprintDto.@Nullable Tier tier) {
    if (tier == null) {
      return;
    }
    Set<UnknownWord> words = new LinkedHashSet<>();
    collectUnknown(tier.mandatory(), words);
    if (tier.optional() != null) {
      tier.optional().forEach(line -> collectUnknown(line, words));
    }
    words.forEach(word ->
        context.getReport().unknownValue(P4kKind.BLUEPRINT, blueprint, word.field(), word.value()));
  }

  private static void collectUnknown(@Nullable CostLine line, @NotNull Set<UnknownWord> words) {
    if (line == null) {
      return;
    }
    if (line.kind() != null && !line.isKindKnown()) {
      words.add(new UnknownWord(COST_KIND_FIELD, line.kind()));
    }
    P4kBlueprintDto.Position position = line.position();
    if (position != null && position.root() != null && !position.isRootKnown()) {
      words.add(new UnknownWord(POSITION_ROOT_FIELD, position.root()));
    }
    modifiers(line)
        .map(P4kBlueprintDto.Modifier::ranges)
        .filter(Objects::nonNull)
        .flatMap(List::stream)
        .filter(range -> range != null && !range.isKindKnown())
        .forEach(
            range -> words.add(new UnknownWord(RANGE_KIND_FIELD, String.valueOf(range.kind()))));
    options(line).forEach(option -> collectUnknown(option, words));
  }

  /**
   * A word of a closed set the Basetool does not know.
   *
   * @param field the {@code field_name} in the change report
   * @param value the word
   */
  private record UnknownWord(@NotNull String field, @NotNull String value) {}

  /**
   * Returns the options of a selection.
   *
   * @param line the selection
   * @return its options, without {@code null} entries
   */
  @NotNull
  private static List<CostLine> options(@NotNull CostLine line) {
    return line.options() == null
        ? List.of()
        : line.options().stream().filter(Objects::nonNull).toList();
  }

  /**
   * Builds one cost line.
   *
   * @param leaf a resource or item line
   * @return the line, or {@code null} when it names no resource or item
   */
  @Nullable
  private P4kBlueprintRecipe.Line line(@NotNull CostLine leaf) {
    Integer minQuality = Quality.clampImported(leaf.minQuality(), "blueprint cost minQuality");
    if (CostLine.RESOURCE.equals(leaf.kind())) {
      UUID resource = P4kGuids.parse(leaf.resourceGuid());
      if (resource == null) {
        return null;
      }
      Material material = links.material(resource);
      return new P4kBlueprintRecipe.Line(
          BlueprintIngredientKind.RESOURCE,
          resource,
          null,
          material,
          null,
          material != null ? context.getRows().name(material) : links.resourceName(resource),
          leaf.craftScu(),
          null,
          minQuality);
    }
    UUID itemGuid = P4kGuids.parse(leaf.itemGuid());
    if (itemGuid == null) {
      return null;
    }
    GameItem item = links.item(itemGuid);
    return new P4kBlueprintRecipe.Line(
        BlueprintIngredientKind.ITEM,
        null,
        itemGuid,
        null,
        item,
        item == null ? null : context.getRows().name(item),
        null,
        leaf.craftUnits(),
        minQuality);
  }

  /**
   * Builds the modifiers of a cost line.
   *
   * @param line the cost line
   * @return its modifiers
   */
  @NotNull
  private List<P4kBlueprintRecipe.Modifier> modifiersOf(@NotNull CostLine line) {
    BlueprintRecipePosition position = position(line);
    List<P4kBlueprintRecipe.Modifier> modifiers = new ArrayList<>();
    for (P4kBlueprintDto.Modifier modifier : Objects.requireNonNull(line.modifiers())) {
      if (modifier != null) {
        modifiers.add(modifier(modifier, position));
      }
    }
    return modifiers;
  }

  /**
   * Reads the position of a cost line; one the catalogue states incompletely reads as none.
   *
   * @param line the cost line
   * @return the position, or {@code null}
   */
  @Nullable
  private BlueprintRecipePosition position(@NotNull CostLine line) {
    P4kBlueprintDto.Position position = line.position();
    if (position == null
        || position.tierIndex() == null
        || position.root() == null
        || position.options() == null
        || position.options().contains(null)) {
      return null;
    }
    BlueprintCostRoot root =
        P4kBlueprintDto.Position.OPTIONAL.equals(position.root())
            ? BlueprintCostRoot.OPTIONAL
            : BlueprintCostRoot.MANDATORY;
    if ((root == BlueprintCostRoot.OPTIONAL) != (position.rootIndex() != null)) {
      return null;
    }
    return new BlueprintRecipePosition(
        position.tierIndex(),
        root,
        root == BlueprintCostRoot.OPTIONAL ? position.rootIndex() : null,
        position.options());
  }

  /**
   * Builds one modifier: a single range is its band, several are its segments.
   *
   * @param modifier the catalogue modifier
   * @param position the position of the cost that carries it, or {@code null}
   * @return the modifier
   */
  @NotNull
  private P4kBlueprintRecipe.Modifier modifier(
      @NotNull P4kBlueprintDto.Modifier modifier, @Nullable BlueprintRecipePosition position) {
    UUID propertyGuid = P4kGuids.parse(modifier.propertyGuid());
    P4kGameplayPropertyDto property =
        propertyGuid == null ? null : crafting.gameplayProperties().get(propertyGuid);
    List<Range> ranges =
        modifier.ranges() == null
            ? List.of()
            : modifier.ranges().stream().filter(Objects::nonNull).toList();
    Range first = ranges.isEmpty() ? null : ranges.getFirst();
    Range last = ranges.isEmpty() ? null : ranges.getLast();
    List<P4kBlueprintRecipe.Segment> segments =
        ranges.size() < 2
            ? List.of()
            : ranges.stream()
                .map(r ->
                    new P4kBlueprintRecipe.Segment(
                        quality(r.startQuality()), quality(r.endQuality()), r.atStart(), r.atEnd()))
                .toList();
    return new P4kBlueprintRecipe.Modifier(
        propertyGuid,
        property == null ? null : propertyKey(property.className()),
        property == null ? null : P4kLocalisedText.enOf(property.name()),
        first == null || first.kind() == null ? null : valueKind(first.kind()),
        first == null ? null : quality(first.startQuality()),
        last == null ? null : quality(last.endQuality()),
        first == null ? null : first.atStart(),
        last == null ? null : last.atEnd(),
        segments,
        position);
  }

  @NotNull
  private static BlueprintModifierValueKind valueKind(@NotNull String known) {
    return Range.ADDITIVE.equals(known)
        ? BlueprintModifierValueKind.ADDITIVE
        : BlueprintModifierValueKind.MULTIPLIER;
  }

  /**
   * Resolves the stat key of a gameplay property: the {@link BlueprintStatProperty} of the
   * contract's table, else the SC Wiki form derived from the class name.
   *
   * @param className e.g. {@code GPP_Weapon_Damage}
   * @return e.g. {@code weapon_damage}, or {@code null} without a class name
   */
  @Nullable
  static String propertyKey(@Nullable String className) {
    if (className == null || className.isBlank()) {
      return null;
    }
    BlueprintStatProperty mapped = BlueprintStatProperty.fromClassName(className).orElse(null);
    if (mapped != null) {
      return mapped.getPropertyKey();
    }
    String key =
        className.regionMatches(true, 0, PROPERTY_PREFIX, 0, PROPERTY_PREFIX.length())
            ? className.substring(PROPERTY_PREFIX.length())
            : className;
    return key.toLowerCase(Locale.ROOT);
  }

  /**
   * Clamps a modifier quality.
   *
   * @param quality the catalogue's quality
   * @return the clamped quality, or {@code null}
   */
  @Nullable
  private static Double quality(@Nullable Double quality) {
    return Quality.clampImported(quality, "blueprint modifier quality");
  }
}

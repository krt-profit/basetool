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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Decides for the items of one catalogue whether a run may create them (REQ-P4K-009), from the
 * facts the catalogue states elsewhere.
 *
 * @param obtainable the GUIDs of the items a shop sells or a blueprint produces
 * @param fittingModules the GUIDs of the modules a player ship takes ({@link P4kFittingModules})
 * @param everyLoadoutStated whether the catalogue lists every loadout, so a module that is not
 *     among them fits no player ship
 */
record P4kItemSeeding(
    @NotNull @Unmodifiable Set<UUID> obtainable,
    @NotNull @Unmodifiable Set<UUID> fittingModules,
    boolean everyLoadoutStated) {

  /**
   * Reads the facts of a catalogue.
   *
   * @param catalogue the catalogue
   * @param loadouts streams the catalogue's loadouts
   * @return the decisions
   */
  static @NotNull P4kItemSeeding of(
      @NotNull P4kCatalogue catalogue, @NotNull P4kLoadoutReconciler.LoadoutStream loadouts) {
    return new P4kItemSeeding(
        obtainable(catalogue),
        P4kFittingModules.of(catalogue, loadouts),
        catalogue.head().isComplete(P4kCatalogue.LOADOUTS));
  }

  /**
   * Decides for one item.
   *
   * @param item the item
   * @return the seeding rule that holds for it
   */
  @NotNull
  P4kSeeding rule(@NotNull P4kItemDto item) {
    UUID guid = item.parsedGuid();
    if (guid != null && fittingModules.contains(guid)) {
      return P4kSeeding.CREATE;
    }
    return P4kSeeding.forItem(
        P4kClosedSet.parse(P4kItemPlayability.class, item.playability()),
        guid != null && obtainable.contains(guid));
  }

  /**
   * Tells whether a row an earlier run created for an item stays without a review (REQ-P4K-010).
   *
   * @param item the item
   * @return {@code true} when a rule creates it, or when it is a module whose slots the catalogue
   *     may leave out
   */
  boolean keeps(@NotNull P4kItemDto item) {
    return rule(item) == P4kSeeding.CREATE || isUndecidedModule(item);
  }

  /**
   * Tells whether an item an earlier run created is one no rule would create (REQ-P4K-056). A
   * module whose slots the catalogue may leave out is not.
   *
   * @param item the item
   * @return {@code true} when the rule only counts it
   */
  boolean onlyCounted(@NotNull P4kItemDto item) {
    return rule(item) == P4kSeeding.COUNT_ONLY && !isUndecidedModule(item);
  }

  /**
   * Tells whether an item is a module whose slots the catalogue may leave out.
   *
   * @param item the item
   * @return {@code true} for such a module of a catalogue that does not list every loadout
   */
  private boolean isUndecidedModule(@NotNull P4kItemDto item) {
    return !everyLoadoutStated && P4kFittingModules.isOpenModule(item);
  }

  /**
   * Collects the items a player can obtain by the catalogue's own facts: those a shop sells and
   * those a blueprint produces.
   *
   * @param catalogue the catalogue
   * @return their GUIDs
   */
  private static @NotNull Set<UUID> obtainable(@NotNull P4kCatalogue catalogue) {
    Stream<String> sold =
        catalogue.shops().stream()
            .map(P4kShopDto::itemGuids)
            .filter(Objects::nonNull)
            .flatMap(List::stream)
            .map(P4kSourced::value);
    Stream<String> produced =
        catalogue.blueprints().stream()
            .map(P4kBlueprintDto::producedItemGuid)
            .map(P4kSourced::value);
    return Stream.concat(sold, produced)
        .map(P4kGuids::parse)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }
}

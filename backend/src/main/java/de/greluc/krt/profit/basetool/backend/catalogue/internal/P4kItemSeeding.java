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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Decides for the items of one catalogue whether a run may create them (REQ-P4K-009), from the
 * facts the catalogue states elsewhere.
 *
 * @param obtainable the GUIDs of the items a shop sells or a blueprint produces ({@link
 *     P4kObtainableItems})
 * @param fittingModules the GUIDs of the modules a player ship takes ({@link P4kFittingModules})
 * @param everySlotStated whether the catalogue tells every slot of every player ship, so a module
 *     that is not among them fits none
 */
record P4kItemSeeding(
    @NotNull @Unmodifiable Set<UUID> obtainable,
    @NotNull @Unmodifiable Set<UUID> fittingModules,
    boolean everySlotStated) {

  /**
   * Reads the facts of a catalogue.
   *
   * @param obtainable the items a shop sells or a blueprint produces
   * @param catalogue the catalogue
   * @param loadouts streams the catalogue's loadouts
   * @return the decisions
   */
  static @NotNull P4kItemSeeding of(
      @NotNull @Unmodifiable Set<UUID> obtainable,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kLoadoutReconciler.LoadoutStream loadouts) {
    P4kFittingModules.Found modules = P4kFittingModules.of(catalogue, loadouts);
    return new P4kItemSeeding(
        obtainable,
        modules.fitting(),
        modules.everySlotRead() && catalogue.head().isComplete(P4kCatalogue.LOADOUTS));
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
        P4kClosedSet.parse(P4kItemPlayability.class, item.playability().value()),
        guid != null && obtainable.contains(guid));
  }

  /**
   * Tells whether a row an earlier run created for an item stays without a review (REQ-P4K-010).
   *
   * @param item the item
   * @return {@code true} when a rule creates it, or when the catalogue does not tell all the rule
   *     asks for
   */
  boolean keeps(@NotNull P4kItemDto item) {
    return rule(item) == P4kSeeding.CREATE || isUndecided(item);
  }

  /**
   * Tells whether an item an earlier run created is one no rule would create (REQ-P4K-056). One the
   * catalogue does not tell enough of is not.
   *
   * @param item the item
   * @return {@code true} when the rule only counts it
   */
  boolean onlyCounted(@NotNull P4kItemDto item) {
    return rule(item) == P4kSeeding.COUNT_ONLY && !isUndecided(item);
  }

  /**
   * Tells whether the rule for an item rests on something the catalogue does not tell
   * (REQ-P4K-003): its playability, whether it is a module, or the slots of a module.
   *
   * @param item the item
   * @return {@code true} for an item whose stored row outlives the rule
   */
  private boolean isUndecided(@NotNull P4kItemDto item) {
    return !P4kSeeding.isTold(P4kItemPlayability.class, item.playability())
        || P4kFittingModules.mayBeOpenModule(item)
        || (!everySlotStated && P4kFittingModules.isOpenModule(item));
  }
}

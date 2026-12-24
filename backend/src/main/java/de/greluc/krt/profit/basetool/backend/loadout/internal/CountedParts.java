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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedItemValues;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedPartQualities;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Reads the values of the parts a resolved loadout mounts (REQ-LCALC-005). */
@Component
@RequiredArgsConstructor
class CountedParts {

  private final LoadoutItemValuesReader valuesReader;
  private final CraftedItemValues craftedValues;

  /**
   * Reads every mounted part with a number of queries that does not depend on how many there are.
   *
   * @param resolved the resolved loadout
   * @return the parts in game order of their slots, factory parts the catalogue does not know
   *     included
   */
  @NotNull
  @Unmodifiable
  List<CountedPart> of(@NotNull ResolvedLoadout resolved) {
    return ofAll(List.of(resolved), _ -> true).getFirst();
  }

  /**
   * Reads the mounted parts of several loadouts with a number of queries that depends neither on
   * the loadouts nor on their parts.
   *
   * @param resolved the resolved loadouts
   * @param wanted tells the slots whose parts the caller needs
   * @return the wanted parts of each loadout as {@link #of} lists them, in the same order
   */
  @NotNull
  @Unmodifiable
  List<List<CountedPart>> ofAll(
      @NotNull List<ResolvedLoadout> resolved, @NotNull Predicate<ResolvedSlot> wanted) {
    List<List<ResolvedSlot>> slots =
        resolved.stream().map(loadout -> mounted(loadout, wanted)).toList();
    List<ResolvedSlot> mounted = slots.stream().flatMap(List::stream).toList();
    Map<UUID, LoadoutItemValues> values =
        valuesReader.read(
            mounted.stream()
                .map(ResolvedSlot::item)
                .filter(Objects::nonNull)
                .map(LoadoutItem::id)
                .collect(Collectors.toSet()));
    Map<UUID, LoadoutItemValues> factoryValues =
        valuesReader.readFactoryParts(
            mounted.stream()
                .map(ResolvedSlot::factoryPart)
                .filter(Objects::nonNull)
                .map(LoadoutFactoryPart::guid)
                .collect(Collectors.toSet()));
    Map<CraftedPartQualities, QualityEffect> effects =
        craftedValues.effectsOf(
            mounted.stream()
                .map(CountedParts::crafted)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    return slots.stream()
        .map(loadout ->
            loadout.stream()
                .map(slot -> counted(slot, stored(slot, values, factoryValues), effects))
                .toList())
        .toList();
  }

  private static @NotNull List<ResolvedSlot> mounted(
      @NotNull ResolvedLoadout loadout, @NotNull Predicate<ResolvedSlot> wanted) {
    List<ResolvedSlot> mounted = new ArrayList<>();
    loadout.walk(slot -> {
      if ((slot.item() != null || slot.unknownPart()) && wanted.test(slot)) {
        mounted.add(slot);
      }
    });
    return mounted;
  }

  /**
   * Returns the stored values of a part.
   *
   * @param slot the slot with the part
   * @param items the values of the parts that are items, by item
   * @param factoryParts the values of the factory parts that are none, by GUID
   * @return the values, {@link LoadoutItemValues#NONE} when nothing is stored
   */
  private static @NotNull LoadoutItemValues stored(
      @NotNull ResolvedSlot slot,
      @NotNull Map<UUID, LoadoutItemValues> items,
      @NotNull Map<UUID, LoadoutItemValues> factoryParts) {
    if (slot.item() != null) {
      return items.getOrDefault(slot.item().id(), LoadoutItemValues.NONE);
    }
    return slot.factoryPart() == null
        ? LoadoutItemValues.NONE
        : factoryParts.getOrDefault(slot.factoryPart().guid(), LoadoutItemValues.NONE);
  }

  private static @NotNull CountedPart counted(
      @NotNull ResolvedSlot slot,
      @NotNull LoadoutItemValues values,
      @NotNull Map<CraftedPartQualities, QualityEffect> effects) {
    CraftedPartQualities crafted = crafted(slot);
    QualityEffect effect = crafted == null ? null : effects.get(crafted);
    return new CountedPart(
        slot,
        values,
        effect == null ? QualityEffect.NONE : effect,
        crafted != null && effect == null);
  }

  /**
   * Returns the qualities that count on a slot.
   *
   * @param slot the slot
   * @return the qualities of the member's crafted part, or {@code null} when a factory part or one
   *     that was not crafted counts
   */
  private static @Nullable CraftedPartQualities crafted(@NotNull ResolvedSlot slot) {
    if (slot.origin() != PartOrigin.ENTRY || slot.entry() == null || slot.item() == null) {
      return null;
    }
    Provenance provenance = slot.entry().entry().provenance();
    return provenance == null || !provenance.crafted()
        ? null
        : new CraftedPartQualities(
            slot.item().id(), provenance.blueprintGuid(), provenance.qualities());
  }
}

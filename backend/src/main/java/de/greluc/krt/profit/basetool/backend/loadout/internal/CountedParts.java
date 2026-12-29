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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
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
    PartKeys keys = new PartKeys();
    List<List<ResolvedSlot>> slots = new ArrayList<>(resolved.size());
    for (ResolvedLoadout loadout : resolved) {
      slots.add(keys.mounted(loadout, wanted));
    }
    Map<UUID, LoadoutItemValues> values = valuesReader.read(keys.itemIds);
    Map<UUID, LoadoutItemValues> factoryValues = valuesReader.readFactoryParts(keys.factoryGuids);
    Map<CraftedPartQualities, QualityEffect> effects =
        craftedValues.effectsOf(new HashSet<>(keys.qualities.values()));
    return slots.stream()
        .map(loadout ->
            loadout.stream()
                .map(slot ->
                    counted(
                        slot, stored(slot, values, factoryValues), keys.qualitiesOf(slot), effects))
                .toList())
        .toList();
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
      @Nullable CraftedPartQualities crafted,
      @NotNull Map<CraftedPartQualities, QualityEffect> effects) {
    QualityEffect effect = crafted == null ? null : effects.get(crafted);
    return new CountedPart(
        slot,
        values,
        effect == null ? QualityEffect.NONE : effect,
        crafted != null && effect == null);
  }

  /** Collects bulk read keys during the walk, retaining crafted qualities by slot identity. */
  private static final class PartKeys {
    private final Set<UUID> itemIds = new HashSet<>();
    private final Set<UUID> factoryGuids = new HashSet<>();
    private final IdentityHashMap<ResolvedSlot, CraftedPartQualities> qualities =
        new IdentityHashMap<>();

    private @NotNull List<ResolvedSlot> mounted(
        @NotNull ResolvedLoadout loadout, @NotNull Predicate<ResolvedSlot> wanted) {
      List<ResolvedSlot> mounted = new ArrayList<>();
      loadout.walk(slot -> {
        if ((slot.item() != null || slot.unknownPart()) && wanted.test(slot)) {
          mounted.add(slot);
          collect(slot);
        }
      });
      return mounted;
    }

    private void collect(@NotNull ResolvedSlot slot) {
      if (slot.factoryPart() != null) {
        factoryGuids.add(slot.factoryPart().guid());
      }
      if (slot.item() == null) {
        return;
      }
      UUID id = slot.item().id();
      itemIds.add(id);
      if (slot.origin() == PartOrigin.ENTRY && slot.entry() != null) {
        Provenance provenance = slot.entry().entry().provenance();
        if (provenance != null && provenance.crafted()) {
          qualities.put(
              slot,
              new CraftedPartQualities(id, provenance.blueprintGuid(), provenance.qualities()));
        }
      }
    }

    private @Nullable CraftedPartQualities qualitiesOf(@NotNull ResolvedSlot slot) {
      return slot.origin() == PartOrigin.ENTRY ? qualities.get(slot) : null;
    }
  }
}

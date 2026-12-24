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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipeReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Judges many loadouts against the current Build at once (REQ-LOADOUT-016, REQ-LOADOUT-017). The
 * number of queries grows with the chunks of loadouts, not with the loadouts. Callers hold a
 * transaction.
 */
@Component
@RequiredArgsConstructor
class LoadoutConditions {

  /** How many loadouts are resolved against one snapshot of the catalogue. */
  private static final int CHUNK = 500;

  private final LoadoutRepository loadouts;
  private final LoadoutEquipmentStore store;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;
  private final CraftingRecipeReader recipeReader;

  /**
   * Judges every stored loadout.
   *
   * @return the conditions, loadouts of one ship type together
   */
  @NotNull
  @Unmodifiable
  List<LoadoutCondition> all() {
    return judged(loadouts.findHeaders());
  }

  /**
   * Judges the loadouts of some ships.
   *
   * @param shipIds the ships
   * @return the conditions, loadouts of one ship type together
   */
  @NotNull
  @Unmodifiable
  List<LoadoutCondition> ofShips(@NotNull Collection<UUID> shipIds) {
    return shipIds.isEmpty() ? List.of() : judged(loadouts.findHeadersOf(shipIds));
  }

  private @NotNull @Unmodifiable List<LoadoutCondition> judged(
      @NotNull List<LoadoutHeader> headers) {
    Set<UUID> carrying = shipTypes.carrying(distinct(headers, LoadoutHeader::shipTypeId));
    return headers.stream()
        .gather(Gatherers.windowFixed(CHUNK))
        .flatMap(chunk -> judgedChunk(chunk, carrying).stream())
        .toList();
  }

  /**
   * Judges the loadouts of a chunk against one snapshot.
   *
   * @param chunk the loadouts
   * @param carrying the ship types that carry loadouts
   * @return their conditions in the same order
   */
  private @NotNull @Unmodifiable List<LoadoutCondition> judgedChunk(
      @NotNull List<LoadoutHeader> chunk, @NotNull Set<UUID> carrying) {
    List<LoadoutHeader> awake =
        chunk.stream().filter(header -> carrying.contains(header.shipTypeId())).toList();
    Map<UUID, LoadoutEquipment> equipment = store.partsOf(awake);
    LoadoutCatalogue catalogue =
        catalogueReader.read(
            distinct(awake, LoadoutHeader::shipTypeId),
            items(equipment.values(), LoadoutEquipment::itemIds));
    Map<UUID, List<CraftingRecipe>> recipes =
        recipeReader.recipesOf(items(equipment.values(), parts -> parts.parts(SlotEntry::crafted)));
    return chunk.stream()
        .map(header -> condition(header, equipment.get(header.loadoutId()), catalogue, recipes))
        .toList();
  }

  /**
   * Judges one loadout.
   *
   * @param header the loadout
   * @param equipment what it sets, or {@code null} for a dormant one
   * @param catalogue the snapshot
   * @param recipes the recipes of its crafted parts
   * @return the condition
   */
  private static @NotNull LoadoutCondition condition(
      @NotNull LoadoutHeader header,
      @Nullable LoadoutEquipment equipment,
      @NotNull LoadoutCatalogue catalogue,
      @NotNull Map<UUID, List<CraftingRecipe>> recipes) {
    boolean stale = false;
    boolean flagged = false;
    LoadoutStatuses statuses = LoadoutStatuses.NONE;
    if (equipment != null) {
      ResolvedLoadout resolved = LoadoutResolver.resolve(header.shipTypeId(), equipment, catalogue);
      stale = resolved.stale();
      statuses = LoadoutStatuses.of(resolved);
      flagged = equipment.entries().values().stream().anyMatch(entry -> flagged(entry, recipes));
    }
    return new LoadoutCondition(
        header.loadoutId(),
        header.shipId(),
        header.ownerId(),
        header.equipmentVersion(),
        equipment == null,
        stale,
        flagged,
        statuses.digest());
  }

  private static boolean flagged(
      @NotNull SlotEntry entry, @NotNull Map<UUID, List<CraftingRecipe>> recipes) {
    Provenance provenance = entry.provenance();
    return provenance != null
        && entry.crafted()
        && !CraftedPart.of(provenance, recipes.getOrDefault(entry.itemId(), List.of()))
            .flagged()
            .isEmpty();
  }

  private static @NotNull @Unmodifiable Set<UUID> distinct(
      @NotNull List<LoadoutHeader> headers, @NotNull Function<LoadoutHeader, UUID> id) {
    return headers.stream().map(id).collect(Collectors.toUnmodifiableSet());
  }

  private static @NotNull @Unmodifiable Set<UUID> items(
      @NotNull Collection<LoadoutEquipment> equipment,
      @NotNull Function<LoadoutEquipment, Set<UUID>> named) {
    return equipment.stream()
        .flatMap(parts -> named.apply(parts).stream())
        .collect(Collectors.toUnmodifiableSet());
  }
}

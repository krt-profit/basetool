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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Resolves the loadouts some hangar ships fly with, with a number of queries that does not depend
 * on how many there are (REQ-LOADOUT-044). A dormant loadout counts as the default one.
 */
@Component
@RequiredArgsConstructor
class OutfitResolver {

  private final LoadoutRepository loadouts;
  private final LoadoutEquipmentStore store;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;
  private final CountedParts countedParts;

  @NotNull
  @Unmodifiable
  List<List<CountedPart>> factoryParts(
      @NotNull List<UUID> types, @NotNull Predicate<ResolvedSlot> wanted) {
    LoadoutCatalogue catalogue = catalogueReader.read(Set.copyOf(types), Set.of());
    List<ResolvedLoadout> resolved =
        types.stream()
            .map(type -> LoadoutResolver.resolve(type, LoadoutEquipment.NONE, catalogue))
            .toList();
    return countedParts.ofAll(resolved, wanted);
  }

  /**
   * Resolves the loadouts.
   *
   * @param choices the loadout each ship flies with, by ship
   * @param wanted tells the slots whose parts the caller needs
   * @return one outfit per ship the hangar holds, in no particular order
   */
  @NotNull
  @Unmodifiable
  List<ResolvedOutfit> resolve(
      @NotNull Map<UUID, LoadoutChoice> choices, @NotNull Predicate<ResolvedSlot> wanted) {
    return choices.isEmpty() ? List.of() : resolved(selections(choices), wanted);
  }

  /**
   * Finds the loadout a ship flies with.
   *
   * @param shipId the ship
   * @param choice the choice
   * @return the loadout, or {@code null} when the default one counts
   */
  @Nullable
  UUID loadoutOf(@NotNull UUID shipId, @NotNull LoadoutChoice choice) {
    return selections(Map.of(shipId, choice)).stream()
        .map(Selection::loadout)
        .filter(Objects::nonNull)
        .map(LoadoutHeader::loadoutId)
        .findFirst()
        .orElse(null);
  }

  private @NotNull @Unmodifiable List<Selection> selections(
      @NotNull Map<UUID, LoadoutChoice> choices) {
    List<FlownShip> ships = loadouts.findFlownShips(choices.keySet());
    List<FlownShip> candidates =
        ships.stream()
            .filter(ship -> needsHeaders(ship, Objects.requireNonNull(choices.get(ship.shipId()))))
            .toList();
    Map<UUID, LoadoutHeader> headers =
        candidates.isEmpty()
            ? Map.of()
            : loadouts.findHeadersOf(candidates.stream().map(FlownShip::shipId).toList()).stream()
                .collect(
                    Collectors.toUnmodifiableMap(LoadoutHeader::loadoutId, Function.identity()));
    Set<UUID> carrying =
        headers.isEmpty()
            ? Set.of()
            : shipTypes.carrying(
                candidates.stream().map(FlownShip::shipTypeId).collect(Collectors.toSet()));
    return ships.stream()
        .map(ship ->
            selection(ship, Objects.requireNonNull(choices.get(ship.shipId())), headers, carrying))
        .toList();
  }

  private static boolean needsHeaders(@NotNull FlownShip ship, @NotNull LoadoutChoice choice) {
    return switch (choice) {
      case LoadoutChoice.Active() -> ship.activeLoadoutId() != null;
      case LoadoutChoice.Default() -> false;
      case LoadoutChoice.Stored _ -> true;
    };
  }

  /**
   * Decides which loadout of a ship counts.
   *
   * @param ship the ship
   * @param choice the choice
   * @param headers the loadouts of ships that may use a stored loadout, by id
   * @param carrying the ship types that carry loadouts
   * @return the loadout, none for the default one and a dormant one
   */
  private static @NotNull Selection selection(
      @NotNull FlownShip ship,
      @NotNull LoadoutChoice choice,
      @NotNull Map<UUID, LoadoutHeader> headers,
      @NotNull Set<UUID> carrying) {
    LoadoutHeader active =
        ship.activeLoadoutId() == null ? null : headers.get(ship.activeLoadoutId());
    LoadoutHeader counts =
        switch (choice) {
          case LoadoutChoice.Active() -> active;
          case LoadoutChoice.Default() -> null;
          case LoadoutChoice.Stored(UUID chosenId) -> ownedBy(ship, headers.get(chosenId));
        };
    boolean gone = choice instanceof LoadoutChoice.Stored && counts == null;
    if (gone) {
      counts = active;
    }
    return new Selection(ship, carrying.contains(ship.shipTypeId()) ? counts : null, gone);
  }

  private static @Nullable LoadoutHeader ownedBy(
      @NotNull FlownShip ship, @Nullable LoadoutHeader loadout) {
    return loadout != null && loadout.shipId().equals(ship.shipId()) ? loadout : null;
  }

  private @NotNull @Unmodifiable List<ResolvedOutfit> resolved(
      @NotNull List<Selection> selections, @NotNull Predicate<ResolvedSlot> wanted) {
    List<LoadoutHeader> flown = new ArrayList<>();
    for (Selection selection : selections) {
      if (selection.loadout() != null) {
        flown.add(selection.loadout());
      }
    }
    if (flown.isEmpty()) {
      return selections.stream().map(Selection::byDefault).toList();
    }
    Map<UUID, LoadoutEquipment> equipment = store.partsOf(flown);
    LoadoutCatalogue catalogue =
        catalogueReader.read(
            flown.stream().map(LoadoutHeader::shipTypeId).collect(Collectors.toSet()),
            equipment.values().stream()
                .flatMap(parts -> parts.itemIds().stream())
                .collect(Collectors.toSet()));
    List<ResolvedLoadout> resolved =
        flown.stream()
            .map(header ->
                LoadoutResolver.resolve(
                    header.shipTypeId(),
                    Objects.requireNonNull(equipment.get(header.loadoutId())),
                    catalogue))
            .toList();
    List<List<CountedPart>> parts = countedParts.ofAll(resolved, wanted);
    List<ResolvedOutfit> outfits = new ArrayList<>(selections.size());
    int next = 0;
    for (Selection selection : selections) {
      if (selection.loadout() == null) {
        outfits.add(selection.byDefault());
      } else {
        outfits.add(selection.with(resolved.get(next), parts.get(next), catalogue));
        next++;
      }
    }
    return List.copyOf(outfits);
  }

  /**
   * The loadout of a ship that counts.
   *
   * @param ship the ship
   * @param loadout the loadout, or {@code null} for the default one
   * @param chosenGone whether the ship no longer has the chosen one
   */
  private record Selection(
      @NotNull FlownShip ship, @Nullable LoadoutHeader loadout, boolean chosenGone) {

    @NotNull
    ResolvedOutfit byDefault() {
      return new ResolvedOutfit(
          ship, null, chosenGone, ResolvedLoadout.EMPTY, ResolvedLoadout.EMPTY, List.of());
    }

    @NotNull
    ResolvedOutfit with(
        @NotNull ResolvedLoadout flown,
        @NotNull List<CountedPart> parts,
        @NotNull LoadoutCatalogue catalogue) {
      LoadoutHeader counts = Objects.requireNonNull(loadout);
      return new ResolvedOutfit(
          ship,
          counts.loadoutId(),
          chosenGone,
          flown,
          LoadoutResolver.resolve(counts.shipTypeId(), LoadoutEquipment.NONE, catalogue),
          parts);
    }
  }
}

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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Reads what many loadouts of a member set, with one snapshot of the catalogue for all of them.
 * Callers hold a transaction.
 */
@Component
@RequiredArgsConstructor
class HeldLoadoutContents {

  private final LoadoutEquipmentStore store;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;

  /**
   * Reads the contents of some loadouts.
   *
   * @param loadouts the loadouts, at least one
   * @return their contents
   */
  @NotNull
  Contents read(@NotNull List<HeldLoadout> loadouts) {
    Map<UUID, LoadoutEquipment> equipment =
        store.allOf(loadouts.stream().map(HeldLoadout::header).toList());
    Set<UUID> carrying =
        shipTypes.carrying(
            loadouts.stream().map(HeldLoadout::shipTypeId).collect(Collectors.toSet()));
    return new Contents(
        equipment,
        carrying,
        catalogueReader.read(
            carrying,
            equipment.values().stream()
                .flatMap(parts -> parts.itemIds().stream())
                .collect(Collectors.toUnmodifiableSet())));
  }

  /**
   * What the read loadouts set.
   *
   * @param equipment what each one sets, by its id
   * @param carrying those of their ship types that carry loadouts
   * @param catalogue the snapshot of the catalogue
   */
  record Contents(
      @NotNull @Unmodifiable Map<UUID, LoadoutEquipment> equipment,
      @NotNull @Unmodifiable Set<UUID> carrying,
      @NotNull LoadoutCatalogue catalogue) {

    /**
     * Returns what a loadout sets.
     *
     * @param loadout one of the read loadouts
     * @return its equipment
     */
    @NotNull
    LoadoutEquipment of(@NotNull HeldLoadout loadout) {
      return Objects.requireNonNull(equipment.get(loadout.id()));
    }

    /**
     * Resolves a loadout against the snapshot.
     *
     * @param loadout one of the read loadouts
     * @return the resolved loadout, or empty while it is dormant
     */
    @NotNull
    Optional<ResolvedLoadout> resolve(@NotNull HeldLoadout loadout) {
      return carrying.contains(loadout.shipTypeId())
          ? Optional.of(LoadoutResolver.resolve(loadout.shipTypeId(), of(loadout), catalogue))
          : Optional.empty();
    }
  }
}

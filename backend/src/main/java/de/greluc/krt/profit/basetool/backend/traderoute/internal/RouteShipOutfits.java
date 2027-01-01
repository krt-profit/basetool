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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Reads what the loadouts of a request's hangar ships mean for its route (REQ-TRADE-017). */
@Component
@RequiredArgsConstructor
class RouteShipOutfits {

  private final StoredLoadouts storedLoadouts;
  private final ShipOutfitReader outfits;

  @NotNull
  @Unmodifiable
  Map<UUID, List<FreightGrid>> factoryGrids(@NotNull Set<UUID> typeIds) {
    return typeIds.isEmpty() ? Map.of() : outfits.factoryGrids(typeIds);
  }

  /**
   * Reads the outfits of the hangar ships of a request. The caller has checked that the ships are
   * the member's own.
   *
   * @param entries the entries of the request
   * @param memberId the member who asks
   * @return the outfit by hangar ship; another member's loadout counts as gone, like one that does
   *     not exist
   * @throws TradeRouteProblemException when a chosen loadout belongs to another ship of the member
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShipOutfit> read(@NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    requireLoadoutsOfTheirShips(entries, memberId);
    Map<UUID, LoadoutChoice> choices = new HashMap<>();
    for (RouteShipEntry entry : entries) {
      if (entry.hangarShipId() != null) {
        choices.put(entry.hangarShipId(), choiceOf(entry.loadout()));
      }
    }
    return choices.isEmpty() ? Map.of() : outfits.read(choices);
  }

  private void requireLoadoutsOfTheirShips(
      @NotNull List<RouteShipEntry> entries, @NotNull UUID memberId) {
    Map<UUID, UUID> ships =
        storedLoadouts.shipsOf(
            entries.stream()
                .flatMap(entry -> Stream.ofNullable(storedLoadoutOf(entry)))
                .collect(Collectors.toSet()),
            memberId);
    for (int index = 0; index < entries.size(); index++) {
      UUID loadout = storedLoadoutOf(entries.get(index));
      if (loadout != null
          && !Objects.equals(
              ships.getOrDefault(loadout, entries.get(index).hangarShipId()),
              entries.get(index).hangarShipId())) {
        throw TradeRouteProblemException.unknownReference(
            "error.traderoute.unknown.loadout", "/ships/" + index + "/loadout/loadoutId", loadout);
      }
    }
  }

  @Nullable
  private static UUID storedLoadoutOf(@NotNull RouteShipEntry entry) {
    return entry.loadout() == null ? null : entry.loadout().loadoutId();
  }

  @NotNull
  private static LoadoutChoice choiceOf(@Nullable RouteShipLoadout loadout) {
    if (loadout == null) {
      return new LoadoutChoice.Active();
    }
    return switch (loadout.kind()) {
      case ACTIVE -> new LoadoutChoice.Active();
      case DEFAULT -> new LoadoutChoice.Default();
      case STORED -> new LoadoutChoice.Stored(Objects.requireNonNull(loadout.loadoutId()));
    };
  }
}

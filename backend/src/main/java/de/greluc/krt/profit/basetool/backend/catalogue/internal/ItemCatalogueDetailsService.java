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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueDetailsDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemShopAvailabilityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShopRepository.AvailabilityRow;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads member catalogue evidence through the canonical, redirect-aware item identity. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemCatalogueDetailsService {

  /** By star system, those of none last, then by shown name as on the starmap (REQ-MAP-018). */
  private static final Comparator<ItemShopAvailabilityDto> BY_SYSTEM_AND_NAME =
      Comparator.comparing(
              ItemShopAvailabilityDto::starSystem,
              Comparator.nullsLast(Comparator.<String>naturalOrder()))
          .thenComparing(ItemShopAvailabilityDto::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(ItemShopAvailabilityDto::name)
          .thenComparing(ItemShopAvailabilityDto::shopId);

  private final GameItemRepository repository;
  private final ShopRepository shopRepository;
  private final GameItemFuelCapacityRepository fuelCapacityRepository;
  private final GameItemLoadoutPortRepository loadoutPortRepository;
  private final LoadoutItemRepository loadoutItems;

  /**
   * Loads an item's scalar identity, immutable Wiki snapshot, the shops whose known item lists name
   * it, for a fuel tank its capacity, and its own ports from the game files.
   *
   * @param id current or redirected local item id
   * @return identity, source evidence, the shops, one per name and place, the tank capacity and the
   *     shown ports
   */
  public ItemCatalogueDetailsDto get(@NotNull UUID id) {
    var item = Entities.require(repository.findById(id), "Game item not found");
    return new ItemCatalogueDetailsDto(
        item.getId(),
        item.getName(),
        item.getExternalUuid(),
        item.getClassName(),
        item.getWikiMetadata(),
        availableAt(item.getId()),
        fuelCapacityRepository
            .findById(item.getId())
            .map(GameItemFuelCapacity::getCapacityScu)
            .orElse(null),
        loadoutPorts(item.getId()));
  }

  /**
   * Builds the shown ports of an item's own default loadout with the names of their occupants
   * (REQ-P4K-101).
   *
   * @param itemId the item
   * @return the shown top-level ports, empty when the import stored none
   */
  @NotNull
  private List<ItemLoadoutPortDto> loadoutPorts(@NotNull UUID itemId) {
    List<GameItemLoadoutPort> ports = loadoutPortRepository.findByOwnerItemId(itemId);
    return ItemLoadoutPortTree.of(ports, loadoutItems.occupantNames(ports));
  }

  /**
   * Lists the shops whose known item list names an item; placements of one shop module at one place
   * read the same to a member, so each is listed once (REQ-P4K-044).
   *
   * @param itemId the item
   * @return the shops by star system and shown name, those of no star system last
   */
  @NotNull
  private List<ItemShopAvailabilityDto> availableAt(@NotNull UUID itemId) {
    Map<List<String>, ItemShopAvailabilityDto> distinct = new LinkedHashMap<>();
    for (AvailabilityRow shop : shopRepository.findAvailability(itemId)) {
      String name =
          ShopNames.shown(shop.getTerminalName(), shop.getGameName(), shop.getPlaceName());
      distinct.putIfAbsent(
          Arrays.asList(name, shop.getStarSystem(), shop.getPlaceName()),
          new ItemShopAvailabilityDto(
              shop.getId(),
              name,
              shop.getStarSystem(),
              shop.getPlaceName(),
              shop.getPlaceNameDe()));
    }
    return distinct.values().stream().sorted(BY_SYSTEM_AND_NAME).toList();
  }
}

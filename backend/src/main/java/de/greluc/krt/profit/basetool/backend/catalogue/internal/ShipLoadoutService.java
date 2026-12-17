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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a ship type's default loadout as the ports a member can fit, and the catalogue items each
 * port takes by the fit rule (REQ-P4K-103).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShipLoadoutService {

  /**
   * The order of the judged items: the factory occupant first, then the items that fit before those
   * the rule cannot verify, each by name.
   */
  private static final Comparator<LoadoutFitDto> ORDER =
      Comparator.comparing(LoadoutFitDto::factoryOccupant)
          .reversed()
          .thenComparing(LoadoutFitDto::verdict)
          .thenComparing(LoadoutFitDto::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(LoadoutFitDto::itemId);

  private final ShipTypeRepository shipTypes;
  private final ShipTypeLoadoutPortRepository portRepository;
  private final LoadoutItemRepository items;
  private final GameItemTagsRepository tagsRepository;

  /**
   * Builds the shown ports of a ship type's default loadout with their constraints and factory
   * occupants.
   *
   * @param shipTypeId the ship type
   * @return the shown top-level ports with their shown nested ports, none when the import stored no
   *     tree
   * @throws NotFoundException when the ship type does not exist
   */
  @NotNull
  public ShipLoadoutDto loadout(@NotNull UUID shipTypeId) {
    ShipType ship = ship(shipTypeId);
    List<ShipTypeLoadoutPort> ports = portRepository.findByShipTypeId(shipTypeId);
    Map<UUID, String> names = items.occupantNames(ports);
    return new ShipLoadoutDto(
        shipTypeId,
        ship.getItemPortTags(),
        ship.getRequiredItemTags(),
        LoadoutPortForest.shown(
            ports,
            (port, path, nested) ->
                new ShipLoadoutPortDto(
                    path,
                    port.getName(),
                    port.getDisplayNameEn(),
                    port.getDisplayNameDe(),
                    port.getMinSize(),
                    port.getMaxSize(),
                    port.getTypes(),
                    LoadoutPortForest.fixed(port),
                    port.getPortTags(),
                    port.getRequiredTags(),
                    LoadoutPortForest.occupant(port, names),
                    nested)));
  }

  /**
   * Judges the catalogue items a port might take: every item a new reference may take whose type
   * the port names, and the port's factory occupant. Items that do not fit are left out.
   *
   * @param shipTypeId the ship type
   * @param path the port's path, the port names from the ship down joined with {@code /}, compared
   *     ignoring case
   * @param pageable the page asked for
   * @return the items that fit and those the rule cannot verify, the factory occupant first
   * @throws NotFoundException when the ship type or the port does not exist
   */
  @NotNull
  public Page<LoadoutFitDto> fittingItems(
      @NotNull UUID shipTypeId, @NotNull String path, @NotNull Pageable pageable) {
    ShipType ship = ship(shipTypeId);
    ShipTypeLoadoutPort port =
        Entities.require(
            LoadoutPortForest.find(portRepository.findByShipTypeId(shipTypeId), path),
            "Loadout port not found");
    LoadoutFitRule rule = LoadoutFitRule.of(port, LoadoutFitRule.VehicleTags.of(ship));
    Map<UUID, LoadoutCandidate> candidates = new LinkedHashMap<>();
    Set<String> types = rule.takenTypes();
    if (!types.isEmpty()) {
      items.findSelectableOfTypes(types).forEach(item -> candidates.put(item.id(), item));
    }
    UUID occupant = port.getGameItemId();
    if (occupant != null && !candidates.containsKey(occupant)) {
      items.findCandidate(occupant).ifPresent(item -> candidates.put(item.id(), item));
    }
    Map<UUID, GameItemTags> tags =
        tagsRepository.findAllById(candidates.keySet()).stream()
            .collect(Collectors.toMap(GameItemTags::getGameItemId, Function.identity()));
    List<LoadoutFitDto> judged =
        candidates.values().stream()
            .map(item -> judged(item, rule.judge(item, tags.get(item.id())), occupant))
            .filter(item -> item.verdict() != LoadoutFitVerdict.DOES_NOT_FIT)
            .sorted(ORDER)
            .toList();
    return ListPages.page(judged, pageable);
  }

  /**
   * Reads a ship type.
   *
   * @param shipTypeId the ship type
   * @return the ship type
   * @throws NotFoundException when the ship type does not exist
   */
  @NotNull
  private ShipType ship(@NotNull UUID shipTypeId) {
    return Entities.require(shipTypes.findById(shipTypeId), "Ship type not found");
  }

  /**
   * Builds the member view of a judged item.
   *
   * @param item the item's facts
   * @param fit the rule's verdict
   * @param occupant the port's factory occupant, or {@code null}
   * @return the item with its verdict
   */
  @NotNull
  private static LoadoutFitDto judged(
      @NotNull LoadoutCandidate item, @NotNull LoadoutFitRule.Fit fit, @Nullable UUID occupant) {
    return new LoadoutFitDto(
        item.id(),
        item.name(),
        item.nameDe(),
        item.type(),
        item.subType(),
        item.size(),
        item.id().equals(occupant),
        fit.verdict(),
        fit.reasons());
  }
}

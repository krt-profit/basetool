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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCandidate;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCandidateReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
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
public class ShipLoadoutService implements LoadoutCandidateReader {

  private static final Comparator<LoadoutItem> BY_NAME =
      Comparator.comparing(LoadoutItem::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(LoadoutItem::id);

  /**
   * The order of the judged items: the factory occupant first, then the items that fit before those
   * the rule cannot verify, each by name.
   */
  private static final Comparator<LoadoutCandidate> ORDER =
      Comparator.comparing(LoadoutCandidate::factoryOccupant)
          .reversed()
          .thenComparing(candidate -> candidate.fit().verdict())
          .thenComparing(LoadoutCandidate::item, BY_NAME);

  private final ShipTypeRepository shipTypes;
  private final ShipTypeLoadoutPortRepository portRepository;
  private final GameItemLoadoutPortRepository itemPortRepository;
  private final LoadoutItemRepository items;
  private final ShipTypePaintRepository paintLinks;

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
        LoadoutPortForest.view(
            LoadoutPortForest.ofShip(ports),
            port -> port.shown() && !port.types().isEmpty(),
            (port, path, nested) ->
                new ShipLoadoutPortDto(
                    path,
                    port.name(),
                    port.displayName(),
                    port.displayNameDe(),
                    port.minSize(),
                    port.maxSize(),
                    port.types(),
                    port.fixed(),
                    port.pathShared(),
                    port.portTags(),
                    port.requiredTags(),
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
   * @param mountedItemId the item mounted at the port above, whose own ports count, or {@code null}
   *     for the factory one
   * @param pageable the page asked for
   * @return the items that fit and those the rule cannot verify, the factory occupant first
   * @throws NotFoundException when the ship type or the port does not exist
   */
  @NotNull
  public Page<LoadoutFitDto> fittingItems(
      @NotNull UUID shipTypeId,
      @NotNull String path,
      @Nullable UUID mountedItemId,
      @NotNull Pageable pageable) {
    return ListPages.page(candidates(shipTypeId, path, mountedItemId), pageable)
        .map(ShipLoadoutService::judged);
  }

  @Override
  public @NotNull @Unmodifiable List<LoadoutCandidate> candidates(
      @NotNull UUID shipTypeId, @NotNull String path, @Nullable UUID mountedItemId) {
    ShipType ship = ship(shipTypeId);
    LoadoutFitRule.VehicleTags vehicleTags = LoadoutFitRule.VehicleTags.of(ship);
    List<LoadoutPort> ports = portsAt(shipTypeId, path, mountedItemId);
    if (ports.isEmpty()) {
      throw new NotFoundException("Loadout port not found");
    }
    Map<UUID, LoadoutCandidate> judged = new HashMap<>();
    for (LoadoutPort port : ports) {
      LoadoutFitRule rule = LoadoutFitRule.of(port, vehicleTags);
      for (LoadoutItem item : itemsOfTypes(port, rule)) {
        LoadoutFit fit = rule.judge(item);
        if (fit.verdict() != LoadoutFitVerdict.DOES_NOT_FIT) {
          judged.putIfAbsent(
              item.id(), new LoadoutCandidate(item, item.id().equals(port.itemId()), fit));
        }
      }
    }
    return judged.values().stream().sorted(ORDER).toList();
  }

  @Override
  public @NotNull @Unmodifiable List<LoadoutItem> paints(@NotNull UUID shipTypeId) {
    List<UUID> linked =
        paintLinks.findByShipTypeIdIn(Set.of(shipTypeId)).stream()
            .map(ShipTypePaint::getGameItemId)
            .toList();
    return linked.isEmpty()
        ? List.of()
        : items.findItems(linked).stream()
            .map(LoadoutItemRow::item)
            .filter(LoadoutItem::selectable)
            .sorted(BY_NAME)
            .toList();
  }

  /**
   * Finds the ports of a path: in the ship type's tree while the port above holds its factory
   * occupant, else in the tree of the item mounted there.
   *
   * @param shipTypeId the ship type
   * @param path the port's path from the ship
   * @param mountedItemId the item mounted at the port above, or {@code null} for the factory one
   * @return the ports with that path, none when there is no such port
   */
  @NotNull
  private List<LoadoutPort> portsAt(
      @NotNull UUID shipTypeId, @NotNull String path, @Nullable UUID mountedItemId) {
    List<LoadoutPort> tree = LoadoutPortForest.ofShip(portRepository.findByShipTypeId(shipTypeId));
    if (mountedItemId == null) {
      return LoadoutPortForest.at(tree, path);
    }
    int end = path.lastIndexOf(LoadoutPort.PATH_SEPARATOR);
    if (end < 0 || !hasTopLevelPortOf(tree, path)) {
      return List.of();
    }
    List<LoadoutPort> above = LoadoutPortForest.at(tree, path.substring(0, end));
    if (above.stream().anyMatch(port -> mountedItemId.equals(port.itemId()))) {
      return LoadoutPortForest.at(tree, path);
    }
    return LoadoutPortForest.at(
        LoadoutPortForest.ofItem(itemPortRepository.findByOwnerItemId(mountedItemId)),
        path.substring(end + 1));
  }

  /**
   * Tells whether a ship has the top-level port a path starts at. The ports further down can belong
   * to swapped parts, which the ship type's tree does not know.
   *
   * @param tree the ship type's top-level ports
   * @param path the path
   * @return {@code true} when the ship has it
   */
  private static boolean hasTopLevelPortOf(@NotNull List<LoadoutPort> tree, @NotNull String path) {
    String name = path.substring(0, path.indexOf(LoadoutPort.PATH_SEPARATOR));
    return tree.stream().anyMatch(port -> port.name().equalsIgnoreCase(name));
  }

  /**
   * Reads the items a port might take.
   *
   * @param port the port
   * @param rule the port's rule
   * @return the selectable items of the types it names and its factory occupant
   */
  @NotNull
  private Collection<LoadoutItem> itemsOfTypes(
      @NotNull LoadoutPort port, @NotNull LoadoutFitRule rule) {
    Map<UUID, LoadoutItem> candidates = new LinkedHashMap<>();
    Set<String> types = rule.takenTypes();
    if (!types.isEmpty()) {
      items.findSelectableOfTypes(types).forEach(row -> candidates.put(row.id(), row.item()));
    }
    UUID occupant = port.itemId();
    if (occupant != null && !candidates.containsKey(occupant)) {
      items.findItems(Set.of(occupant)).forEach(row -> candidates.put(row.id(), row.item()));
    }
    return candidates.values();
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
   * @param candidate the item with its verdict
   * @return the DTO
   */
  @NotNull
  private static LoadoutFitDto judged(@NotNull LoadoutCandidate candidate) {
    LoadoutItem item = candidate.item();
    return new LoadoutFitDto(
        item.id(),
        item.name(),
        item.nameDe(),
        item.type(),
        item.subType(),
        item.size(),
        candidate.factoryOccupant(),
        candidate.fit().verdict(),
        candidate.fit().reasons());
  }
}

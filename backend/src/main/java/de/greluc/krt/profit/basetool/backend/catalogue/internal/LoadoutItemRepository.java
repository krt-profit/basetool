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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItemJpql;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the catalogue items a loadout tree names or might take (REQ-P4K-101, REQ-P4K-103). */
@org.springframework.stereotype.Repository
public interface LoadoutItemRepository extends Repository<GameItem, UUID> {

  /** The constructor expression of {@link LoadoutItemRow} over the item aliased {@code gi}. */
  String ITEM =
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.LoadoutItemRow("
          + "gi.id, gi.name, gi.nameDe, gi.p4kType, gi.p4kSubType, gi.p4kSize,"
          + " CASE WHEN "
          + SelectableGameItemJpql.SELECTABLE_ITEM
          + " THEN true ELSE false END, t.tags, t.requiredTags)"
          + " FROM GameItem gi LEFT JOIN GameItemTags t ON t.gameItemId = gi.id ";

  /**
   * Reads the names of the catalogue items some ports hold.
   *
   * @param itemIds the items; never empty
   * @return one entry per item found
   */
  @Query("SELECT g.id AS id, g.name AS name FROM GameItem g WHERE g.id IN :itemIds")
  List<ItemName> findItemNames(@Param("itemIds") Collection<UUID> itemIds);

  /**
   * Reads the names of the catalogue items the ports of a tree hold, in one query.
   *
   * @param ports the stored ports
   * @return the names by item id, empty when no port holds a catalogue item
   */
  @NotNull
  default Map<UUID, String> occupantNames(@NotNull Collection<? extends LoadoutPortColumns> ports) {
    Set<UUID> occupants = new HashSet<>();
    for (LoadoutPortColumns port : ports) {
      if (port.getGameItemId() != null) {
        occupants.add(port.getGameItemId());
      }
    }
    Map<UUID, String> names = new HashMap<>();
    if (!occupants.isEmpty()) {
      for (ItemName item : findItemNames(occupants)) {
        names.put(item.getId(), item.getName());
      }
    }
    return names;
  }

  /**
   * Reads the item types of some catalogue items.
   *
   * @param itemIds the items; never empty
   * @return one entry per item found whose type the game files state
   */
  @Query(
      "SELECT g.id AS id, g.p4kType AS type FROM GameItem g"
          + " WHERE g.id IN :itemIds AND g.p4kType IS NOT NULL")
  List<ItemType> findItemTypes(@Param("itemIds") Collection<UUID> itemIds);

  /**
   * Reads the item types of the factory parts on the ports that state no type, in one query.
   *
   * @param ports the stored ports
   * @return the types by item id, empty when every port states one
   */
  @NotNull
  default Map<UUID, String> factoryPartTypes(
      @NotNull Collection<? extends LoadoutPortColumns> ports) {
    Set<UUID> parts =
        ports.stream()
            .filter(port -> port.getTypes().isEmpty() && port.getGameItemId() != null)
            .map(LoadoutPortColumns::getGameItemId)
            .collect(Collectors.toUnmodifiableSet());
    return parts.isEmpty()
        ? Map.of()
        : findItemTypes(parts).stream()
            .collect(Collectors.toUnmodifiableMap(ItemType::getId, ItemType::getType));
  }

  /**
   * Reads the items a new reference may take whose type in the game files is one of some types,
   * ignoring case.
   *
   * @param types the types in lower case; never empty
   * @return the items' facts in no particular order
   */
  @Query(ITEM + "WHERE LOWER(gi.p4kType) IN :types AND" + SelectableGameItemJpql.SELECTABLE_ITEM)
  List<LoadoutItemRow> findSelectableOfTypes(@Param("types") Collection<String> types);

  /**
   * Reads some items' facts, whether or not a new reference may take them.
   *
   * @param itemIds the items; never empty
   * @return the facts of the items that exist, in no particular order
   */
  @Query(ITEM + "WHERE gi.id IN :itemIds")
  List<LoadoutItemRow> findItems(@Param("itemIds") Collection<UUID> itemIds);

  /**
   * Reads the optional components of the loadout's items together (REQ-LCALC-003).
   *
   * @param itemIds the items, never empty
   * @return one row per item found, even for an item without components
   */
  @Query(
      """
          SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.LoadoutComponentRow(
              i.id, g.values, m.values, r.values, s.values, f.values, d.values, p.values
          )
          FROM GameItem i
          LEFT JOIN GameItemCargoGrid g ON g.gameItemId = i.id
          LEFT JOIN GameItemMissile m ON m.gameItemId = i.id
          LEFT JOIN GameItemResourceOutput r ON r.gameItemId = i.id
          LEFT JOIN GameItemSignature s ON s.gameItemId = i.id
          LEFT JOIN GameItemFlightController f ON f.gameItemId = i.id
          LEFT JOIN GameItemUnstatedDraw d ON d.gameItemId = i.id
          LEFT JOIN GameItemPilotControl p ON p.gameItemId = i.id
          WHERE i.id IN :itemIds
      """)
  List<LoadoutComponentRow> findComponents(@Param("itemIds") Collection<UUID> itemIds);

  /** The item type of a catalogue item as {@link #findItemTypes} reads it. */
  interface ItemType {

    /**
     * Returns the item.
     *
     * @return the item's id
     */
    UUID getId();

    /**
     * Returns the item's type.
     *
     * @return the type as the game files spell it
     */
    String getType();
  }

  /** The name of a catalogue item as {@link #findItemNames} reads it. */
  interface ItemName {

    /**
     * Returns the item.
     *
     * @return the item's id
     */
    UUID getId();

    /**
     * Returns the item's name.
     *
     * @return the name
     */
    String getName();
  }
}

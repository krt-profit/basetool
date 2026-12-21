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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemMountFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemStatValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every game item for the exchange catalogue snapshot, one query per table
 * (REQ-CATX-013); game texts stay behind.
 */
@Service
@RequiredArgsConstructor
class CatalogueItemReaderService implements CatalogueItemReader {

  /** The separator between the port names of a loadout port's path. */
  static final String PATH_SEPARATOR = "/";

  /** Orders stat values by property, then source. */
  private static final Comparator<CatalogueItemStatValue> STAT_ORDER =
      Comparator.comparing(CatalogueItemStatValue::property)
          .thenComparing(CatalogueItemStatValue::source);

  /** Orders declared ports by container, then ordinal. */
  private static final Comparator<CatalogueItemPortFacts> DECLARED_PORT_ORDER =
      Comparator.comparingInt(CatalogueItemPortFacts::container)
          .thenComparingInt(CatalogueItemPortFacts::ordinal);

  /** Orders mounts by the vehicle GUID's text. */
  private static final Comparator<CatalogueItemMountFacts> MOUNT_ORDER =
      Comparator.comparing(mount -> mount.vehicleGuid().toString());

  private final CatalogueItemFactsRepository items;
  private final GameItemLoadoutPortRepository ports;
  private final GameItemDefaultMountRepository mounts;
  private final GameItemPortRepository declaredPorts;
  private final GameItemTagsRepository tags;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueItemFacts> allItems() {
    List<GameItem> rows = items.findAllWithManufacturer();
    Map<UUID, List<CatalogueItemStatValue>> stats = statsByItem();
    Map<UUID, List<CatalogueLoadoutPortFacts>> loadouts = loadoutsByItem();
    Map<UUID, List<CatalogueItemMountFacts>> mountsByItem = mountsByItem();
    Map<UUID, List<CatalogueItemPortFacts>> declared = declaredPortsByItem();
    Map<UUID, GameItemTags> tagsByItem = tagsByItem();
    return rows.stream()
        .map(row ->
            facts(
                row,
                new Related(
                    stats.getOrDefault(row.getId(), List.of()),
                    loadouts.getOrDefault(row.getId(), List.of()),
                    mountsByItem.getOrDefault(row.getId(), List.of()),
                    declared.getOrDefault(row.getId(), List.of()),
                    tagsByItem.get(row.getId()))))
        .toList();
  }

  /**
   * Builds one item's facts.
   *
   * @param row the item
   * @param related the item's rows in the tables beside {@code game_item}
   * @return the facts
   */
  @NotNull
  private static CatalogueItemFacts facts(@NotNull GameItem row, @NotNull Related related) {
    GameItemTags itemTags = related.tags();
    P4kValueOrigins origins = row.getP4kValueOrigins();
    Manufacturer manufacturer = row.getManufacturer();
    ShipComponentClass itemClass = row.getItemClass();
    return new CatalogueItemFacts(
        row.getId(),
        row.getP4kUuid(),
        attested(origins, "class_name", row.getClassName()),
        attested(origins, "name", row.getName()),
        new CatalogueAttested<>(
            manufacturer == null ? null : manufacturer.getId(),
            originOf(origins, "manufacturer_id", manufacturer)),
        manufacturer == null ? null : manufacturer.getP4kUuid(),
        attested(origins, "wiki_type", row.getWikiType()),
        attested(origins, "wiki_sub_type", row.getWikiSubType()),
        attested(origins, "size_class", row.getSizeClass()),
        attested(origins, "grade", row.getGrade()),
        new CatalogueAttested<>(
            itemClass == null ? null : itemClass.name(),
            originOf(origins, "item_class", itemClass)),
        attested(origins, "mass", row.getMass()),
        row.getKind().name(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt(),
        row.getUexDeletedAt(),
        row.getScwikiDeletedAt(),
        row.getScwikiSyncedAt(),
        row.getUnobtainableSince(),
        related.stats(),
        related.loadout(),
        related.mounts(),
        related.ports(),
        itemTags == null ? List.of() : itemTags.getTags(),
        itemTags == null ? List.of() : itemTags.getRequiredTags(),
        itemTags == null ? P4kValueOrigin.ENCRYPTED : orEncrypted(itemTags.getP4kValueOrigin()));
  }

  /**
   * Reads every port the items' definitions declare, grouped by item, without the display names.
   *
   * @return the ports ordered by container and ordinal, by item id
   */
  @NotNull
  private Map<UUID, List<CatalogueItemPortFacts>> declaredPortsByItem() {
    Map<UUID, List<CatalogueItemPortFacts>> byItem = new HashMap<>();
    for (GameItemPort port : declaredPorts.findAll()) {
      byItem
          .computeIfAbsent(port.getGameItemId(), _ -> new ArrayList<>())
          .add(
              new CatalogueItemPortFacts(
                  port.getContainer(),
                  port.getOrdinal(),
                  port.getName(),
                  port.getMinSize(),
                  port.getMaxSize(),
                  port.getTypes(),
                  port.getFlags(),
                  port.getPortTags(),
                  port.getRequiredTags(),
                  orEncrypted(port.getP4kValueOrigin())));
    }
    byItem.replaceAll((_, owned) -> owned.stream().sorted(DECLARED_PORT_ORDER).toList());
    return byItem;
  }

  /**
   * Reads every item's stored tags.
   *
   * @return the tag rows by item id
   */
  @NotNull
  private Map<UUID, GameItemTags> tagsByItem() {
    Map<UUID, GameItemTags> byItem = new HashMap<>();
    tags.findAll().forEach(row -> byItem.put(row.getGameItemId(), row));
    return byItem;
  }

  /**
   * An item's rows in the tables beside {@code game_item}.
   *
   * @param stats its stat values, ordered
   * @param loadout its default loadout ports, ordered
   * @param mounts its default mounts, ordered
   * @param ports its declared ports, ordered
   * @param tags its tags, or {@code null} when none are stored
   */
  private record Related(
      @NotNull List<CatalogueItemStatValue> stats,
      @NotNull List<CatalogueLoadoutPortFacts> loadout,
      @NotNull List<CatalogueItemMountFacts> mounts,
      @NotNull List<CatalogueItemPortFacts> ports,
      @Nullable GameItemTags tags) {}

  /**
   * Pairs a column's stored value with its attested origin.
   *
   * @param origins the item's attestations
   * @param column the column name
   * @param stored the stored value
   * @param <T> the value's type
   * @return the value with its origin
   */
  @NotNull
  private static <T> CatalogueAttested<T> attested(
      @NotNull P4kValueOrigins origins, @NotNull String column, @Nullable T stored) {
    return new CatalogueAttested<>(stored, originOf(origins, column, stored));
  }

  /**
   * Returns a column's attested origin, fail-closed.
   *
   * @param origins the item's attestations
   * @param column the column name
   * @param stored the stored value; an entity counts by its id
   * @return the attested origin, {@link P4kValueOrigin#ENCRYPTED} when there is none
   */
  @NotNull
  private static P4kValueOrigin originOf(
      @NotNull P4kValueOrigins origins, @NotNull String column, @Nullable Object stored) {
    return orEncrypted(origins.originOf(column, stored));
  }

  /**
   * Reads a stored origin fail-closed.
   *
   * @param origin the stored origin
   * @return the origin, {@link P4kValueOrigin#ENCRYPTED} for {@code null}
   */
  @NotNull
  private static P4kValueOrigin orEncrypted(@Nullable P4kValueOrigin origin) {
    return origin == null ? P4kValueOrigin.ENCRYPTED : origin;
  }

  /**
   * Reads every stat value and item fact (REQ-P4K-111), grouped by item; an SC Wiki value counts as
   * encrypted, an item fact has the P4K as its source.
   *
   * @return the ordered stat values by item id
   */
  @NotNull
  private Map<UUID, List<CatalogueItemStatValue>> statsByItem() {
    Map<UUID, List<CatalogueItemStatValue>> byItem = new HashMap<>();
    items
        .findAllStats()
        .forEach(stat ->
            byItem.computeIfAbsent(stat.gameItemId(), _ -> new ArrayList<>()).add(statValue(stat)));
    items
        .findAllFacts()
        .forEach(fact ->
            byItem.computeIfAbsent(fact.gameItemId(), _ -> new ArrayList<>()).add(factValue(fact)));
    byItem.replaceAll((_, values) -> values.stream().sorted(STAT_ORDER).toList());
    return byItem;
  }

  /**
   * Maps a stored item fact to a stat value.
   *
   * @param fact the row
   * @return the value with the P4K as its source and the row's origin
   */
  @NotNull
  private static CatalogueItemStatValue factValue(@NotNull StoredItemFact fact) {
    return new CatalogueItemStatValue(
        fact.fact().name(), fact.value(), GameItemStatSource.P4K.name(), fact.p4kValueOrigin());
  }

  /**
   * Maps a stored stat row to its value.
   *
   * @param stat the row
   * @return the value with its origin
   */
  @NotNull
  private static CatalogueItemStatValue statValue(@NotNull StoredItemStat stat) {
    P4kValueOrigin origin =
        stat.source() == GameItemStatSource.P4K
            ? orEncrypted(stat.p4kValueOrigin())
            : P4kValueOrigin.ENCRYPTED;
    return new CatalogueItemStatValue(
        stat.property().name(), stat.baseValue(), stat.source().name(), origin);
  }

  /**
   * Reads every item-root port, grouped by owner, each with its path from the tree's root.
   *
   * @return the ports ordered by path, by owner item id
   */
  @NotNull
  private Map<UUID, List<CatalogueLoadoutPortFacts>> loadoutsByItem() {
    List<GameItemLoadoutPort> all = ports.findAll();
    Map<UUID, GameItemLoadoutPort> byId = new HashMap<>();
    all.forEach(port -> byId.put(port.getId(), port));
    Map<UUID, List<CatalogueLoadoutPortFacts>> byOwner = new HashMap<>();
    for (GameItemLoadoutPort port : all) {
      byOwner
          .computeIfAbsent(port.getOwnerItemId(), _ -> new ArrayList<>())
          .add(portFacts(port, pathOf(port, byId)));
    }
    byOwner.replaceAll((_, owned) ->
        owned.stream().sorted(Comparator.comparing(CatalogueLoadoutPortFacts::path)).toList());
    return byOwner;
  }

  /**
   * Joins the port names from the tree's root down to a port.
   *
   * @param port the port
   * @param byId every port by id
   * @return the path
   */
  @NotNull
  private static String pathOf(
      @NotNull GameItemLoadoutPort port, @NotNull Map<UUID, GameItemLoadoutPort> byId) {
    List<String> names = new ArrayList<>();
    GameItemLoadoutPort current = port;
    while (current != null) {
      names.addFirst(current.getName());
      UUID parentId = current.getParentId();
      current = parentId == null ? null : byId.get(parentId);
    }
    return String.join(PATH_SEPARATOR, names);
  }

  /**
   * Maps a port to its facts, leaving the display names behind.
   *
   * @param port the port
   * @param path its path
   * @return the facts
   */
  @NotNull
  private static CatalogueLoadoutPortFacts portFacts(
      @NotNull GameItemLoadoutPort port, @NotNull String path) {
    return new CatalogueLoadoutPortFacts(
        path,
        port.getMinSize(),
        port.getMaxSize(),
        port.getTypes(),
        port.getFlags(),
        port.getGameItemId(),
        port.getItemGuid(),
        orEncrypted(port.getP4kValueOrigin()));
  }

  /**
   * Reads every default mount, grouped by item.
   *
   * @return the mounts ordered by vehicle GUID text, by item id
   */
  @NotNull
  private Map<UUID, List<CatalogueItemMountFacts>> mountsByItem() {
    return mounts.findAllMounts().stream()
        .collect(
            Collectors.groupingBy(
                GameItemDefaultMountRepository.StoredMount::getGameItemId,
                Collectors.collectingAndThen(
                    Collectors.mapping(
                        mount ->
                            new CatalogueItemMountFacts(
                                mount.getVehicleGuid(),
                                mount.getEditableMounts(),
                                mount.getFixedMounts(),
                                orEncrypted(mount.getP4kValueOrigin())),
                        Collectors.toList()),
                    values -> values.stream().sorted(MOUNT_ORDER).toList())));
  }
}

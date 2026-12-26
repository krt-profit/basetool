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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's {@code shops} into {@code shop} (REQ-P4K-042, REQ-P4K-044): every record
 * with a key is matched by that key or added, the P4K's columns are mirrored onto it, its starmap
 * object is resolved by GUID, and the items of a stated item list replace the shop's item rows; a
 * shop whose source leaves the list out has no item rows. What the catalogue cannot read or does
 * not tell about keeps the stored value and the item rows without an attestation (REQ-P4K-003). An
 * APPLY attests the origin of each value it stores in {@code shop}, and each item row keeps the
 * origin of its GUID (REQ-P4K-085); a preview reports the same and writes nothing. Removing more
 * item rows than the mass guard allows needs the admin's override (REQ-P4K-012); the rows of a shop
 * the sweep stamped do not count. The terminal link is {@link P4kShopLinker}'s.
 */
@Component
@RequiredArgsConstructor
public class P4kShopReconciler {

  /** The kind this reconciler owns. */
  private static final P4kKind KIND = P4kKind.SHOP;

  /** The report field of the kind's closed value set, also its column. */
  private static final String KIND_FIELD = "kind";

  /** The column of the shop entity's CryGUID. */
  private static final String ENTITY_GUID = "entity_guid";

  /** The column of the shop entity's name. */
  private static final String ENTITY_NAME = "entity_name";

  /** The column of the registry's shop name. */
  private static final String REGISTRY_NAME = "registry_name";

  /** The column of the star system. */
  private static final String STAR_SYSTEM = "star_system";

  /** The column of the location container. */
  private static final String LOCATION_NAME = "location_name";

  /** The column of the brand folder. */
  private static final String BRAND = "brand";

  /** The column of the commodity-exchange flag. */
  private static final String COMMODITY_EXCHANGE = "commodity_exchange";

  /** The column of the inventory file's stem. */
  private static final String INVENTORY = "inventory";

  /** The column of the starmap object link. */
  private static final String STARMAP_OBJECT_ID = "starmap_object_id";

  /** The name of the item rows in the report. */
  private static final String SHOP_ITEMS = "shopItems";

  /** The report field of the item list. */
  private static final String ITEM_GUIDS = "itemGuids";

  /** The mirrored columns that name no other row. */
  private static final P4kMirroredFacts<P4kShopDto, Shop> FACTS =
      new P4kMirroredFacts<>(
          List.of(
              new Fact<>(
                  ENTITY_GUID,
                  Shop::getEntityGuid,
                  Shop::setEntityGuid,
                  record -> record.entityGuid().map(P4kGuids::parse)),
              new Fact<>(
                  ENTITY_NAME, Shop::getEntityName, Shop::setEntityName, P4kShopDto::entityName),
              new Fact<>(
                  REGISTRY_NAME,
                  Shop::getRegistryName,
                  Shop::setRegistryName,
                  P4kShopDto::registryName),
              new Fact<>(STAR_SYSTEM, Shop::getStarSystem, Shop::setStarSystem, P4kShopDto::system),
              new Fact<>(
                  LOCATION_NAME,
                  Shop::getLocationName,
                  Shop::setLocationName,
                  P4kShopDto::location),
              new Fact<>(
                  KIND_FIELD,
                  Shop::getKind,
                  Shop::setKind,
                  record ->
                      record.kind().resolve(raw -> P4kClosedSet.parse(P4kShopKind.class, raw))),
              new Fact<>(BRAND, Shop::getBrand, Shop::setBrand, P4kShopDto::brand),
              new Fact<>(
                  COMMODITY_EXCHANGE,
                  Shop::isCommodityExchange,
                  Shop::setCommodityExchange,
                  P4kShopReconciler::commodityExchange,
                  String::valueOf,
                  (origins, record, row) ->
                      origins.confirm(
                          COMMODITY_EXCHANGE,
                          row.isCommodityExchange(),
                          record.commodityExchange().value(),
                          record.commodityExchange().origin())),
              new Fact<>(
                  INVENTORY, Shop::getInventory, Shop::setInventory, P4kShopDto::inventory)));

  private final ShopRepository shopRepository;
  private final ShopItemRepository itemRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles every shop of the run; a key the catalogue repeats is read once. Items and starmap
   * objects must be reconciled first.
   *
   * @param records the catalogue's shops
   * @param head the catalogue's head
   * @param context the run
   * @return the shops of the run with their records, in catalogue order
   */
  @NotNull
  @Unmodifiable
  public List<Reconciled> reconcile(
      @NotNull List<P4kShopDto> records,
      @NotNull P4kCatalogueHead head,
      @NotNull P4kImportContext context) {
    Map<UUID, Shop> byGuid = new HashMap<>();
    shopRepository.findAll().forEach(s -> byGuid.put(s.getP4kUuid(), s));
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    P4kRowIds objects = P4kRowIds.load(entityManager, P4kKind.STARMAP_OBJECT, context);
    Map<UUID, Map<UUID, P4kValueOrigin>> storedItems = storedItems();
    Map<UUID, Set<UUID>> gone = new LinkedHashMap<>();
    Map<UUID, Set<UUID>> takenOff = new LinkedHashMap<>();
    Map<UUID, Map<@Nullable P4kValueOrigin, Set<UUID>>> reorigined = new LinkedHashMap<>();
    P4kMirroredFacts<P4kShopDto, Shop> place =
        new P4kMirroredFacts<>(
            List.of(
                new Fact<>(
                    STARMAP_OBJECT_ID,
                    Shop::getStarmapObjectId,
                    Shop::setStarmapObjectId,
                    record -> record.starmapObjectGuid().resolve(objects::id),
                    objects::label)));
    Map<UUID, Reconciled> run = new LinkedHashMap<>();
    for (P4kShopDto record : records) {
      String key = record.key();
      UUID guid = record.parsedGuid();
      if (key == null || guid == null || run.containsKey(guid)) {
        continue;
      }
      String rawKind = record.kind().value();
      if (rawKind != null && P4kClosedSet.isUnknown(P4kShopKind.class, rawKind)) {
        context.getReport().unknownValue(KIND, record, KIND_FIELD, rawKind);
      }
      if (record.itemList().gap() == P4kGap.UNREADABLE) {
        context.getReport().unreadable(KIND, record, ITEM_GUIDS);
      }
      Shop row = write(record, key, guid, place, byGuid, context);
      context.stamp(KIND, record, row, guid);
      run.put(guid, new Reconciled(record, row, afterRun(record, row, place, context)));
      Map<UUID, @Nullable P4kValueOrigin> current = storedItems.getOrDefault(row.getId(), Map.of());
      Map<UUID, @Nullable P4kValueOrigin> wanted =
          record.itemList().keepsStored()
              ? unattested(current.keySet())
              : itemOrigins(record, items);
      P4kLinkDiff<UUID> diff = P4kLinkDiff.of(wanted.keySet(), current.keySet());
      Set<UUID> corrected = takenOff(record, wanted.keySet(), items, context);
      Map<Boolean, Set<UUID>> removed =
          diff.removed().stream()
              .collect(Collectors.partitioningBy(corrected::contains, Collectors.toSet()));
      gone.put(row.getId(), removed.get(false));
      takenOff.put(row.getId(), removed.get(true));
      if (context.isApply()) {
        attest(record, row, place);
        diff.added()
            .forEach(itemId ->
                entityManager.persist(new ShopItem(row.getId(), itemId, wanted.get(itemId))));
        Map<@Nullable P4kValueOrigin, Set<UUID>> changed = changedOrigins(wanted, current);
        if (!changed.isEmpty()) {
          reorigined.put(row.getId(), changed);
        }
      }
    }
    byGuid.values().stream()
        .filter(shop -> shop.getP4kDeletedAt() != null && !run.containsKey(shop.getP4kUuid()))
        .forEach(shop -> storedItems.remove(shop.getId()));
    int known = storedItems.values().stream().mapToInt(Map::size).sum();
    int judged =
        run.values().stream()
            .filter(shop -> !shop.record().itemList().keepsStored())
            .mapToInt(shop -> storedItems.getOrDefault(shop.row().getId(), Map.of()).size())
            .sum();
    P4kTableSweep sweep = new P4kTableSweep(KIND, head, context);
    boolean removes =
        sweep.removesListed(
            SHOP_ITEMS,
            sweep.keepsUnlisted(KIND.getCatalogueField(), !records.isEmpty()),
            new P4kTableSweep.Rows(
                known, gone.values().stream().mapToInt(Set::size).sum(), known - judged));
    if (context.isApply()) {
      takenOff.forEach((shopId, itemIds) ->
          P4kLinkDiff.inChunks(
              List.copyOf(itemIds), chunk -> itemRepository.deleteLinks(shopId, chunk)));
      gone.forEach((shopId, itemIds) ->
          P4kLinkDiff.inChunks(
              List.copyOf(itemIds),
              chunk -> {
                if (removes) {
                  itemRepository.deleteLinks(shopId, chunk);
                } else {
                  itemRepository.setOrigin(shopId, null, chunk);
                }
              }));
      reorigined.forEach((shopId, byOrigin) ->
          byOrigin.forEach((origin, itemIds) ->
              P4kLinkDiff.inChunks(
                  List.copyOf(itemIds), chunk -> itemRepository.setOrigin(shopId, origin, chunk))));
      new P4kRowAttestations(entityManager, ShopItem.class, "shopId")
          .withdrawUnlisted(
              run.values().stream()
                  .map(shop -> shop.row().getId())
                  .collect(Collectors.toUnmodifiableSet()));
    }
    return List.copyOf(run.values());
  }

  /**
   * A shop of the run.
   *
   * @param record the record
   * @param row the stored or added shop
   * @param after the shop with the columns it holds after the run: the row itself in an APPLY, a
   *     copy in a preview
   */
  public record Reconciled(@NotNull P4kShopDto record, @NotNull Shop row, @NotNull Shop after) {}

  @NotNull
  private static Shop afterRun(
      @NotNull P4kShopDto record,
      @NotNull Shop row,
      @NotNull P4kMirroredFacts<P4kShopDto, Shop> place,
      @NotNull P4kImportContext context) {
    if (context.isApply()) {
      return row;
    }
    Shop after = new Shop();
    after.setP4kUuid(row.getP4kUuid());
    after.setShopKey(row.getShopKey());
    FACTS.copyMirrored(record, row, after);
    place.copyMirrored(record, row, after);
    return after;
  }

  /**
   * Writes one record onto its stored shop, or adds the shop.
   *
   * @param record the record
   * @param key its key
   * @param guid its GUID, derived from the key
   * @param place the column of the starmap object the shop sits at
   * @param byGuid every stored shop by GUID
   * @param context the run
   * @return the stored or added shop
   */
  @NotNull
  private Shop write(
      @NotNull P4kShopDto record,
      @NotNull String key,
      @NotNull UUID guid,
      @NotNull P4kMirroredFacts<P4kShopDto, Shop> place,
      @NotNull Map<UUID, Shop> byGuid,
      @NotNull P4kImportContext context) {
    Shop row = byGuid.get(guid);
    if (row == null) {
      Shop added = new Shop();
      added.setP4kUuid(guid);
      added.setShopKey(key);
      P4kRowWriter writer = P4kRowWriter.forNewRow(context, KIND, record);
      FACTS.mirror(record, added, writer);
      place.mirror(record, added, writer);
      context.getReport().added(KIND, record);
      if (context.isApply()) {
        shopRepository.save(added);
      }
      return added;
    }
    P4kRowWriter writer = new P4kRowWriter(context, KIND, record);
    FACTS.mirror(record, row, writer);
    place.mirror(record, row, writer);
    context.getReport().matched(KIND, writer.isChanged());
    return row;
  }

  /**
   * Attests the origin of each column that holds the value the record states for it, and removes
   * the attestation of each that holds another (REQ-P4K-085). A commodity-exchange flag the record
   * leaves unstated is stored as {@code false} but stated by nobody, so it keeps no origin.
   *
   * @param record the record
   * @param row the shop after the run's writes
   * @param place the column of the starmap object the shop sits at
   */
  private static void attest(
      @NotNull P4kShopDto record,
      @NotNull Shop row,
      @NotNull P4kMirroredFacts<P4kShopDto, Shop> place) {
    P4kValueOrigins origins =
        row.getP4kValueOrigins()
            .confirm("shop_key", row.getShopKey(), record.key(), record.keyOrigin());
    row.setP4kValueOrigins(place.attest(FACTS.attest(origins, record, row), record, row));
  }

  /**
   * Resolves the items of a record's item list with the origin of each GUID; a GUID without a
   * {@code game_item} row is skipped, and an item two GUIDs name takes the stricter origin.
   *
   * @param record the record
   * @param items the items by GUID
   * @return the origin per item id, empty for an empty list and one the source leaves out
   */
  @NotNull
  private static Map<UUID, P4kValueOrigin> itemOrigins(
      @NotNull P4kShopDto record, @NotNull P4kRowIds items) {
    Map<UUID, P4kValueOrigin> origins = new HashMap<>();
    List<P4kSourced<String>> guids = record.itemGuids().value();
    if (guids != null) {
      for (P4kSourced<String> guid : guids) {
        UUID id = items.id(guid.value());
        if (id != null) {
          origins.merge(id, guid.origin(), P4kValueOrigin::and);
        }
      }
    }
    return origins;
  }

  /**
   * Lists the items a correction takes off a shop's list, which neither count for the mass guard
   * nor stay behind it (REQ-P4K-092).
   *
   * @param record the corrected record
   * @param wanted the item ids of its list
   * @param items the items by GUID
   * @param context the run
   * @return the ids of the items only the uncorrected list names
   */
  @NotNull
  private static Set<UUID> takenOff(
      @NotNull P4kShopDto record,
      @NotNull Set<UUID> wanted,
      @NotNull P4kRowIds items,
      @NotNull P4kImportContext context) {
    if (!(context.corrections(KIND, record.guid()).raw() instanceof P4kShopDto raw)) {
      return Set.of();
    }
    return itemOrigins(raw, items).keySet().stream()
        .filter(id -> !wanted.contains(id))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Keeps links without an attestation.
   *
   * @param itemIds the linked item ids
   * @return {@code null} as the origin of each
   */
  @NotNull
  private static Map<UUID, @Nullable P4kValueOrigin> unattested(@NotNull Set<UUID> itemIds) {
    Map<UUID, @Nullable P4kValueOrigin> origins = new HashMap<>();
    itemIds.forEach(id -> origins.put(id, null));
    return origins;
  }

  /**
   * Reads whether a shop is a commodity exchange.
   *
   * @param record the record
   * @return the flag, {@code false} for one the source leaves out
   */
  @NotNull
  private static P4kSourced<Boolean> commodityExchange(@NotNull P4kShopDto record) {
    P4kSourced<Boolean> stated = record.commodityExchange();
    return stated.gap() == P4kGap.UNSTATED
        ? new P4kSourced<>(false, P4kValueOrigin.ENCRYPTED)
        : stated;
  }

  /**
   * Groups the kept links whose stored origin differs from the wanted one by the wanted origin.
   *
   * @param wanted the origin per item the shop is to have, {@code null} for an unattested link
   * @param current the stored origin per linked item, {@code null} for an unattested link
   * @return the items to update per origin, empty when every kept link holds its origin
   */
  @NotNull
  private static Map<@Nullable P4kValueOrigin, Set<UUID>> changedOrigins(
      @NotNull Map<UUID, @Nullable P4kValueOrigin> wanted,
      @NotNull Map<UUID, @Nullable P4kValueOrigin> current) {
    Map<@Nullable P4kValueOrigin, Set<UUID>> changed = new HashMap<>();
    wanted.forEach((itemId, origin) -> {
      if (current.containsKey(itemId) && current.get(itemId) != origin) {
        changed.computeIfAbsent(origin, _ -> new HashSet<>()).add(itemId);
      }
    });
    return changed;
  }

  /**
   * Reads the stored item links with their origins, grouped by shop.
   *
   * @return the origin per linked item id per shop, {@code null} for an unattested link
   */
  @NotNull
  private Map<UUID, Map<UUID, P4kValueOrigin>> storedItems() {
    Map<UUID, Map<UUID, P4kValueOrigin>> stored = new HashMap<>();
    for (ShopItemRepository.ShopItemLink link : itemRepository.findAllLinks()) {
      stored
          .computeIfAbsent(link.getShopId(), _ -> new HashMap<>())
          .put(link.getGameItemId(), link.getP4kValueOrigin());
    }
    return stored;
  }
}

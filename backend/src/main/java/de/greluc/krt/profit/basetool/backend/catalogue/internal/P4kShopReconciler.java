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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's {@code shops} into {@code shop} (REQ-P4K-042, REQ-P4K-044): every record
 * with a key is matched by that key or added, the P4K's columns are mirrored onto it, its starmap
 * object is resolved by GUID, and the items of a known item list replace the shop's item rows. A
 * {@code null} list is unknown, so the shop keeps no item rows. An APPLY attests the origin of each
 * value it stores in {@code shop}, and each item row keeps the origin of its GUID (REQ-P4K-085); a
 * preview reports the same and writes nothing. The terminal link is {@link P4kShopLinker}'s.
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

  private final ShopRepository shopRepository;
  private final ShopItemRepository itemRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles every shop of the run; a key the catalogue repeats is read once. Items and starmap
   * objects must be reconciled first.
   *
   * @param records the catalogue's shops
   * @param context the run
   * @return the shops of the run with their records, in catalogue order
   */
  @NotNull
  @Unmodifiable
  public List<Reconciled> reconcile(
      @NotNull List<P4kShopDto> records, @NotNull P4kImportContext context) {
    Map<UUID, Shop> byGuid = new HashMap<>();
    shopRepository.findAll().forEach(s -> byGuid.put(s.getP4kUuid(), s));
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    P4kRowIds objects = P4kRowIds.load(entityManager, P4kKind.STARMAP_OBJECT, context);
    Map<UUID, Map<UUID, P4kValueOrigin>> storedItems = context.isApply() ? storedItems() : Map.of();
    Map<UUID, Set<UUID>> gone = new LinkedHashMap<>();
    Map<UUID, Map<P4kValueOrigin, Set<UUID>>> reorigined = new LinkedHashMap<>();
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
      UUID objectId = objects.id(record.starmapObjectGuid().value());
      Shop row = write(record, key, guid, objectId, byGuid, context);
      context.stamp(KIND, record, row, guid);
      run.put(guid, new Reconciled(record, row));
      if (context.isApply()) {
        attest(record, row, objectId);
        Map<UUID, P4kValueOrigin> wanted = itemOrigins(record, items);
        Map<UUID, P4kValueOrigin> current = storedItems.getOrDefault(row.getId(), Map.of());
        P4kLinkDiff<UUID> diff = P4kLinkDiff.of(wanted.keySet(), current.keySet());
        if (!diff.removed().isEmpty()) {
          gone.put(row.getId(), diff.removed());
        }
        diff.added()
            .forEach(itemId ->
                entityManager.persist(new ShopItem(row.getId(), itemId, wanted.get(itemId))));
        Map<P4kValueOrigin, Set<UUID>> changed = changedOrigins(wanted, current);
        if (!changed.isEmpty()) {
          reorigined.put(row.getId(), changed);
        }
      }
    }
    gone.forEach((shopId, itemIds) ->
        P4kLinkDiff.inChunks(
            List.copyOf(itemIds), chunk -> itemRepository.deleteLinks(shopId, chunk)));
    reorigined.forEach((shopId, byOrigin) ->
        byOrigin.forEach((origin, itemIds) ->
            P4kLinkDiff.inChunks(
                List.copyOf(itemIds), chunk -> itemRepository.setOrigin(shopId, origin, chunk))));
    return List.copyOf(run.values());
  }

  /**
   * A shop of the run.
   *
   * @param record the record
   * @param row the stored or added shop
   */
  public record Reconciled(@NotNull P4kShopDto record, @NotNull Shop row) {}

  /**
   * Writes one record onto its stored shop, or adds the shop.
   *
   * @param record the record
   * @param key its key
   * @param guid its GUID, derived from the key
   * @param objectId the starmap object the record names, or {@code null}
   * @param byGuid every stored shop by GUID
   * @param context the run
   * @return the stored or added shop
   */
  @NotNull
  private Shop write(
      @NotNull P4kShopDto record,
      @NotNull String key,
      @NotNull UUID guid,
      @Nullable UUID objectId,
      @NotNull Map<UUID, Shop> byGuid,
      @NotNull P4kImportContext context) {
    Shop row = byGuid.get(guid);
    if (row == null) {
      Shop added = new Shop();
      added.setP4kUuid(guid);
      added.setShopKey(key);
      copy(record, objectId, added);
      context.getReport().added(KIND, record);
      if (context.isApply()) {
        shopRepository.save(added);
      }
      return added;
    }
    P4kRowWriter writer = new P4kRowWriter(context, KIND, record);
    writer.mirror(ENTITY_GUID, row.getEntityGuid(), record.parsedEntityGuid(), row::setEntityGuid);
    writer.mirror(
        ENTITY_NAME, row.getEntityName(), record.entityName().value(), row::setEntityName);
    writer.mirror(
        REGISTRY_NAME, row.getRegistryName(), record.registryName().value(), row::setRegistryName);
    writer.mirror(STAR_SYSTEM, row.getStarSystem(), record.system().value(), row::setStarSystem);
    writer.mirror(
        LOCATION_NAME, row.getLocationName(), record.location().value(), row::setLocationName);
    writer.mirror(KIND_FIELD, row.getKind(), kindOf(record), row::setKind);
    writer.mirror(BRAND, row.getBrand(), record.brand().value(), row::setBrand);
    writer.mirror(
        COMMODITY_EXCHANGE,
        row.isCommodityExchange(),
        Boolean.TRUE.equals(record.commodityExchange().value()),
        row::setCommodityExchange);
    writer.mirror(INVENTORY, row.getInventory(), record.inventory().value(), row::setInventory);
    writer.mirror(STARMAP_OBJECT_ID, row.getStarmapObjectId(), objectId, row::setStarmapObjectId);
    context.getReport().matched(KIND, writer.isChanged());
    return row;
  }

  /**
   * Copies a record's values onto an added shop.
   *
   * @param record the record
   * @param objectId the starmap object the record names, or {@code null}
   * @param row the added shop
   */
  private static void copy(@NotNull P4kShopDto record, @Nullable UUID objectId, @NotNull Shop row) {
    row.setEntityGuid(record.parsedEntityGuid());
    row.setEntityName(record.entityName().value());
    row.setRegistryName(record.registryName().value());
    row.setStarSystem(record.system().value());
    row.setLocationName(record.location().value());
    row.setKind(kindOf(record));
    row.setBrand(record.brand().value());
    row.setCommodityExchange(Boolean.TRUE.equals(record.commodityExchange().value()));
    row.setInventory(record.inventory().value());
    row.setStarmapObjectId(objectId);
  }

  /**
   * Attests the origin of each column that holds the value the record states for it, and removes
   * the attestation of each that holds another (REQ-P4K-085). A commodity-exchange flag the record
   * leaves unstated is stored as {@code false} but stated by nobody, so it keeps no origin.
   *
   * @param record the record
   * @param row the shop after the run's writes
   * @param objectId the starmap object the record names, or {@code null}
   */
  private static void attest(
      @NotNull P4kShopDto record, @NotNull Shop row, @Nullable UUID objectId) {
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm("shop_key", row.getShopKey(), record.key(), record.keyOrigin())
            .confirm(
                ENTITY_GUID,
                row.getEntityGuid(),
                record.parsedEntityGuid(),
                record.entityGuid().origin())
            .confirm(
                ENTITY_NAME,
                row.getEntityName(),
                record.entityName().value(),
                record.entityName().origin())
            .confirm(
                REGISTRY_NAME,
                row.getRegistryName(),
                record.registryName().value(),
                record.registryName().origin())
            .confirm(
                STAR_SYSTEM, row.getStarSystem(), record.system().value(), record.system().origin())
            .confirm(
                LOCATION_NAME,
                row.getLocationName(),
                record.location().value(),
                record.location().origin())
            .confirm(KIND_FIELD, row.getKind(), kindOf(record), record.kind().origin())
            .confirm(BRAND, row.getBrand(), record.brand().value(), record.brand().origin())
            .confirm(
                COMMODITY_EXCHANGE,
                row.isCommodityExchange(),
                record.commodityExchange().value(),
                record.commodityExchange().origin())
            .confirm(
                INVENTORY,
                row.getInventory(),
                record.inventory().value(),
                record.inventory().origin())
            .confirm(
                STARMAP_OBJECT_ID,
                row.getStarmapObjectId(),
                objectId,
                record.starmapObjectGuid().origin()));
  }

  /**
   * Reads a record's kind.
   *
   * @param record the record
   * @return the kind, or {@code null} when absent or unknown (REQ-P4K-003)
   */
  @Nullable
  private static P4kShopKind kindOf(@NotNull P4kShopDto record) {
    return P4kClosedSet.parse(P4kShopKind.class, record.kind().value());
  }

  /**
   * Resolves the items of a record's item list with the origin of each GUID; a GUID without a
   * {@code game_item} row is skipped, and an item two GUIDs name takes the stricter origin.
   *
   * @param record the record
   * @param items the items by GUID
   * @return the origin per item id, empty for an unknown or empty list
   */
  @NotNull
  private static Map<UUID, P4kValueOrigin> itemOrigins(
      @NotNull P4kShopDto record, @NotNull P4kRowIds items) {
    Map<UUID, P4kValueOrigin> origins = new HashMap<>();
    if (record.itemGuids() != null) {
      for (P4kSourced<String> guid : record.itemGuids()) {
        UUID id = items.id(guid.value());
        if (id != null) {
          origins.merge(id, guid.origin(), P4kValueOrigin::and);
        }
      }
    }
    return origins;
  }

  /**
   * Groups the kept links whose stored origin differs from the wanted one by the wanted origin.
   *
   * @param wanted the origin per item the list names
   * @param current the stored origin per linked item, {@code null} for an unattested link
   * @return the items to update per origin, empty when every kept link holds its origin
   */
  @NotNull
  private static Map<P4kValueOrigin, Set<UUID>> changedOrigins(
      @NotNull Map<UUID, P4kValueOrigin> wanted, @NotNull Map<UUID, P4kValueOrigin> current) {
    Map<P4kValueOrigin, Set<UUID>> changed = new EnumMap<>(P4kValueOrigin.class);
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

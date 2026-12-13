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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A shop of the catalogue, with the fields the import writes or links the shop by. Its identity is
 * {@code key}, so the GUID the shared P4K machinery keys it by is a name-based UUID of the key. Its
 * names are names of containers and entities, no game text. Each stored value keeps its origin
 * (REQ-P4K-085).
 *
 * @param key the identity: the comma-separated CryGUID chain down to the shop entity
 * @param keyOrigin the origin of the key
 * @param entityGuid the CryGUID of the shop entity, shared by every placement of a shop module
 * @param system the star system whose registry holds the shop, e.g. {@code stanton}
 * @param entityName the name of the shop entity, e.g. {@code SCShop_CommEx_TDD_NewBabbage}
 * @param registryName the registry's shop name
 * @param location the location container the starmap link goes by
 * @param starmapObjectGuid the GUID of the starmap object at the location
 * @param kind the kind, a closed set read through {@link P4kShopKind}
 * @param brand the brand folder
 * @param commodityExchange whether the shop is a commodity exchange or terminal
 * @param inventory the stem of the inventory file, absent while the item list is unknown
 * @param itemGuids the item GUIDs of the inventory file, each with the origin of its own cell;
 *     {@code null} exactly when unknown
 * @param containers the names of the containers from the system root down to the one holding the
 *     shop, or {@code null}
 */
public record P4kShopDto(
    @Nullable String key,
    @NotNull P4kValueOrigin keyOrigin,
    @NotNull P4kSourced<String> entityGuid,
    @NotNull P4kSourced<String> system,
    @NotNull P4kSourced<String> entityName,
    @NotNull P4kSourced<String> registryName,
    @NotNull P4kSourced<String> location,
    @NotNull P4kSourced<String> starmapObjectGuid,
    @NotNull P4kSourced<String> kind,
    @NotNull P4kSourced<String> brand,
    @NotNull P4kSourced<Boolean> commodityExchange,
    @NotNull P4kSourced<String> inventory,
    @Nullable List<P4kSourced<String>> itemGuids,
    @Nullable List<String> containers)
    implements P4kRecord {

  /** Prefixes the key a shop's GUID is derived from. */
  private static final String GUID_PREFIX = "p4k-shop:";

  /**
   * Derives the GUID the P4K machinery keys a shop by.
   *
   * @param key the shop's key
   * @return a name-based UUID of the lower-case key
   */
  @Contract(pure = true)
  @NotNull
  public static UUID guidOf(@NotNull String key) {
    return UUID.nameUUIDFromBytes(
        (GUID_PREFIX + key.strip().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Returns the GUID derived from the key.
   *
   * @return the GUID text, or {@code null} without a key
   */
  @Override
  @Nullable
  public String guid() {
    return key == null || key.isBlank() ? null : guidOf(key).toString();
  }

  /**
   * Returns the entity name, which stands in for a class name.
   *
   * @return the entity name, or {@code null}
   */
  @Override
  @Nullable
  public String className() {
    return entityName.value();
  }

  /**
   * Returns no record path: a shop is a registry entry, no Record.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public String recordPath() {
    return null;
  }

  /**
   * Returns no localised name: a shop carries none.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }

  /**
   * Returns the registry name, else the entity name, which a report row names the shop by.
   *
   * @return the name, or {@code null}
   */
  @Override
  @Nullable
  public String reportName() {
    String registry = registryName.value();
    return registry == null || registry.isBlank() ? entityName.value() : registry;
  }

  /**
   * Parses {@link #entityGuid()}.
   *
   * @return the GUID, or {@code null} when absent or not a UUID
   */
  @Nullable
  public UUID parsedEntityGuid() {
    return P4kGuids.parse(entityGuid.value());
  }

  /**
   * Whether the shop's item list is known: the catalogue writes {@code null} for an unknown list,
   * which never means "sells nothing".
   *
   * @return {@code true} when {@link #itemGuids()} is a list, an empty one included
   */
  public boolean hasItemList() {
    return itemGuids != null;
  }
}

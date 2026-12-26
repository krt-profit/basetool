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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the ship type of a pledge-dataset entry (REQ-P4K-087). The first step with a hit decides: a
 * stored RSI identity of the entry's RSI ship id; else the rows whose UEX store URL ends in the
 * entry's slug; else the rows whose name, with or without its manufacturer word, is the entry's
 * short store name.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kPledgeMatcher {

  /** The row holding each stored RSI ship id. */
  @NotNull private final Map<Integer, ShipType> byRsiId;

  /** The rows per lower-cased slug of their UEX store URL. */
  @NotNull private final Map<String, List<ShipType>> bySlug;

  /** The rows per name key without the manufacturer word. */
  @NotNull private final Map<String, List<ShipType>> byShortName;

  /** The manufacturer words the name keys drop. */
  @NotNull private final ShipManufacturerWords words;

  /**
   * Indexes the stored ship types and their RSI identities.
   *
   * @param rows the stored ship types
   * @param identities their RSI identities
   * @param name reads a row's name within the run
   * @param words the manufacturer words the name keys drop
   * @return the matcher
   */
  @NotNull
  static P4kPledgeMatcher of(
      @NotNull Collection<ShipType> rows,
      @NotNull Collection<ShipTypeRsiIdentity> identities,
      @NotNull Function<ShipType, String> name,
      @NotNull ShipManufacturerWords words) {
    Map<UUID, ShipType> byId = new HashMap<>();
    Map<String, List<ShipType>> bySlug = new HashMap<>();
    Map<String, List<ShipType>> byShortName = new HashMap<>();
    for (ShipType row : rows) {
      byId.put(row.getId(), row);
      String slug = P4kShipStoreSlugCheck.storeSlug(row.getUrlStore());
      if (slug != null) {
        bySlug.computeIfAbsent(slug, _ -> new ArrayList<>()).add(row);
      }
      String shortName = words.shortKey(name.apply(row));
      if (!shortName.isEmpty()) {
        byShortName.computeIfAbsent(shortName, _ -> new ArrayList<>()).add(row);
      }
    }
    Map<Integer, ShipType> byRsiId = new HashMap<>();
    for (ShipTypeRsiIdentity identity : identities) {
      ShipType row = byId.get(identity.getShipTypeId());
      if (row != null) {
        byRsiId.put(identity.getRsiId(), row);
      }
    }
    return new P4kPledgeMatcher(byRsiId, bySlug, byShortName, words);
  }

  /**
   * Finds the row of an entry.
   *
   * @param entry the dataset entry
   * @return one row with the key that found it, several rows, or none
   */
  @NotNull
  Found find(@NotNull P4kShipStorePledge entry) {
    ShipType byId = entry.rsiId() == null ? null : byRsiId.get(entry.rsiId());
    if (byId != null) {
      return new One(byId, P4kPledgeMatchKey.RSI_ID);
    }
    String slug = entry.slug() == null ? null : entry.slug().strip().toLowerCase(Locale.ROOT);
    Found found = step(slug == null ? null : bySlug.get(slug), P4kPledgeMatchKey.SLUG);
    if (found != null) {
      return found;
    }
    found = step(byShortName.get(words.shortKey(entry.storeName())), P4kPledgeMatchKey.STORE_NAME);
    return found != null ? found : new None();
  }

  /**
   * Returns the outcome of one step.
   *
   * @param rows the rows the step found, or {@code null}
   * @param key the step's key
   * @return one row, several, or {@code null} when the step found none
   */
  @Nullable
  private static Found step(@Nullable List<ShipType> rows, @NotNull P4kPledgeMatchKey key) {
    if (rows == null || rows.isEmpty()) {
      return null;
    }
    return rows.size() == 1 ? new One(rows.getFirst(), key) : new Several(List.copyOf(rows), key);
  }

  /** What one entry found. */
  sealed interface Found permits One, Several, None {}

  /**
   * One row.
   *
   * @param row the row
   * @param key the key that found it
   */
  record One(@NotNull ShipType row, @NotNull P4kPledgeMatchKey key) implements Found {}

  /**
   * Several rows of one key.
   *
   * @param rows the rows the key found
   * @param key the key that found them
   */
  record Several(@NotNull @Unmodifiable List<ShipType> rows, @NotNull P4kPledgeMatchKey key)
      implements Found {}

  /** No row. */
  record None() implements Found {}
}

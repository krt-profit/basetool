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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Finds the items a player can obtain: those a shop sells and those a blueprint produces. Where the
 * catalogue does not tell what a shop sells or a blueprint produces, and an APPLY therefore keeps
 * what is stored, the stored item counts (REQ-P4K-003).
 */
@Component
@RequiredArgsConstructor
class P4kObtainableItems {

  /** The stored items of the shops, by the GUID of the shop. */
  private static final String SOLD =
      "SELECT s.p4kUuid AS source, s.p4kDeletedAt AS deletedAt, i.p4kUuid AS item"
          + " FROM ShopItem si JOIN Shop s ON s.id = si.shopId"
          + " JOIN GameItem i ON i.id = si.gameItemId WHERE i.p4kUuid IS NOT NULL";

  /** The stored products of the blueprints, by the GUID of the blueprint. */
  private static final String PRODUCED =
      "SELECT b.p4kUuid AS source, b.p4kDeletedAt AS deletedAt, b.producedItemGuid AS item"
          + " FROM Blueprint b WHERE b.p4kUuid IS NOT NULL AND b.producedItemGuid IS NOT NULL";

  private final EntityManager entityManager;

  /**
   * Collects the items a player can obtain.
   *
   * @param catalogue the catalogue
   * @return their GUIDs
   */
  @NotNull
  @Unmodifiable
  Set<UUID> of(@NotNull P4kCatalogue catalogue) {
    Stream<UUID> sold =
        catalogue.shops().stream()
            .map(shop -> shop.itemGuids().value())
            .filter(Objects::nonNull)
            .flatMap(List::stream)
            .map(guid -> P4kGuids.parse(guid.value()));
    Stream<UUID> produced =
        catalogue.blueprints().stream()
            .map(blueprint -> P4kGuids.parse(blueprint.producedItemGuid().value()));
    Stream<UUID> stored =
        Stream.concat(
            stored(
                SOLD,
                catalogue.shops(),
                shop -> shop.itemList().keepsStored(),
                catalogue.head().isComplete(P4kKind.SHOP)),
            stored(
                PRODUCED,
                catalogue.blueprints(),
                blueprint -> blueprint.producedItemGuid().keepsStored(),
                catalogue.head().isComplete(P4kKind.BLUEPRINT)));
    return Stream.concat(Stream.concat(sold, produced), stored)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Reads the stored items of the shops or blueprints whose items the run keeps: of the listed ones
   * the catalogue does not tell them of, and of the unlisted ones it may have left out.
   *
   * @param query reads the stored items by their source
   * @param records the listed shops or blueprints
   * @param keeps tells whether the run keeps the stored items of a listed one
   * @param complete whether the catalogue lists every one
   * @param <R> the record type
   * @return the GUIDs of the items
   */
  @NotNull
  private <R extends P4kRecord> Stream<UUID> stored(
      @NotNull String query,
      @NotNull List<R> records,
      @NotNull Predicate<R> keeps,
      boolean complete) {
    Set<UUID> kept = new HashSet<>();
    Set<UUID> listed = new HashSet<>();
    for (R source : records) {
      UUID guid = source.parsedGuid();
      if (guid != null) {
        listed.add(guid);
        if (keeps.test(source)) {
          kept.add(guid);
        }
      }
    }
    if (kept.isEmpty() && complete) {
      return Stream.empty();
    }
    return entityManager.createQuery(query, Tuple.class).getResultList().stream()
        .filter(row -> {
          UUID source = row.get("source", UUID.class);
          boolean mayBeLeftOut =
              !complete && !listed.contains(source) && row.get("deletedAt") == null;
          return kept.contains(source) || mayBeLeftOut;
        })
        .map(row -> row.get("item", UUID.class));
  }
}

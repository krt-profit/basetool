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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_tags} in step with the tags of the catalogue's item attachments
 * (REQ-P4K-102). An APPLY replaces the row of each listed item whose tags or their origin changed,
 * keeps the row of a listed item whose definition does not state its tags, and a complete item kind
 * also removes the rows of items it no longer lists. A preview writes nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kItemTagReconciler {

  private final GameItemTagsRepository tagsRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the item tags of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    if (!context.isApply()) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, GameItemTags> stored = storedTags();
    Set<UUID> listed = new HashSet<>();
    List<UUID> outdated = new ArrayList<>();
    List<GameItemTags> fresh = new ArrayList<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      P4kItemTags tags = item.tags();
      if (itemId == null || !listed.add(itemId) || tags == null) {
        continue;
      }
      GameItemTags current = stored.get(itemId);
      if (current != null && holds(current, tags)) {
        continue;
      }
      if (current != null) {
        outdated.add(itemId);
      }
      fresh.add(new GameItemTags(itemId, tags.tags(), tags.requiredTags(), tags.origin()));
    }
    if (catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty()) {
      stored.keySet().stream().filter(itemId -> !listed.contains(itemId)).forEach(outdated::add);
    }
    P4kLinkDiff.inChunks(outdated, tagsRepository::deleteByItems);
    P4kRowBatches.persist(entityManager, fresh);
    log.info(
        "P4K item tags stored: rows of {} items deleted, {} rows written",
        outdated.size(),
        fresh.size());
  }

  /**
   * Reads the stored rows, detached, so the run's later flushes do not check them.
   *
   * @return the rows by item
   */
  @NotNull
  private Map<UUID, GameItemTags> storedTags() {
    Map<UUID, GameItemTags> stored = new HashMap<>();
    for (GameItemTags row : tagsRepository.findAll()) {
      entityManager.detach(row);
      stored.put(row.getGameItemId(), row);
    }
    return stored;
  }

  /**
   * Tells whether a stored row holds the catalogue's tags with their origin.
   *
   * @param row the stored row
   * @param tags the catalogue's tags
   * @return {@code true} when both tag lists and the origin are equal
   */
  private static boolean holds(@NotNull GameItemTags row, @NotNull P4kItemTags tags) {
    return tags.tags().equals(row.getTags())
        && tags.requiredTags().equals(row.getRequiredTags())
        && tags.origin() == row.getP4kValueOrigin();
  }
}

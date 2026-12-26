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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_tags} in step with the tags of the catalogue's item attachments
 * (REQ-P4K-102). An APPLY replaces the row of each listed item whose tags or their origin changed,
 * keeps the row of a listed item whose definition does not state its tags, and a complete item kind
 * also removes the rows of items it no longer lists. A preview writes nothing.
 */
@Component
class P4kItemTagReconciler extends P4kItemRowReconciler<GameItemTags, P4kItemTags> {

  /** The name of the table in the report; the catalogue states no completeness of its own. */
  static final String DATASET = "itemTags";

  /**
   * Wires the reconciler to its table.
   *
   * @param tagsRepository the stored tags
   * @param entityManager the run's entity manager
   */
  P4kItemTagReconciler(
      @NotNull GameItemTagsRepository tagsRepository, @NotNull EntityManager entityManager) {
    super(GameItemTags.class, tagsRepository, entityManager, DATASET);
  }

  /**
   * Lets every APPLY write: an item whose definition does not state its tags keeps its row.
   *
   * @param head the catalogue's head
   * @return {@code true}
   */
  @Override
  boolean listsEveryValue(@NotNull P4kCatalogueHead head) {
    return true;
  }

  /**
   * Reads an item's tags; an item without stated tags is unknown.
   *
   * @param item the catalogue's item
   * @return the tags, or an unknown value that reports them when the catalogue cannot read them
   */
  @Override
  @NotNull
  P4kItemReading<P4kItemTags> read(@NotNull P4kItemDto item) {
    P4kSourced<P4kItemTags> tags = item.tags();
    if (tags.value() != null) {
      return new P4kItemReading.Stated<>(tags.value());
    }
    return new P4kItemReading.Unknown<>(
        tags.gap() == P4kGap.UNREADABLE ? Set.of("tags") : Set.of());
  }

  @Override
  @NotNull
  UUID itemId(@NotNull GameItemTags row) {
    return row.getGameItemId();
  }

  @Override
  boolean holds(@NotNull GameItemTags row, @NotNull P4kItemTags tags) {
    return tags.tags().equals(row.getTags())
        && tags.requiredTags().equals(row.getRequiredTags())
        && tags.origin() == row.getP4kValueOrigin();
  }

  @Override
  @NotNull
  GameItemTags create(@NotNull UUID itemId, @NotNull P4kItemTags tags) {
    return new GameItemTags(itemId, tags.tags(), tags.requiredTags(), tags.origin());
  }
}

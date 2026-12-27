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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKeys;
import jakarta.persistence.EntityManager;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Stores the catalogue's loadouts as port trees (REQ-P4K-040, REQ-P4K-101), each port with its
 * origin (REQ-P4K-085): the tree of every listed ship type and of every listed item, rewritten only
 * when its digest differs from the stored one or none is stored. A complete loadouts kind also
 * removes the trees of ship types it no longer lists, and complete item loadouts those of items; an
 * empty pass removes nothing. The loadouts are streamed one at a time and each tree leaves the
 * persistence context once written, so the kind never sits in memory as a whole.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kLoadoutReconciler {

  private final ShipTypeLoadoutPortRepository portRepository;
  private final ShipTypeLoadoutDigestRepository digestRepository;
  private final GameItemLoadoutPortRepository itemPortRepository;
  private final GameItemLoadoutDigestRepository itemDigestRepository;
  private final P4kFactoryPartReconciler factoryPartReconciler;
  private final EntityManager entityManager;

  /**
   * Streams the loadouts of a catalogue.
   *
   * @see P4kLoadoutReconciler#reconcile
   */
  @FunctionalInterface
  interface LoadoutStream {

    /**
     * Hands every loadout of the catalogue to an action, one at a time.
     *
     * @param action receives each loadout
     */
    void forEach(@NotNull Consumer<P4kLoadoutDto> action);
  }

  /**
   * Stores the ship and item loadouts of a run and what is stated about the factory parts that are
   * no item (REQ-P4K-123); items and ships must be reconciled first. A preview reports the loadouts
   * and writes nothing; an APPLY writes only the trees whose digest changed.
   *
   * @param loadouts the catalogue's loadouts
   * @param catalogue the catalogue, for the owners' identifiers, the texts and the completeness
   * @param context the run
   */
  void reconcile(
      @NotNull LoadoutStream loadouts,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    ShipLoadoutTrees ships =
        new ShipLoadoutTrees(
            P4kRowIds.load(entityManager, P4kKind.SHIP, context),
            items,
            catalogue.ships(),
            catalogue.gameTexts(),
            context,
            entityManager,
            portRepository,
            digestRepository);
    ItemLoadoutTrees itemTrees =
        new ItemLoadoutTrees(
            items,
            catalogue.items(),
            catalogue.gameTexts(),
            context,
            entityManager,
            itemPortRepository,
            itemDigestRepository);
    P4kMountedParts mounted = new P4kMountedParts(catalogue.ships(), catalogue.items(), items);
    P4kUnreadKeys unread = new P4kUnreadKeys();
    loadouts.forEach(loadout -> {
      watchKeys(loadout, unread);
      if (loadout.isShip()) {
        ships.accept(loadout);
      } else if (loadout.isItem()) {
        itemTrees.accept(loadout);
      }
      mounted.accept(loadout);
    });
    ships.finish();
    itemTrees.finish();
    factoryPartReconciler.reconcile(
        mounted.guids(), unread.isEmpty() && mounted.isAllTold(), items, catalogue, context);
    unread.counted().forEach(context.getReport()::unreadableKey);
    P4kCatalogueHead head = catalogue.head();
    ships.sweep(head, P4kCatalogue.LOADOUTS, unread.isEmpty());
    itemTrees.sweep(head, P4kCatalogue.ITEM_LOADOUTS, unread.isEmpty());
    if (!context.isApply()) {
      return;
    }
    log.info(
        "P4K loadouts stored: {} ship port trees rewritten, {} unchanged; {} item port trees"
            + " rewritten, {} unchanged",
        ships.rewritten(),
        ships.stored().size() - ships.rewritten(),
        itemTrees.rewritten(),
        itemTrees.stored().size() - itemTrees.rewritten());
  }

  /**
   * Counts a loadout that does not tell whose it is, which keeps the run from removing the trees of
   * owners it finds no loadout of (REQ-P4K-003); a kind the Basetool does not know tells it as
   * little as none.
   *
   * @param loadout the loadout
   * @param unread receives the key it lacks
   */
  private static void watchKeys(@NotNull P4kLoadoutDto loadout, @NotNull P4kUnreadKeys unread) {
    P4kKind kind = loadout.isItem() ? P4kKind.ITEM : P4kKind.SHIP;
    if (loadout.entityGuid() == null) {
      unread.add(kind, P4kCatalogue.LOADOUTS, "entityGuid");
    }
    if (!loadout.isShip() && !loadout.isItem()) {
      unread.add(kind, P4kCatalogue.LOADOUTS, "entityKind");
    }
  }
}

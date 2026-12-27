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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Keeps a table of at most one row per catalogue item in step with one value of the catalogue's
 * items. Every run, a preview included, reports each unreadable value as an unknown value of its
 * item and what it does with the rows the catalogue no longer supports. An APPLY writes only while
 * the catalogue lists every item's value ({@link #listsEveryValue}): it adds the row of a listed
 * item with a value, replaces a row that no longer holds its item's value, removes the row of a
 * listed item without a value, keeps the row of one whose value cannot be read or gives it a first
 * one that is unattested, and a complete item kind also removes the rows of items it no longer
 * lists. Removing more than the mass guard allows needs the admin's override (REQ-P4K-012); without
 * it every such row is kept. Any other run keeps the stored rows. An APPLY withdraws the origin of
 * each row it keeps without the catalogue's confirmation (REQ-P4K-085). {@code R} is the row type,
 * keyed by its item's id; {@code V} is the type of the value a row holds.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
abstract class P4kItemRowReconciler<R, V> {

  /** The row type, whose rows hold their item in {@code gameItemId}. */
  private final Class<R> entity;

  /** The rows, keyed by their item's id. */
  private final JpaRepository<R, UUID> repository;

  /** The run's entity manager. */
  private final EntityManager entityManager;

  /** The completeness key of the table's value, which names the table in the report. */
  @Getter(AccessLevel.PROTECTED)
  private final String dataset;

  /**
   * Reconciles the rows of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  final void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    List<P4kItemReading<V>> readings = readings(catalogue, context);
    P4kTableSweep sweep = new P4kTableSweep(P4kKind.ITEM, catalogue.head(), context);
    P4kSweepOutcome unlistedKept =
        sweep.keepsUnlisted(P4kKind.ITEM.getCatalogueField(), !catalogue.items().isEmpty());
    Plan<R> plan = plan(catalogue, readings, unlistedKept == null, context);
    boolean listed = listsEveryValue(catalogue.head());
    int unjudged = plan.unconfirmed().size();
    boolean removes =
        listed
            ? sweep.removesListed(
                dataset,
                unlistedKept,
                new P4kTableSweep.Rows(plan.stored(), plan.removed().size(), unjudged))
            : sweep.removes(dataset, dataset, new P4kTableSweep.Rows(plan.stored(), 0, unjudged));
    if (!context.isApply()) {
      return;
    }
    List<UUID> kept = new ArrayList<>(plan.unconfirmed());
    kept.addAll(plan.unattestedFirst());
    if (listed) {
      write(plan, removes);
    } else {
      kept.addAll(plan.replaced());
    }
    if (!removes) {
      kept.addAll(plan.removed());
    }
    new P4kRowAttestations(entityManager, entity, "gameItemId").withdraw(kept);
  }

  /**
   * Reads the value of every item and reports the unreadable ones.
   *
   * @param catalogue the catalogue
   * @param context the run
   * @return what each of the catalogue's items says, in catalogue order
   */
  @NotNull
  private List<P4kItemReading<V>> readings(
      @NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    List<P4kItemReading<V>> readings = new ArrayList<>(catalogue.items().size());
    for (P4kItemDto item : catalogue.items()) {
      P4kItemReading<V> reading = read(item);
      readings.add(reading);
      if (reading instanceof P4kItemReading.Unknown<V>(Set<String> fields, _)) {
        fields.stream()
            .sorted()
            .forEach(field -> context.getReport().unreadable(P4kKind.ITEM, item, field));
      }
    }
    return readings;
  }

  /**
   * What a run changes in the table.
   *
   * @param stored how many rows the table holds
   * @param removed the items whose row the catalogue no longer supports
   * @param replaced the items whose row no longer holds the value
   * @param written the new rows, those of the replaced ones included
   * @param unconfirmed the items whose stored row stays although the catalogue does not state its
   *     value
   * @param unattestedFirst the items that get a first row the catalogue does not attest
   * @param <R> the row type
   */
  private record Plan<R>(
      int stored,
      @NotNull List<UUID> removed,
      @NotNull List<UUID> replaced,
      @NotNull List<R> written,
      @NotNull List<UUID> unconfirmed,
      @NotNull List<UUID> unattestedFirst) {}

  /**
   * Compares the stored rows with the readings.
   *
   * @param catalogue the catalogue, for its items
   * @param readings what each of the catalogue's items says, in catalogue order
   * @param unlistedGo whether the catalogue no longer supports the row of an item it does not list
   * @param context the run
   * @return the changes
   */
  @NotNull
  private Plan<R> plan(
      @NotNull P4kCatalogue catalogue,
      @NotNull List<P4kItemReading<V>> readings,
      boolean unlistedGo,
      @NotNull P4kImportContext context) {
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, R> stored = storedRows();
    Plan<R> plan =
        new Plan<>(
            stored.size(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>());
    Set<UUID> listed = new HashSet<>();
    for (int index = 0; index < readings.size(); index++) {
      UUID itemId = items.id(catalogue.items().get(index).guid());
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      R current = stored.get(itemId);
      switch (readings.get(index)) {
        case P4kItemReading.Stated<V>(V value) -> {
          if (current == null || !holds(current, value)) {
            R row = create(itemId, value);
            boolean storable = P4kColumnLimits.isStorable(row);
            if (storable) {
              plan.written().add(row);
            } else {
              context.getReport().unreadable(P4kKind.ITEM, catalogue.items().get(index), dataset);
            }
            if (current != null) {
              (storable ? plan.replaced() : plan.unconfirmed()).add(itemId);
            }
          }
        }
        case P4kItemReading.None<V> _ -> {
          if (current != null) {
            plan.removed().add(itemId);
          }
        }
        case P4kItemReading.Unknown<V>(_, V first) -> {
          if (current != null) {
            plan.unconfirmed().add(itemId);
          } else if (first != null) {
            plan.written().add(create(itemId, first));
            plan.unattestedFirst().add(itemId);
          }
        }
      }
    }
    stored.keySet().stream()
        .filter(itemId -> !listed.contains(itemId))
        .forEach(unlistedGo ? plan.removed()::add : plan.unconfirmed()::add);
    return plan;
  }

  /**
   * Writes the changes of an APPLY.
   *
   * @param plan the changes
   * @param removes whether the run removes the rows the catalogue no longer supports
   */
  private void write(@NotNull Plan<R> plan, boolean removes) {
    List<UUID> deleted = new ArrayList<>(plan.replaced());
    if (removes) {
      deleted.addAll(plan.removed());
    }
    P4kLinkDiff.inChunks(deleted, repository::deleteAllByIdInBatch);
    P4kRowBatches.persist(entityManager, plan.written());
    log.info(
        "P4K {} stored: {} written, {} changed, {} deleted",
        dataset,
        plan.written().size() - plan.replaced().size(),
        plan.replaced().size(),
        deleted.size() - plan.replaced().size());
  }

  /**
   * Reads the stored rows, detached, so the run's later flushes do not check them.
   *
   * @return the rows by item
   */
  @NotNull
  private Map<UUID, R> storedRows() {
    Map<UUID, R> stored = new HashMap<>();
    for (R row : repository.findAll()) {
      entityManager.detach(row);
      stored.put(itemId(row), row);
    }
    return stored;
  }

  /**
   * Tells whether the catalogue lists every item's value, which an APPLY needs to write.
   *
   * @param head the catalogue's head, for its completeness
   * @return {@code true} when the stored rows may follow the catalogue
   */
  boolean listsEveryValue(@NotNull P4kCatalogueHead head) {
    return head.isComplete(dataset);
  }

  /**
   * Reads what an item says about the value.
   *
   * @param item the catalogue's item
   * @return the item's value, its absence, or an unreadable value with the fields to report
   */
  @NotNull
  abstract P4kItemReading<V> read(@NotNull P4kItemDto item);

  /**
   * Returns the item a row belongs to.
   *
   * @param row the row
   * @return the item's id, the row's key
   */
  @NotNull
  abstract UUID itemId(@NotNull R row);

  /**
   * Tells whether a stored row holds a value with its origin.
   *
   * @param row the stored row
   * @param value the catalogue's value
   * @return {@code true} when the row needs no rewrite
   */
  abstract boolean holds(@NotNull R row, @NotNull V value);

  /**
   * Creates the row of an item that holds a value with its origin.
   *
   * @param itemId the item
   * @param value the catalogue's value
   * @return the new row, not yet persisted
   */
  @NotNull
  abstract R create(@NotNull UUID itemId, @NotNull V value);
}

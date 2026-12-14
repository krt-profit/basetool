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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The rows of one P4K kind that the P4K GUID alone identifies and no other source lists
 * (REQ-P4K-089), for one run: every stored row by GUID, extended by the rows the run adds, so a
 * link to a row of the run resolves in a preview as in an APPLY. A link is compared by the GUID of
 * the row it names, so a preview reports the change an APPLY writes.
 *
 * @param <E> the row type
 */
final class P4kGuidRows<E extends P4kKeyedRow> {

  /** The kind of the rows. */
  @NotNull private final P4kKind kind;

  /** Saves a row the run adds. */
  @NotNull private final JpaRepository<E, UUID> repository;

  /** Every row by its GUID, the run's added rows included. */
  private final Map<UUID, E> byGuid = new HashMap<>();

  /** The GUID of every row with an id. */
  private final Map<UUID, UUID> guidById = new HashMap<>();

  /**
   * Loads the stored rows of a kind.
   *
   * @param kind the kind
   * @param repository reads the stored rows and saves an added one
   */
  P4kGuidRows(@NotNull P4kKind kind, @NotNull JpaRepository<E, UUID> repository) {
    this.kind = kind;
    this.repository = repository;
    for (E row : repository.findAll()) {
      UUID guid = row.getP4kUuid();
      if (guid != null) {
        byGuid.put(guid, row);
        guidById.put(row.getId(), guid);
      }
    }
  }

  /**
   * Reconciles every record of the kind: a record without a GUID or a class name is reported
   * unmatched and a GUID the catalogue repeats is read once; the stored row of a GUID is matched
   * and written, any other record adds a row. Once every row of the kind is known, {@code links}
   * sets each row's links, then every row is stamped and every match counted.
   *
   * @param records the catalogue's records of the kind
   * @param factory creates an empty row
   * @param fields writes a record's own columns onto its row
   * @param links sets a row's links; called once per record after every row of the kind is known
   * @param context the run
   * @param <R> the record type
   */
  <R extends P4kRecord> void reconcile(
      @NotNull List<R> records,
      @NotNull Supplier<E> factory,
      @NotNull Fields<R, E> fields,
      @NotNull Consumer<Pending<R, E>> links,
      @NotNull P4kImportContext context) {
    Map<UUID, Pending<R, E>> run = new LinkedHashMap<>();
    for (R record : records) {
      UUID guid = record.parsedGuid();
      String className = record.className();
      if (guid == null || className == null || className.isBlank()) {
        context.getReport().unmatched(kind, record);
      } else if (!run.containsKey(guid)) {
        run.put(guid, write(record, guid, factory, fields, context));
      }
    }
    run.values().forEach(links);
    run.forEach((guid, pending) -> {
      context.stamp(kind, pending.record(), pending.row(), guid);
      if (pending.writer() != null) {
        context.getReport().matched(kind, pending.writer().isChanged());
      }
    });
  }

  /**
   * Writes one record onto its stored row, or adds the row.
   *
   * @param record the record
   * @param guid its GUID
   * @param factory creates an empty row
   * @param fields writes the record's own columns
   * @param context the run
   * @param <R> the record type
   * @return the row and, for a matched one, the writer that logged its changes
   */
  @NotNull
  private <R extends P4kRecord> Pending<R, E> write(
      @NotNull R record,
      @NotNull UUID guid,
      @NotNull Supplier<E> factory,
      @NotNull Fields<R, E> fields,
      @NotNull P4kImportContext context) {
    E stored = byGuid.get(guid);
    if (stored != null) {
      P4kRowWriter writer = new P4kRowWriter(context, kind, record);
      fields.write(record, stored, writer);
      return new Pending<>(record, stored, writer, context);
    }
    E row = factory.get();
    row.setP4kUuid(guid);
    fields.write(record, row, P4kRowWriter.forNewRow(context, kind, record));
    byGuid.put(guid, row);
    context.getReport().added(kind, record);
    if (context.isApply()) {
      repository.save(row);
      guidById.put(row.getId(), guid);
    }
    return new Pending<>(record, row, null, context);
  }

  /**
   * Returns the GUID of a row this kind knows.
   *
   * @param guid a GUID text of the catalogue, or {@code null}
   * @return the parsed GUID, or {@code null} when it is absent or no row of the run holds it
   */
  @Nullable
  UUID known(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed != null && byGuid.containsKey(parsed) ? parsed : null;
  }

  /**
   * Returns the GUIDs of the rows this kind knows, in the given order, leaving out the others.
   *
   * @param guids GUID texts of the catalogue
   * @return the known GUIDs
   */
  @NotNull
  List<UUID> known(@NotNull List<String> guids) {
    return guids.stream().map(this::known).filter(Objects::nonNull).toList();
  }

  /**
   * Returns the GUID of the row a stored link names.
   *
   * @param id the row id, or {@code null}
   * @return its GUID, or {@code null} for no link
   */
  @Nullable
  UUID guidOf(@Nullable UUID id) {
    return id == null ? null : guidById.get(id);
  }

  /**
   * Returns the GUIDs of the rows a stored list names, in its order.
   *
   * @param ids the row ids
   * @return their GUIDs
   */
  @NotNull
  List<UUID> guidsOf(@NotNull List<UUID> ids) {
    return ids.stream().map(this::guidOf).filter(Objects::nonNull).toList();
  }

  /**
   * Returns the id of a row of the run; call it in an APPLY only, where an added row is saved.
   *
   * @param guid a known GUID, or {@code null}
   * @return the row id, or {@code null} for no link
   */
  @Nullable
  UUID idOf(@Nullable UUID guid) {
    E row = guid == null ? null : byGuid.get(guid);
    return row == null ? null : row.getId();
  }

  /**
   * Returns the ids of rows of the run; call it in an APPLY only.
   *
   * @param guids known GUIDs
   * @return the row ids, in the given order
   */
  @NotNull
  List<UUID> idsOf(@NotNull List<UUID> guids) {
    return guids.stream().map(this::idOf).filter(Objects::nonNull).toList();
  }

  /**
   * Writes a record's own columns onto its row.
   *
   * @param <R> the record type
   * @param <E> the row type
   */
  @FunctionalInterface
  interface Fields<R extends P4kRecord, E> {

    /**
     * Writes the columns through the writer, which logs a matched row's changes.
     *
     * @param record the record
     * @param row the row
     * @param writer writes and logs each column
     */
    void write(@NotNull R record, @NotNull E row, @NotNull P4kRowWriter writer);
  }

  /**
   * One row of the run.
   *
   * @param record the record that matched or added it
   * @param row the row
   * @param writer the writer that logs a matched row's changes; {@code null} for an added row
   * @param context the run
   * @param <R> the record type
   * @param <E> the row type
   */
  record Pending<R extends P4kRecord, E>(
      @NotNull R record,
      @NotNull E row,
      @Nullable P4kRowWriter writer,
      @NotNull P4kImportContext context) {

    /**
     * Sets a link: an APPLY writes an added row's link directly, a matched row's link is compared
     * by the GUID it names and logged when it changes.
     *
     * @param column the report column
     * @param current the GUID the stored link names, or {@code null}
     * @param incoming the GUID the catalogue names among the known rows, or {@code null}
     * @param setter writes the link from the GUID
     * @param <V> the link's form by GUID
     */
    <V> void link(
        @NotNull String column,
        @Nullable V current,
        @Nullable V incoming,
        @NotNull Consumer<V> setter) {
      if (writer == null) {
        if (context.isApply()) {
          setter.accept(incoming);
        }
        return;
      }
      writer.mirror(column, current, incoming, setter);
    }

    /**
     * Sets a list of links as {@link #link} does, keeping the stored list while the catalogue
     * states none; a changed list is logged by its length.
     *
     * @param column the report column
     * @param current the stored list in its form by GUID
     * @param incoming the catalogue's list in its form by GUID, naming known rows only, or {@code
     *     null} when it states no list
     * @param setter writes the list from its form by GUID
     * @param <V> an entry's form by GUID
     */
    <V> void links(
        @NotNull String column,
        @NotNull List<V> current,
        @Nullable List<V> incoming,
        @NotNull Consumer<List<V>> setter) {
      if (incoming == null) {
        return;
      }
      if (writer == null) {
        if (context.isApply()) {
          setter.accept(incoming);
        }
        return;
      }
      writer.lead(column, current, incoming, setter, entries -> String.valueOf(entries.size()));
    }
  }
}

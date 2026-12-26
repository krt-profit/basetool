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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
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

  /** The column that holds a record's class name, which no row can do without. */
  @NotNull private final String identityColumn;

  /** Saves a row the run adds. */
  @NotNull private final JpaRepository<E, UUID> repository;

  /** Every row by its GUID, the run's added rows included. */
  private final Map<UUID, E> byGuid = new HashMap<>();

  /** The GUID of every row with an id. */
  private final Map<UUID, UUID> guidById = new HashMap<>();

  /**
   * Loads the stored rows of a kind that keeps its class name in the column of that name.
   *
   * @param kind the kind
   * @param repository reads the stored rows and saves an added one
   */
  P4kGuidRows(@NotNull P4kKind kind, @NotNull JpaRepository<E, UUID> repository) {
    this(kind, P4kReportColumns.CLASS_NAME, repository);
  }

  /**
   * Loads the stored rows of a kind.
   *
   * @param kind the kind
   * @param identityColumn the column that holds a record's class name
   * @param repository reads the stored rows and saves an added one
   */
  P4kGuidRows(
      @NotNull P4kKind kind,
      @NotNull String identityColumn,
      @NotNull JpaRepository<E, UUID> repository) {
    this.kind = kind;
    this.identityColumn = identityColumn;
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
   * Reconciles every record of the kind: a record without a GUID or a class name its column holds
   * is reported unmatched and a GUID the catalogue repeats is read once; the stored row of a GUID
   * is matched and written, any other record adds a row. The stored row of a GUID whose every
   * record lacks a class name stays as it is, in an APPLY without its origins unless an earlier
   * sweep stamped it (REQ-P4K-085). Once every row of the kind is known, {@code links} sets each
   * row's links, then every row is stamped and every match counted.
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
    Set<UUID> nameless = new HashSet<>();
    for (R record : records) {
      UUID guid = record.parsedGuid();
      String className = record.className();
      boolean held = P4kColumnLimits.of(kind).holds(identityColumn, className);
      if (!held) {
        context.getReport().unreadable(kind, record, identityColumn);
      }
      if (guid == null || className == null || className.isBlank() || !held) {
        context.getReport().unmatched(kind, record);
        if (guid != null) {
          nameless.add(guid);
        }
      } else if (!run.containsKey(guid)) {
        run.put(guid, write(record, guid, factory, fields, context));
      }
    }
    if (context.isApply()) {
      nameless.stream()
          .filter(guid -> !run.containsKey(guid))
          .map(byGuid::get)
          .filter(Objects::nonNull)
          .filter(row -> row.getP4kDeletedAt() == null)
          .forEach(P4kKeyedRow::withdrawP4kOrigins);
    }
    run.values().forEach(links);
    run.forEach((guid, pending) -> {
      context.stamp(kind, pending.record(), pending.row(), guid);
      if (!pending.added()) {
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
   * @return the row with the writer that wrote it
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
      return new Pending<>(record, stored, writer, false, context);
    }
    E row = factory.get();
    row.setP4kUuid(guid);
    P4kRowWriter writer = P4kRowWriter.forNewRow(context, kind, record);
    fields.write(record, row, writer);
    byGuid.put(guid, row);
    context.getReport().added(kind, record);
    if (context.isApply()) {
      repository.save(row);
      guidById.put(row.getId(), guid);
    }
    return new Pending<>(record, row, writer, true, context);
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
   * Creates the column of a link to a row of this kind; a link to a row no run knows is none.
   *
   * @param column the column
   * @param stored reads the linked row's id
   * @param setter writes the linked row's id
   * @param stated reads the GUID text the record names
   * @param <R> the record type
   * @param <T> the type of the rows holding the link
   * @return the column
   */
  @NotNull
  <R, T> P4kMirroredFacts.Fact<R, T, UUID> link(
      @NotNull String column,
      @NotNull Function<T, @Nullable UUID> stored,
      @NotNull BiConsumer<T, @Nullable UUID> setter,
      @NotNull Function<R, P4kSourced<String>> stated) {
    return P4kMirroredFacts.Fact.link(
        column,
        stored,
        setter,
        this::guidOf,
        this::idOf,
        record -> stated.apply(record).resolve(this::known),
        String::valueOf);
  }

  /**
   * Creates the column of a list of links to rows of this kind, in the catalogue's order; a link to
   * a row no run knows is left out, and a list the source leaves out empties the column.
   *
   * @param column the column
   * @param stored reads the linked rows' ids
   * @param setter writes the linked rows' ids
   * @param stated reads the GUID texts the record names
   * @param <R> the record type
   * @param <T> the type of the rows holding the list
   * @return the column
   */
  @NotNull
  <R, T> P4kMirroredFacts.Fact<R, T, List<UUID>> links(
      @NotNull String column,
      @NotNull Function<T, List<UUID>> stored,
      @NotNull BiConsumer<T, List<UUID>> setter,
      @NotNull Function<R, P4kSourced<List<String>>> stated) {
    return new P4kMirroredFacts.Fact<>(
        column,
        row -> guidsOf(stored.apply(row)),
        (row, guids) -> setter.accept(row, idsOf(guids)),
        record -> P4kSourced.orEmpty(stated.apply(record)).resolve(this::knownOf),
        P4kMirroredFacts.Fact::length,
        P4kMirroredFacts.Attestation.ofStored(column, stored, stated));
  }

  /**
   * Returns the GUIDs of the rows this kind knows, in the given order, leaving out the others.
   *
   * @param guids GUID texts of the catalogue
   * @return the known GUIDs
   */
  @NotNull
  private List<UUID> knownOf(@NotNull List<String> guids) {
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
  private List<UUID> guidsOf(@NotNull List<UUID> ids) {
    return ids.stream().map(this::guidOf).filter(Objects::nonNull).toList();
  }

  /**
   * Returns the id of a row of the run.
   *
   * @param guid a known GUID, or {@code null}
   * @return the row id, or {@code null} for no link and for a row a preview would add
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
  private List<UUID> idsOf(@NotNull List<UUID> guids) {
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
   * @param writer writes the row's columns and logs those of a matched row
   * @param added whether the run adds the row
   * @param context the run
   * @param <R> the record type
   * @param <E> the row type
   */
  record Pending<R extends P4kRecord, E extends P4kKeyedRow>(
      @NotNull R record,
      @NotNull E row,
      @NotNull P4kRowWriter writer,
      boolean added,
      @NotNull P4kImportContext context) {

    /**
     * Mirrors columns that name rows of the run and, in an APPLY, attests them.
     *
     * @param facts the columns
     */
    void mirror(@NotNull P4kMirroredFacts<R, E> facts) {
      facts.mirror(record, row, writer);
      attest(facts);
    }

    /**
     * Attests, in an APPLY, the origins of columns the run wrote.
     *
     * @param facts the columns
     */
    void attest(@NotNull P4kMirroredFacts<R, E> facts) {
      if (context.isApply()) {
        row.setP4kValueOrigins(facts.attest(row.getP4kValueOrigins(), record, row));
      }
    }
  }
}

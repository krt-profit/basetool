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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of a kind the import mirrors one to one from a record into a column, each attested with
 * the origin the record states for it (REQ-P4K-085). A fact the source leaves out clears its
 * column; one the catalogue cannot read or does not tell about keeps the stored value without
 * attesting it, unless that value is outdated. A link is compared by the row it names, a list of
 * entries by its entries, which carry their own origins.
 *
 * @param facts the mirrored columns
 * @param <R> the record type
 * @param <E> the row type
 */
record P4kMirroredFacts<R, E>(@NotNull List<Fact<R, E, ?>> facts) {

  /**
   * Copies the list.
   *
   * @param facts the mirrored columns
   */
  P4kMirroredFacts {
    facts = List.copyOf(facts);
  }

  /**
   * One mirrored column.
   *
   * @param column the column
   * @param stored reads the stored value
   * @param setter writes the value
   * @param stated reads the record's value with its origin
   * @param label renders a value for the change report
   * @param attestation attests the column after the run's write
   * @param outdated whether the row's stored value no longer belongs to the record, so that it goes
   *     even when the catalogue gives no other
   * @param <R> the record type
   * @param <E> the row type
   * @param <V> the value type
   */
  record Fact<R, E, V>(
      @NotNull String column,
      @NotNull Function<E, V> stored,
      @NotNull BiConsumer<E, V> setter,
      @NotNull Function<R, P4kSourced<V>> stated,
      @NotNull Function<V, String> label,
      @NotNull Attestation<R, E> attestation,
      @NotNull BiPredicate<R, E> outdated) {

    /**
     * Creates a column whose stored value is never outdated.
     *
     * @param column the column
     * @param stored reads the stored value
     * @param setter writes the value
     * @param stated reads the record's value with its origin
     * @param label renders a value for the change report
     * @param attestation attests the column after the run's write
     */
    Fact(
        @NotNull String column,
        @NotNull Function<E, V> stored,
        @NotNull BiConsumer<E, V> setter,
        @NotNull Function<R, P4kSourced<V>> stated,
        @NotNull Function<V, String> label,
        @NotNull Attestation<R, E> attestation) {
      this(column, stored, setter, stated, label, attestation, (_, _) -> false);
    }

    /**
     * Creates a column whose values the report shows as they are.
     *
     * @param column the column
     * @param stored reads the stored value
     * @param setter writes the value
     * @param stated reads the record's value with its origin
     */
    Fact(
        @NotNull String column,
        @NotNull Function<E, V> stored,
        @NotNull BiConsumer<E, V> setter,
        @NotNull Function<R, P4kSourced<V>> stated) {
      this(column, stored, setter, stated, String::valueOf);
    }

    /**
     * Creates a column whose stored value is the mirrored one.
     *
     * @param column the column
     * @param stored reads the stored value
     * @param setter writes the value
     * @param stated reads the record's value with its origin
     * @param label renders a value for the change report
     */
    Fact(
        @NotNull String column,
        @NotNull Function<E, V> stored,
        @NotNull BiConsumer<E, V> setter,
        @NotNull Function<R, P4kSourced<V>> stated,
        @NotNull Function<V, String> label) {
      this(
          column,
          stored,
          setter,
          stated,
          label,
          (origins, record, row) -> {
            P4kSourced<V> value = stated.apply(record);
            return origins.confirm(column, stored.apply(row), value.value(), value.origin());
          });
    }

    /**
     * Creates the column of a record's class name.
     *
     * @param stored reads the class name
     * @param setter writes the class name
     * @param <R> the record type
     * @param <E> the row type
     * @return the column, attested with the origin of the record's identity
     */
    @NotNull
    static <R extends P4kRecord, E> Fact<R, E, String> className(
        @NotNull Function<E, String> stored, @NotNull BiConsumer<E, String> setter) {
      return new Fact<>(
          P4kReportColumns.CLASS_NAME,
          stored,
          setter,
          record -> P4kSourced.of(record.className(), record.identityOrigin()));
    }

    /**
     * Creates a column that names other rows by their id and is mirrored in another form, by their
     * GUIDs.
     *
     * @param column the column
     * @param stored reads the stored form
     * @param setter writes the stored form
     * @param compared turns the stored form into the mirrored one
     * @param toRow turns the mirrored form into the stored one, in an APPLY only
     * @param stated reads the record's value in its mirrored form
     * @param label renders a mirrored value for the change report
     * @param <R> the record type
     * @param <E> the row type
     * @param <S> the stored form
     * @param <V> the mirrored form
     * @return the column, attested by its stored form
     */
    @NotNull
    static <R, E, S, V> Fact<R, E, V> link(
        @NotNull String column,
        @NotNull Function<E, @Nullable S> stored,
        @NotNull BiConsumer<E, @Nullable S> setter,
        @NotNull Function<@Nullable S, @Nullable V> compared,
        @NotNull Function<@Nullable V, @Nullable S> toRow,
        @NotNull Function<R, P4kSourced<V>> stated,
        @NotNull Function<V, String> label) {
      return new Fact<>(
          column,
          stored.andThen(compared),
          (row, value) -> setter.accept(row, toRow.apply(value)),
          stated,
          label,
          Attestation.ofStored(column, stored, stated));
    }

    /**
     * Creates a list of entries that carry their own origins; the report shows its length. A list
     * with an entry its table does not hold is unreadable.
     *
     * @param column the column
     * @param stored reads the stored entries
     * @param setter writes the entries
     * @param stated reads the record's entries; a list the source leaves out empties the column
     * @param unattested returns an entry without its origin
     * @param <R> the record type
     * @param <E> the row type
     * @param <T> the entry type
     * @return the column, whose entries lose their origins when they outlive the record's list
     */
    @NotNull
    static <R, E, T> Fact<R, E, List<T>> entries(
        @NotNull String column,
        @NotNull Function<E, List<T>> stored,
        @NotNull BiConsumer<E, List<T>> setter,
        @NotNull Function<R, P4kSourced<List<T>>> stated,
        @NotNull UnaryOperator<T> unattested) {
      Function<R, P4kSourced<List<T>>> storable = stated.andThen(P4kColumnLimits::fitEntries);
      return new Fact<>(
          column,
          stored,
          setter,
          storable.andThen(P4kSourced::orEmpty),
          Fact::length,
          (origins, record, row) -> {
            if (storable.apply(record).keepsStored()) {
              List<T> kept = stored.apply(row);
              List<T> open = kept.stream().map(unattested).toList();
              if (!open.equals(kept)) {
                setter.accept(row, open);
              }
            }
            return origins;
          });
    }

    /**
     * Renders a list by its length.
     *
     * @param list the list
     * @return its length
     */
    @NotNull
    static String length(@NotNull List<?> list) {
      return String.valueOf(list.size());
    }

    private void copy(@NotNull R record, @NotNull E row, @NotNull P4kColumnLimits limits) {
      setter.accept(row, limits.fit(column, stated.apply(record)).value());
    }

    private void copyMirrored(
        @NotNull R record, @NotNull E row, @NotNull E target, @NotNull P4kColumnLimits limits) {
      V held = outdated.test(record, row) ? null : stored.apply(row);
      setter.accept(target, limits.fit(column, stated.apply(record)).after(held));
    }

    private boolean isUnreadable(@NotNull R record, @NotNull P4kColumnLimits limits) {
      return limits.fit(column, stated.apply(record)).gap() == P4kGap.UNREADABLE;
    }

    /**
     * Returns this column with a stored value that can be outdated.
     *
     * @param changes whether the row's stored value no longer belongs to the record
     * @return the column
     */
    @NotNull
    Fact<R, E, V> outdatedWhen(@NotNull BiPredicate<R, E> changes) {
      return new Fact<>(column, stored, setter, stated, label, attestation, changes);
    }

    private void mirror(
        @NotNull R record,
        @NotNull E row,
        @NotNull P4kColumnLimits limits,
        @NotNull P4kRowWriter writer) {
      P4kSourced<V> value = limits.fit(column, stated.apply(record));
      Consumer<V> write = incoming -> setter.accept(row, incoming);
      if (value.keepsStored() && outdated.test(record, row)) {
        writer.mirror(column, stored.apply(row), null, write, label);
      }
      writer.mirrorSourced(column, stored.apply(row), value, write, label);
    }

    @NotNull
    private P4kValueOrigins attest(
        @NotNull P4kValueOrigins origins, @NotNull R record, @NotNull E row) {
      return attestation.attest(origins, record, row);
    }
  }

  /**
   * Attests a column after the run's write.
   *
   * @param <R> the record type
   * @param <E> the row type
   */
  @FunctionalInterface
  interface Attestation<R, E> {

    /**
     * Attests the column where it holds the stated value and withdraws its attestation elsewhere.
     *
     * @param origins the row's attested origins
     * @param record the record
     * @param row the row after the run's write
     * @return the origins with that of the column
     */
    @NotNull
    P4kValueOrigins attest(@NotNull P4kValueOrigins origins, @NotNull R record, @NotNull E row);

    /**
     * Attests whatever the column holds, for one whose stored form the record does not state.
     *
     * @param column the column
     * @param stored reads the stored form
     * @param stated reads the record's value; without one the attestation is withdrawn
     * @param <R> the record type
     * @param <E> the row type
     * @return the attestation
     */
    @NotNull
    static <R, E> Attestation<R, E> ofStored(
        @NotNull String column,
        @NotNull Function<E, ?> stored,
        @NotNull Function<R, ? extends P4kSourced<?>> stated) {
      return (origins, record, row) -> {
        P4kSourced<?> value = stated.apply(record);
        Object held = stored.apply(row);
        return value.value() == null
            ? origins.withdraw(column)
            : origins.confirm(column, held, held, value.origin());
      };
    }
  }

  /**
   * Copies every fact onto a row without logging it.
   *
   * @param record the record
   * @param row the row
   */
  void copy(@NotNull R record, @NotNull E row) {
    P4kColumnLimits limits = P4kColumnLimits.of(row.getClass());
    facts.forEach(fact -> fact.copy(record, row, limits));
  }

  /**
   * Copies every fact a row holds once the record is mirrored onto it to another row, and leaves
   * the row as it is.
   *
   * @param record the record
   * @param row the stored row
   * @param target the row that takes the facts
   */
  void copyMirrored(@NotNull R record, @NotNull E row, @NotNull E target) {
    P4kColumnLimits limits = P4kColumnLimits.of(row.getClass());
    facts.forEach(fact -> fact.copyMirrored(record, row, target, limits));
  }

  /**
   * Lists the columns whose fact the catalogue states for a record but cannot read, one the column
   * does not hold included.
   *
   * @param record the record
   * @param row the row whose columns are to hold the facts
   * @return the columns in the order of the facts
   */
  @NotNull
  @Unmodifiable
  List<String> unreadable(@NotNull R record, @NotNull E row) {
    P4kColumnLimits limits = P4kColumnLimits.of(row.getClass());
    return facts.stream()
        .filter(fact -> fact.isUnreadable(record, limits))
        .map(Fact::column)
        .toList();
  }

  /**
   * Mirrors every fact onto a row through a writer.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each change
   */
  void mirror(@NotNull R record, @NotNull E row, @NotNull P4kRowWriter writer) {
    P4kColumnLimits limits = P4kColumnLimits.of(row.getClass());
    facts.forEach(fact -> fact.mirror(record, row, limits, writer));
  }

  /**
   * Attests the origin of each fact the row holds as the record states it.
   *
   * @param origins the row's attested origins
   * @param record the record
   * @param row the row after the run's writes
   * @return the origins with those of the facts
   */
  @NotNull
  P4kValueOrigins attest(@NotNull P4kValueOrigins origins, @NotNull R record, @NotNull E row) {
    P4kValueOrigins attested = origins;
    for (Fact<R, E, ?> fact : facts) {
      attested = fact.attest(attested, record, row);
    }
    return attested;
  }
}

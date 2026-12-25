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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of a kind the import mirrors one to one from a record into a column, each attested with
 * the origin the record states for it (REQ-P4K-085). A fact the source leaves out clears its
 * column; one the catalogue cannot read or does not tell about keeps the stored value without
 * attesting it, unless that value is outdated.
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
      @NotNull BiPredicate<R, E> outdated) {

    /**
     * Creates a column whose stored value is never outdated.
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
      this(column, stored, setter, stated, label, (_, _) -> false);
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

    private void copy(@NotNull R record, @NotNull E row) {
      setter.accept(row, stated.apply(record).value());
    }

    private void mirror(@NotNull R record, @NotNull E row, @NotNull P4kRowWriter writer) {
      P4kSourced<V> value = stated.apply(record);
      Consumer<V> write = incoming -> setter.accept(row, incoming);
      if (value.keepsStored() && outdated.test(record, row)) {
        writer.mirror(column, stored.apply(row), null, write, label);
      }
      writer.mirrorSourced(column, stored.apply(row), value, write, label);
    }

    @NotNull
    private P4kValueOrigins attest(
        @NotNull P4kValueOrigins origins, @NotNull R record, @NotNull E row) {
      P4kSourced<V> value = stated.apply(record);
      return origins.confirm(column, stored.apply(row), value.value(), value.origin());
    }
  }

  /**
   * Copies every fact onto a row without logging it.
   *
   * @param record the record
   * @param row the row
   */
  void copy(@NotNull R record, @NotNull E row) {
    facts.forEach(fact -> fact.copy(record, row));
  }

  /**
   * Lists the columns whose fact the catalogue states for a record but cannot read.
   *
   * @param record the record
   * @return the columns in the order of the facts
   */
  @NotNull
  @Unmodifiable
  List<String> unreadable(@NotNull R record) {
    return facts.stream()
        .filter(fact -> fact.stated().apply(record).gap() == P4kGap.UNREADABLE)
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
    facts.forEach(fact -> fact.mirror(record, row, writer));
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

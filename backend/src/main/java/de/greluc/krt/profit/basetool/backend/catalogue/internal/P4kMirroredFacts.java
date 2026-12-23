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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/**
 * The facts of a kind the import mirrors one to one from a record into a column, an unstated one as
 * {@code null} unless the fact {@linkplain Fact#keepingUnstated() keeps the stored value}, each
 * attested with the origin the record states for it (REQ-P4K-085).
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
   * @param keepsUnstated whether an unstated value leaves the stored one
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
      boolean keepsUnstated) {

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
     * Creates a column that mirrors an unstated value as {@code null}.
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
      this(column, stored, setter, stated, label, false);
    }

    /**
     * Returns the column for a fact whose absence can also mean the catalogue could not read it.
     *
     * @return the column, keeping the stored value, without its attestation, when none is stated
     */
    @NotNull
    Fact<R, E, V> keepingUnstated() {
      return new Fact<>(column, stored, setter, stated, label, true);
    }

    private void copy(@NotNull R record, @NotNull E row) {
      setter.accept(row, stated.apply(record).value());
    }

    private void mirror(@NotNull R record, @NotNull E row, @NotNull P4kRowWriter writer) {
      V current = stored.apply(row);
      V incoming = stated.apply(record).value();
      if (keepsUnstated) {
        writer.lead(column, current, incoming, value -> setter.accept(row, value), label);
      } else {
        writer.mirror(column, current, incoming, value -> setter.accept(row, value), label);
      }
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

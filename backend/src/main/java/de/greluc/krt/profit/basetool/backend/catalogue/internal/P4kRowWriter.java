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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Writes the catalogue's values onto one matched row and logs each written field as a {@code
 * CHANGED} report row (REQ-P4K-014): the old value is read before it is overwritten, and a game
 * text is logged by its column only, never by its value. A preview logs the same rows and writes
 * nothing; the run keeps the class names and names it would write ({@link #leadKey}, {@link
 * #fillKey}), so its later match steps read them.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kRowWriter {

  /** The run. */
  @NotNull private final P4kImportContext context;

  /** The kind of the row. */
  @NotNull private final P4kKind kind;

  /** The record the values come from. */
  @NotNull private final P4kRecord record;

  /** Whether a written field is logged; the report lists a row the run adds as added instead. */
  private final boolean logged;

  /** Whether at least one field changes. */
  @Getter private boolean changed;

  /**
   * Creates the writer of a matched row, which logs every written field.
   *
   * @param context the run
   * @param kind the kind of the row
   * @param record the record the values come from
   */
  P4kRowWriter(
      @NotNull P4kImportContext context, @NotNull P4kKind kind, @NotNull P4kRecord record) {
    this(context, kind, record, true);
  }

  /**
   * Creates the writer of a row the run adds: it writes every value the record holds onto the empty
   * row in an APPLY and logs none.
   *
   * @param context the run
   * @param kind the kind of the row
   * @param record the record the values come from
   * @return the writer
   */
  @NotNull
  static P4kRowWriter forNewRow(
      @NotNull P4kImportContext context, @NotNull P4kKind kind, @NotNull P4kRecord record) {
    return new P4kRowWriter(context, kind, record, false);
  }

  /**
   * Fills a fact value where the row holds none.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param <V> the value type
   */
  <V> void fill(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter) {
    fill(column, current, incoming, setter, String::valueOf);
  }

  /**
   * Fills a reference where the row holds none, logging it by a short label.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short name
   * @param <V> the value type
   */
  <V> void fill(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (refuses(column, incoming)) {
      return;
    }
    if (P4kFields.fillIfNull(current, incoming, setter, context.isApply())) {
      log(column, null, label.apply(incoming));
    }
  }

  /**
   * Fills a class name or name where the row holds none within the run, and records it as the run's
   * key of the row ({@link P4kImportContext#writeKey}).
   *
   * @param key the key the column holds
   * @param column the column written
   * @param row the row
   * @param stored reads the key off the row
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param <T> the row type
   */
  <T extends P4kKeyedRow> void fillKey(
      @NotNull P4kRowKey key,
      @NotNull String column,
      @NotNull T row,
      @NotNull Function<T, String> stored,
      @Nullable String incoming,
      @NotNull Consumer<String> setter) {
    if (refuses(column, incoming)) {
      return;
    }
    if (P4kFields.fillIfNull(
        context.key(kind, row, key, stored), incoming, setter, context.isApply())) {
      log(column, null, incoming);
      context.writeKey(kind, row, key, incoming);
    }
  }

  /**
   * Fills a game text where the row holds none; the report names the column only (REQ-P4K-033).
   *
   * @param column the column written
   * @param current the row's text
   * @param incoming the catalogue's text
   * @param setter writes the text
   */
  void fillGameText(
      @NotNull String column,
      @Nullable String current,
      @Nullable String incoming,
      @NotNull Consumer<String> setter) {
    if (refuses(column, incoming)) {
      return;
    }
    if (P4kFields.fillIfNull(current, incoming, setter, context.isApply())) {
      log(column, null, null);
    }
  }

  /**
   * Writes a game text the catalogue leads; the report names the column only (REQ-P4K-033).
   *
   * @param column the column written
   * @param current the row's text
   * @param incoming the catalogue's text
   * @param setter writes the text
   */
  void leadGameText(
      @NotNull String column,
      @Nullable String current,
      @Nullable String incoming,
      @NotNull Consumer<String> setter) {
    if (refuses(column, incoming)) {
      return;
    }
    if (P4kFields.replaceIfPresent(current, incoming, setter, context.isApply())) {
      log(column, null, null);
    }
  }

  /**
   * Clears a game text the row holds only as another record's borrowed text: a stored text equal to
   * the borrowed one, ignoring surrounding blanks, is dropped, and any other text stays; the report
   * names the column only (REQ-P4K-033, REQ-P4K-058).
   *
   * @param column the column cleared
   * @param current the row's text
   * @param borrowed the text the record borrows from another brand, or {@code null}
   * @param setter writes the text
   */
  void dropBorrowedGameText(
      @NotNull String column,
      @Nullable String current,
      @Nullable String borrowed,
      @NotNull Consumer<String> setter) {
    if (current == null || borrowed == null || !current.strip().equals(borrowed.strip())) {
      return;
    }
    if (context.isApply()) {
      setter.accept(null);
    }
    log(column, null, null);
  }

  /**
   * Writes the English and German display names, game texts the catalogue leads, into the columns
   * {@code name} and {@code name_de}; a name the game does not localise keeps the stored one.
   *
   * @param name the record's localised name, or {@code null}
   * @param en the stored English name
   * @param setEn writes the English name
   * @param de the stored German name
   * @param setDe writes the German name
   */
  void leadGameNames(
      @Nullable P4kLocalisedText name,
      @Nullable String en,
      @NotNull Consumer<String> setEn,
      @Nullable String de,
      @NotNull Consumer<String> setDe) {
    leadGameText(P4kReportColumns.NAME, en, P4kLocalisedText.enOf(name), setEn);
    leadGameText(P4kReportColumns.NAME_DE, de, P4kFields.germanName(name), setDe);
    reportUnreadable(P4kReportColumns.NAME, name);
  }

  /**
   * Reports a text the record names but the catalogue cannot give; the stored one stays.
   *
   * @param column the column
   * @param text the record's text, or {@code null}
   */
  void reportUnreadable(@NotNull String column, @Nullable P4kLocalisedText text) {
    if (P4kLocalisedText.isUnreadable(text)) {
      context.getReport().unreadable(kind, record, column);
    }
  }

  /**
   * Replaces the row's name key with the catalogue's usable one.
   *
   * @param current the row's name key
   * @param incoming the catalogue's raw localisation key
   * @param setter writes the name key
   */
  void nameKey(
      @Nullable String current, @Nullable String incoming, @NotNull Consumer<String> setter) {
    if (P4kFields.refreshNameKey(current, incoming, setter, context.isApply())) {
      log("name_key", current, P4kFields.storedNameKey(incoming));
    }
  }

  /**
   * Writes a value the catalogue leads: a non-null catalogue value replaces a different stored one,
   * and a {@code null} or blank one keeps the stored value.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param <V> the value type
   */
  <V> void lead(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter) {
    lead(column, current, incoming, setter, String::valueOf);
  }

  /**
   * Writes a value the catalogue leads, logging it by a short label: a non-null catalogue value
   * replaces a different stored one, and a {@code null} or blank one keeps the stored value.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short name for the report
   * @param <V> the value type
   */
  <V> void lead(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (refuses(column, incoming)) {
      return;
    }
    if (P4kFields.leads(current, incoming)) {
      write(column, current, incoming, setter, label);
    }
  }

  /**
   * Clears a stored value the catalogue shows to be wrong without stating the right one.
   *
   * @param column the column cleared
   * @param current the row's value
   * @param setter writes the value
   * @param label renders the value for the report
   * @param <V> the value type
   */
  <V> void withdraw(
      @NotNull String column,
      @NotNull V current,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (context.isApply()) {
      setter.accept(null);
    }
    log(column, label.apply(current), null);
  }

  /**
   * Writes a sourced value the catalogue leads, as {@link #lead(String, Object, Object, Consumer,
   * Function)} does, and reports one it cannot read.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short name for the report
   * @param <V> the value type
   */
  <V> void leadSourced(
      @NotNull String column,
      @Nullable V current,
      @NotNull P4kSourced<V> incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    lead(column, current, incoming.value(), setter, label);
    if (incoming.gap() == P4kGap.UNREADABLE) {
      context.getReport().unreadable(kind, record, column);
    }
  }

  /**
   * Writes a class name or name the catalogue leads, as {@link #lead(String, Object, Object,
   * Consumer)} does on the row's value within the run, and records it as the run's key of the row
   * ({@link P4kImportContext#writeKey}).
   *
   * @param key the key the column holds
   * @param column the column written
   * @param row the row
   * @param stored reads the key off the row
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param <T> the row type
   */
  <T extends P4kKeyedRow> void leadKey(
      @NotNull P4kRowKey key,
      @NotNull String column,
      @NotNull T row,
      @NotNull Function<T, String> stored,
      @Nullable String incoming,
      @NotNull Consumer<String> setter) {
    if (refuses(column, incoming)) {
      return;
    }
    String current = context.key(kind, row, key, stored);
    if (P4kFields.leads(current, incoming)) {
      write(column, current, incoming, setter, Function.identity());
      context.writeKey(kind, row, key, incoming);
    }
  }

  /**
   * Mirrors the catalogue's value into a column of the P4K's own, a {@code null} included.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param <V> the value type
   */
  <V> void mirror(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter) {
    mirror(column, current, incoming, setter, String::valueOf);
  }

  /**
   * Mirrors the catalogue's value into a column of the P4K's own, a {@code null} included, logging
   * it by a short label.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short summary for the report
   * @param <V> the value type
   */
  <V> void mirror(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (refuses(column, incoming)) {
      return;
    }
    if (!P4kFields.sameValue(current, incoming)) {
      write(column, current, incoming, setter, label);
    }
  }

  /**
   * Mirrors a sourced value into a column of the P4K's own: a value the source leaves out clears
   * the column, one the catalogue cannot read or does not tell about keeps the stored value, and an
   * unreadable one is reported.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short summary for the report
   * @param <V> the value type
   */
  <V> void mirrorSourced(
      @NotNull String column,
      @Nullable V current,
      @NotNull P4kSourced<V> incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (!incoming.keepsStored()) {
      mirror(column, current, incoming.value(), setter, label);
    } else if (incoming.gap() == P4kGap.UNREADABLE) {
      context.getReport().unreadable(kind, record, column);
    }
  }

  /**
   * Refuses a value its column does not hold: the stored one stays, and it is reported as
   * unreadable.
   *
   * @param column the column
   * @param incoming the catalogue's value
   * @return whether the value is not written
   */
  private boolean refuses(@NotNull String column, @Nullable Object incoming) {
    if (P4kColumnLimits.of(kind).holds(column, incoming)) {
      return false;
    }
    context.getReport().unreadable(kind, record, column);
    return true;
  }

  /**
   * Writes a changed value and logs it as a {@code CHANGED} row.
   *
   * @param column the column written
   * @param current the row's value
   * @param incoming the catalogue's value
   * @param setter writes the value
   * @param label renders a value as an identifier or short name
   * @param <V> the value type
   */
  private <V> void write(
      @NotNull String column,
      @Nullable V current,
      @Nullable V incoming,
      @NotNull Consumer<V> setter,
      @NotNull Function<V, String> label) {
    if (context.isApply()) {
      setter.accept(incoming);
    }
    log(
        column,
        current == null ? null : label.apply(current),
        incoming == null ? null : label.apply(incoming));
  }

  /**
   * Marks the row changed and logs one written column as a {@code CHANGED} row.
   *
   * @param column the column written
   * @param from the old value's label, or {@code null} when it is not logged
   * @param to the new value's label, or {@code null} when it is not logged
   */
  private void log(@NotNull String column, @Nullable String from, @Nullable String to) {
    changed = true;
    if (logged) {
      context.getReport().changed(kind, record, column, from, to);
    }
  }
}

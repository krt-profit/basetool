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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import tools.jackson.databind.JsonNode;

/**
 * Reads a part of the catalogue that is only usable as a whole, such as a list or a tree: every
 * getter notes a value it cannot use, so whoever reads the part learns whether something of it is
 * missing. A value the source leaves out is usable, a field its object lacks is not.
 */
final class P4kReducedEntry {

  /** What could not be used, shared by every entry of the part. */
  private static final class Gaps {

    /** The paths of the values that cannot be read. */
    private final NavigableSet<String> unreadable = new TreeSet<>();

    /** Whether an object lacks a field. */
    private boolean lacking;
  }

  /** The entry as stored. */
  private final JsonNode cell;

  /** The path of the entry, without list indexes. */
  private final String path;

  /** The place in its list, zero outside of one. */
  private final int place;

  /** Whether the entry holds something other than an object and that was noted. */
  private final boolean noted;

  private final Gaps gaps;

  private P4kReducedEntry(
      @NotNull JsonNode cell, @NotNull String path, int place, boolean noted, @NotNull Gaps gaps) {
    this.cell = cell;
    this.path = path;
    this.place = place;
    this.noted = noted;
    this.gaps = gaps;
  }

  /**
   * Starts to read a part.
   *
   * @param node the object that holds the part
   * @return the object
   */
  @NotNull
  static P4kReducedEntry of(@NotNull JsonNode node) {
    return new P4kReducedEntry(node, "", 0, false, new Gaps());
  }

  /**
   * Reads a list whose entries only tell together what the source states.
   *
   * @param node the node, or {@code null}
   * @param reader reads an entry
   * @param <T> the entry type
   * @return the entries in stored order with the strictest origin of the list; without a value when
   *     something of it cannot be used, and with the node's gap when it holds no list
   */
  @NotNull
  static <T> P4kSourced<List<T>> readList(
      @Nullable JsonNode node, @NotNull Function<P4kReducedEntry, @Nullable T> reader) {
    if (node == null || !P4kReducedCells.value(node).isArray()) {
      return P4kSourced.missing(P4kReducedCells.gap(node));
    }
    P4kReducedEntry list = of(node);
    List<T> entries = list.entries(reader);
    list.gaps.unreadable.addAll(P4kReducedCells.unreadable(node, ""));
    P4kGap gap = list.gap();
    return gap == null
        ? new P4kSourced<>(entries, P4kReducedCells.strictest(node))
        : P4kSourced.missing(gap);
  }

  /**
   * Tells why the part is not usable as a whole.
   *
   * @return {@link P4kGap#UNREADABLE} when a value cannot be read, {@link P4kGap#UNKNOWN} when only
   *     fields are lacking, {@code null} when everything could be used
   */
  @Nullable
  P4kGap gap() {
    if (!gaps.unreadable.isEmpty()) {
      return P4kGap.UNREADABLE;
    }
    return gaps.lacking ? P4kGap.UNKNOWN : null;
  }

  /**
   * Lists the values of the part that cannot be read.
   *
   * @return a view of their paths, without list indexes
   */
  @NotNull
  @UnmodifiableView
  NavigableSet<String> unreadable() {
    return Collections.unmodifiableNavigableSet(gaps.unreadable);
  }

  /**
   * Returns the entry as stored.
   *
   * @return the entry
   */
  @NotNull
  JsonNode cell() {
    return cell;
  }

  /**
   * Returns the entry's place in its list.
   *
   * @return the place, counted from zero
   */
  int place() {
    return place;
  }

  /**
   * Whether the entry holds an object.
   *
   * @return {@code false} for a value the source leaves out as well
   */
  boolean isObject() {
    return P4kReducedCells.value(cell).isObject();
  }

  /**
   * Returns the strictest origin of everything in the entry.
   *
   * @return the origin
   */
  @NotNull
  P4kValueOrigin strictest() {
    return P4kReducedCells.strictest(cell);
  }

  /**
   * Returns the strictest origin of the entry's own cell and of some of its fields.
   *
   * @param names the fields
   * @return the origin
   */
  @NotNull
  P4kValueOrigin originWith(@NotNull String... names) {
    P4kValueOrigin origin = P4kReducedCells.origin(cell);
    for (String name : names) {
      origin = origin.and(P4kReducedCells.origin(P4kReducedCells.child(cell, name)));
    }
    return origin;
  }

  /**
   * Reads the entry itself, for a list of plain values.
   *
   * @param reader reads the value
   * @param <T> the value type
   * @return the value, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  <T> T own(@NotNull Function<JsonNode, P4kSourced<T>> reader) {
    P4kSourced<T> read = reader.apply(cell);
    note(path, read);
    return read.value();
  }

  /**
   * Reads the entry itself, for a list that holds a value in every place.
   *
   * @param reader reads the value
   * @param <T> the value type
   * @return the value, or {@code null} when it cannot be used
   */
  @Nullable
  <T> T required(@NotNull Function<JsonNode, P4kSourced<T>> reader) {
    T value = own(reader);
    if (value == null) {
      gaps.unreadable.add(path);
    }
    return value;
  }

  /**
   * Reads a field with its origin.
   *
   * @param name the field
   * @param reader reads the value
   * @param <T> the value type
   * @return the value with its origin, or why there is none
   */
  @NotNull
  <T> P4kSourced<T> sourced(
      @NotNull String name, @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    if (!isObject()) {
      if (!noted) {
        gaps.unreadable.add(path);
      }
      return P4kSourced.absent();
    }
    P4kSourced<T> read = reader.apply(P4kReducedCells.child(cell, name));
    note(path(name), read);
    return read;
  }

  /**
   * Reads a text.
   *
   * @param name the field
   * @return the text, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  String text(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedText).value();
  }

  /**
   * Reads a record link.
   *
   * @param name the field
   * @return the GUID, or {@code null} for no link, a dangling one and one that cannot be used
   */
  @Nullable
  String link(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedLink).value();
  }

  /**
   * Reads a finite number.
   *
   * @param name the field
   * @return the number, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  Double number(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedNumber).value();
  }

  /**
   * Reads a whole number that fits an {@code int}.
   *
   * @param name the field
   * @return the number, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  Integer integer(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedInteger).value();
  }

  /**
   * Reads a whole number.
   *
   * @param name the field
   * @return the number, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  Long whole(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedWhole).value();
  }

  /**
   * Reads a boolean.
   *
   * @param name the field
   * @return the boolean, or {@code null} when the source leaves it out or it cannot be used
   */
  @Nullable
  Boolean bool(@NotNull String name) {
    return sourced(name, P4kReducedCells::sourcedBool).value();
  }

  /**
   * Enters an object.
   *
   * @param name the field
   * @return the object; one the source leaves out has no fields
   */
  @NotNull
  P4kReducedEntry in(@NotNull String name) {
    P4kSourced<JsonNode> object =
        sourced(name, node -> container(node, P4kReducedCells.value(node).isObject()));
    return new P4kReducedEntry(
        P4kReducedCells.child(cell, name), path(name), 0, object.value() == null, gaps);
  }

  /**
   * Reads a list.
   *
   * @param name the field
   * @param reader reads an entry
   * @param <T> the entry type
   * @return the entries in stored order, empty when the source leaves the list out or it cannot be
   *     used
   */
  @NotNull
  <T> List<T> list(@NotNull String name, @NotNull Function<P4kReducedEntry, @Nullable T> reader) {
    P4kSourced<JsonNode> list =
        sourced(name, node -> container(node, P4kReducedCells.value(node).isArray()));
    return list.value() == null
        ? List.of()
        : new P4kReducedEntry(list.value(), path(name), 0, false, gaps).entries(reader);
  }

  /**
   * Reads a list of texts.
   *
   * @param name the field
   * @return the texts in stored order, empty when the source leaves the list out or it cannot be
   *     used
   */
  @NotNull
  List<String> texts(@NotNull String name) {
    return list(name, entry -> entry.required(P4kReducedCells::sourcedText));
  }

  @NotNull
  private <T> List<T> entries(@NotNull Function<P4kReducedEntry, @Nullable T> reader) {
    List<JsonNode> cells = P4kReducedCells.elements(cell);
    List<T> entries = new ArrayList<>(cells.size());
    for (int index = 0; index < cells.size(); index++) {
      entries.add(reader.apply(new P4kReducedEntry(cells.get(index), path, index, false, gaps)));
    }
    return entries;
  }

  @NotNull
  private static P4kSourced<JsonNode> container(@NotNull JsonNode node, boolean matches) {
    return matches
        ? new P4kSourced<>(node, P4kValueOrigin.ENCRYPTED)
        : P4kSourced.missing(P4kReducedCells.gap(node));
  }

  @NotNull
  private String path(@NotNull String name) {
    return path.isEmpty() ? name : path + '.' + name;
  }

  private void note(@NotNull String where, @NotNull P4kSourced<?> read) {
    if (read.gap() == P4kGap.UNREADABLE) {
      gaps.unreadable.add(where);
    } else if (read.gap() == P4kGap.UNKNOWN) {
      gaps.lacking = true;
    }
  }
}

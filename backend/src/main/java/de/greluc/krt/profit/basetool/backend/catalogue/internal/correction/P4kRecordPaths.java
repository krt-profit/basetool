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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoMount;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDraft;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPartlyRead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipCargo;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads and replaces the value a correction path reaches in a parsed P4K record (REQ-P4K-091): it
 * walks the record components by name, sees through a {@link P4kSourced} component or list entry to
 * its value, narrows a list to the entry a selector names, and rebuilds every record on the way
 * through its canonical constructor, so the records stay immutable. What {@link
 * P4kCorrectedOrigins} says decides the origin of a replaced value and of what encloses it.
 */
final class P4kRecordPaths {

  /** The component of a record's root that is its address and never a corrected value. */
  static final String GUID = "guid";

  /** The localised text whose English form is a display name rather than an internal game text. */
  private static final String DISPLAY_NAME = "name";

  /** The scalar types a path may end at, besides a record. */
  private static final Set<Class<?>> SCALARS =
      Set.of(String.class, Integer.class, Long.class, Double.class, Boolean.class);

  /**
   * The values the reader joins with others of the export while it reads, which no path names: a
   * corrected one would not reach what was derived from it.
   */
  private static final Set<Class<?>> JOINED_VALUES =
      Set.of(
          P4kItemFacts.class,
          P4kItemLoadoutValues.class,
          P4kComponentValue.class,
          P4kCargoMount.class);

  /** Non-instantiable. */
  private P4kRecordPaths() {}

  /**
   * The value a path reaches in a record.
   *
   * @param value the value, {@code null} when the record holds none there
   */
  record Located(@Nullable Object value) {}

  /**
   * What a path reaches in a record class.
   *
   * @param type the generic Java type of the value
   * @param gameText whether the value is or lies in a game text other than a display name
   * @param holder the record class whose component holds the value, or the list with it
   * @param component the component's name
   * @param entry whether the value is an entry of the component's list
   */
  record Target(
      @NotNull Type type,
      boolean gameText,
      @NotNull Class<?> holder,
      @NotNull String component,
      boolean entry) {}

  /**
   * Resolves what a path reaches in a record class, without a record.
   *
   * @param root the record class of a catalogue kind
   * @param path the path
   * @param index the entry of the list the path reaches, or {@code null} for the value itself
   * @return the value's type
   * @throws IllegalArgumentException when the path names no component, reaches a list without an
   *     index, an index on something other than a list, the record's GUID, an origin, a value the
   *     reader joins with others, or a value of a type no correction holds
   */
  @NotNull
  static Target target(
      @NotNull Class<? extends Record> root,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index) {
    if (GUID.equals(path.segments().getFirst().component())) {
      throw new IllegalArgumentException(
          "The record's GUID is its address, not a corrected value.");
    }
    Type type = root;
    Class<?> holder = root;
    boolean gameText = false;
    for (P4kCorrectionPath.Segment segment : path.segments()) {
      holder = recordClass(type, segment);
      RecordComponent component = component(holder, segment.component());
      if (component.getType() == P4kValueOrigin.class) {
        throw new IllegalArgumentException("An origin is no corrected value: " + path.text());
      }
      type = unwrap(component.getGenericType());
      requireOwnPlace(type, path);
      gameText |= type == P4kLocalisedText.class && !DISPLAY_NAME.equals(segment.component());
      if (segment.selector() != null) {
        type = unwrap(elementType(type, path));
        requireOwnPlace(type, path);
        if (segment.selector() instanceof P4kCorrectionPath.Where where) {
          Type keyType =
              unwrap(component(recordClass(type, segment), where.component()).getGenericType());
          if (keyType != int.class && !SCALARS.contains(keyType)) {
            throw new IllegalArgumentException("A selector compares a plain value: " + path.text());
          }
        }
      }
    }
    if (index != null) {
      type = unwrap(elementType(type, path));
      requireOwnPlace(type, path);
    } else if (List.class.isAssignableFrom(rawClass(type))) {
      throw new IllegalArgumentException("A list is corrected one entry at a time: " + path.text());
    }
    Class<?> leaf = rawClass(type);
    if (!SCALARS.contains(leaf) && !leaf.isRecord()) {
      throw new IllegalArgumentException("No correction holds a " + leaf.getSimpleName() + ".");
    }
    if (leaf == P4kShipCargo.class) {
      throw new IllegalArgumentException("A ship's cargo is corrected one capacity at a time.");
    }
    return new Target(
        type,
        gameText,
        holder,
        path.segments().getLast().component(),
        index != null || path.endsAtEntry());
  }

  /**
   * Refuses a value the reader joins with others.
   *
   * @param type the type a path reaches
   * @param path the path, for the message
   * @throws IllegalArgumentException when the value is one of {@link #JOINED_VALUES}
   */
  private static void requireOwnPlace(@NotNull Type type, @NotNull P4kCorrectionPath path) {
    if (JOINED_VALUES.contains(rawClass(type))) {
      throw new IllegalArgumentException(
          "The export states no such value in one place: " + path.text());
    }
  }

  /**
   * Reads the value a path reaches.
   *
   * @param root the record
   * @param path the path, one {@link #target} accepts for the record's class
   * @param index the list entry, or {@code null} for the value itself
   * @return the value, or {@code null} when the path reaches nothing: a record on the way is
   *     absent, a position lies past the list's end, or a selector matches no entry or several
   */
  @Nullable
  static Located read(
      @NotNull Record root, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    Reached reached = reach(root, path, index);
    return reached == null ? null : reached.located();
  }

  /**
   * What a path reaches.
   *
   * @param located the value
   * @param inDraft whether it lies in a {@link P4kDraft}
   */
  private record Reached(@NotNull Located located, boolean inDraft) {}

  /**
   * Resolves selectors and a separate list index to one positional address.
   *
   * @param root the record just before the change
   * @param path the field or selected entry
   * @param index the list entry, or {@code null} for the field itself
   * @return the address, or {@code null} when the target is missing
   */
  @Nullable
  static List<P4kCorrectionPath.Segment> address(
      @NotNull Record root, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    List<P4kCorrectionPath.Segment> steps = new ArrayList<>(path.segments().size());
    return reach(root, path, index, steps) == null ? null : List.copyOf(steps);
  }

  @Nullable
  private static Reached reach(
      @NotNull Record root, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    return reach(root, path, index, null);
  }

  @Nullable
  private static Reached reach(
      @NotNull Record root,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index,
      @Nullable List<P4kCorrectionPath.Segment> steps) {
    Object node = root;
    boolean inDraft = false;
    List<P4kCorrectionPath.Segment> segments = path.segments();
    for (int i = 0; i < segments.size(); i++) {
      if (!(node instanceof Record record)) {
        return null;
      }
      P4kCorrectionPath.Segment segment = segments.get(i);
      Object stored = get(record, component(record.getClass(), segment.component()));
      inDraft |= stored instanceof P4kSourced<?> sourced && sourced.draft() != null;
      node = unwrapValue(stored);
      if (segment.selector() != null) {
        if (!(node instanceof List<?> list)) {
          return null;
        }
        int position = position(list, segment.selector());
        if (position < 0) {
          return null;
        }
        node = unwrapValue(list.get(position));
        if (steps != null) {
          segment =
              new P4kCorrectionPath.Segment(
                  segment.component(), new P4kCorrectionPath.At(position));
        }
      } else if (steps != null && index != null && i == segments.size() - 1) {
        segment =
            new P4kCorrectionPath.Segment(segment.component(), new P4kCorrectionPath.At(index));
      }
      if (steps != null) {
        steps.add(segment);
      }
    }
    if (index == null) {
      return new Reached(new Located(node), inDraft);
    }
    if (!(node instanceof List<?> list) || index >= list.size()) {
      return null;
    }
    return new Reached(new Located(unwrapValue(list.get(index))), inDraft);
  }

  /**
   * Replaces the value a path reaches, or the list entry at an index.
   *
   * @param root the record
   * @param path a path {@link #read} reaches in the record
   * @param index the list entry, or {@code null} for the value itself
   * @param value the new value, of the path's {@link Target} type
   * @return the record with the value replaced
   * @throws IllegalArgumentException when a record on the way cannot hold the value
   */
  @NotNull
  static Record replace(
      @NotNull Record root,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index,
      @Nullable Object value) {
    Leaf leaf =
        index == null
            ? (existing, sourced) -> replaced(value, existing, sourced)
            : (list, _) -> {
              List<?> entries = (List<?>) Objects.requireNonNull(list);
              Object entry = entries.get(index);
              return edited(
                  entries,
                  index,
                  replaced(value, unwrapValue(entry), entry instanceof P4kSourced<?>));
            };
    return (Record) Objects.requireNonNull(rebuild(root, path.segments(), 0, leaf).value());
  }

  /**
   * Removes the list entry at an index.
   *
   * @param root the record
   * @param path a path {@link #read} reaches in the record, ending at a list
   * @param index the entry to remove
   * @return the record without the entry
   */
  @NotNull
  static Record remove(@NotNull Record root, @NotNull P4kCorrectionPath path, int index) {
    Leaf leaf =
        (list, _) -> {
          List<Object> rest = new ArrayList<>((List<?>) Objects.requireNonNull(list));
          rest.remove(index);
          return new Change(Collections.unmodifiableList(rest), false, entryPlace(index), true);
        };
    return (Record) Objects.requireNonNull(rebuild(root, path.segments(), 0, leaf).value());
  }

  /**
   * A changed value.
   *
   * @param value the value
   * @param uncovered whether the origin of what encloses it no longer covers it
   * @param place the place of the corrected value below this one, as {@link P4kDraft#holes} names
   *     it
   * @param removal whether the corrected value is an entry that was taken out
   */
  private record Change(
      @Nullable Object value, boolean uncovered, @NotNull String place, boolean removal) {

    /** The same change seen from what holds the value. */
    @NotNull
    private Change in(@NotNull Object holder, @NotNull String step) {
      return new Change(holder, uncovered, step + place, removal);
    }
  }

  /** Turns the value a path ends at into its replacement. */
  @FunctionalInterface
  private interface Leaf {

    /**
     * Replaces the value.
     *
     * @param existing the value
     * @param sourced whether a {@link P4kSourced} holds it
     * @return the change
     */
    @NotNull
    Change apply(@Nullable Object existing, boolean sourced);
  }

  @NotNull
  private static Change replaced(
      @Nullable Object value, @Nullable Object existing, boolean sourced) {
    Object carried = P4kCorrectedOrigins.carry(value, existing);
    return new Change(
        carried, P4kCorrectedOrigins.uncovered(carried, existing, sourced), "", false);
  }

  /**
   * A value a path reaches in an entry of a list.
   *
   * @param list the list
   * @param entry the entry
   * @param rest the path from the entry to the value, which leads through no further list
   */
  record InEntry(
      @NotNull List<Record> list, @NotNull Record entry, @NotNull P4kCorrectionPath rest) {}

  /**
   * Finds the entry of a list a path leads into.
   *
   * @param root the record
   * @param path the path
   * @param place the list's place, its components joined by {@code .}
   * @return the entry, or {@code null} when the path does not lead to a value of one entry
   */
  @Nullable
  static InEntry inEntry(
      @NotNull Record root, @NotNull P4kCorrectionPath path, @NotNull String place) {
    List<P4kCorrectionPath.Segment> segments = path.segments();
    int depth = P4kCorrectionPath.parse(place).segments().size();
    if (segments.size() <= depth || !path.place(depth).equals(place)) {
      return null;
    }
    P4kCorrectionPath.Selector selector = segments.get(depth - 1).selector();
    P4kCorrectionPath rest = new P4kCorrectionPath(segments.subList(depth, segments.size()));
    if (selector == null || rest.segments().stream().anyMatch(below -> below.selector() != null)) {
      return null;
    }
    List<Record> entries = entries(root, place);
    int position = position(entries, selector);
    return position < 0 ? null : new InEntry(entries, entries.get(position), rest);
  }

  /**
   * Reads the entries of a list of records.
   *
   * @param root the record
   * @param place the list's place, its components joined by {@code .}
   * @return the entries, empty when the record holds no such list or only a draft of it
   */
  @NotNull
  @Unmodifiable
  static List<Record> entries(@NotNull Record root, @NotNull String place) {
    Reached reached = reach(root, P4kCorrectionPath.parse(place), null);
    return reached != null
            && !reached.inDraft()
            && reached.located().value() instanceof List<?> list
        ? list.stream().map(P4kRecordPaths::unwrapValue).map(Record.class::cast).toList()
        : List.of();
  }

  /**
   * Tells whether a path leads into a part that is only usable as a whole and still lacks a value.
   *
   * @param root the record
   * @param path the path of a value or of a list
   * @return {@code true} in a {@link P4kDraft} and for a list with an entry nobody can read
   */
  static boolean isUnread(@NotNull Record root, @NotNull P4kCorrectionPath path) {
    Reached reached = reach(root, path, null);
    if (reached == null || reached.inDraft()) {
      return reached != null;
    }
    return reached.located().value() instanceof List<?> list
        && list.stream()
            .anyMatch(entry -> entry instanceof P4kSourced<?> sourced && sourced.keepsStored());
  }

  /**
   * Rebuilds a record with the value below one of its components replaced.
   *
   * @param node the record
   * @param segments the path's segments
   * @param i the segment naming the component of {@code node}
   * @param leaf turns the value the last segment reaches into its replacement
   * @return the rebuilt record
   */
  @NotNull
  private static Change rebuild(
      @NotNull Record node,
      @NotNull List<P4kCorrectionPath.Segment> segments,
      int i,
      @NotNull Leaf leaf) {
    P4kCorrectionPath.Segment segment = segments.get(i);
    RecordComponent component = component(node.getClass(), segment.component());
    Object stored = get(node, component);
    Object value = unwrapValue(stored);
    boolean last = i == segments.size() - 1;
    Change change;
    if (segment.selector() == null) {
      change =
          last
              ? leaf.apply(value, stored instanceof P4kSourced<?>)
              : rebuild((Record) Objects.requireNonNull(value), segments, i + 1, leaf);
    } else {
      List<?> list = (List<?>) Objects.requireNonNull(value);
      int position = position(list, segment.selector());
      Object entry = unwrapValue(list.get(position));
      change =
          edited(
              list,
              position,
              last
                  ? leaf.apply(entry, list.get(position) instanceof P4kSourced<?>)
                  : rebuild((Record) Objects.requireNonNull(entry), segments, i + 1, leaf));
    }
    Map<String, Object> changes = new HashMap<>();
    changes.put(
        component.getName(),
        stored instanceof P4kSourced<?> sourced ? sourced(change, sourced) : change.value());
    if (change.uncovered() && P4kCorrectedOrigins.hasOrigin(node)) {
      changes.put(P4kCorrectedOrigins.ORIGIN, P4kValueOrigin.ENCRYPTED);
    }
    boolean whole = last && segment.selector() == null && !(value instanceof List<?>);
    if (whole && node instanceof P4kPartlyRead part) {
      Set<String> unread = new HashSet<>(part.unread());
      unread.remove(component.getName());
      changes.put(P4kPartlyRead.UNREAD, unread);
    }
    return change.in(with(node, changes), "." + component.getName());
  }

  /**
   * Puts a changed value into the cell that held the old one.
   *
   * @param change the change
   * @param held the old cell
   * @return the cell with its origin, {@link P4kValueOrigin#ENCRYPTED} for a value it does not
   *     cover; a draft while another value of it is missing
   */
  @NotNull
  private static P4kSourced<Object> sourced(@NotNull Change change, @NotNull P4kSourced<?> held) {
    P4kDraft<?> draft = held.draft();
    P4kGap gap = held.gap();
    Object value = change.value();
    if (draft == null || gap == null || value == null) {
      return new P4kSourced<>(value, change.uncovered() ? P4kValueOrigin.ENCRYPTED : held.origin());
    }
    String place = change.place().startsWith(".") ? change.place().substring(1) : change.place();
    return P4kSourced.partly(
        new P4kDraft<>(
            value,
            change.uncovered() ? P4kValueOrigin.ENCRYPTED : draft.origin(),
            change.removal() ? draft.holesWithoutEntry(place) : draft.holesWithout(place)),
        gap);
  }

  @NotNull
  private static String entryPlace(int index) {
    return "[" + index + "]";
  }

  /**
   * Copies a list with one entry changed.
   *
   * @param list the list
   * @param index the entry
   * @param change the entry's change
   * @return the change of the list, whose unmodifiable copy may hold {@code null} entries as the
   *     original did
   */
  @NotNull
  private static Change edited(@NotNull List<?> list, int index, @NotNull Change change) {
    List<Object> copy = new ArrayList<>(list);
    copy.set(
        index,
        copy.get(index) instanceof P4kSourced<?> held ? sourced(change, held) : change.value());
    return change.in(Collections.unmodifiableList(copy), entryPlace(index));
  }

  /**
   * Finds the entry a selector names.
   *
   * @param list the list
   * @param selector the selector
   * @return the entry's position, or {@code -1} when it names none or several
   */
  private static int position(@NotNull List<?> list, @NotNull P4kCorrectionPath.Selector selector) {
    return switch (selector) {
      case P4kCorrectionPath.At at -> at.index() < list.size() ? at.index() : -1;
      case P4kCorrectionPath.Where where -> matching(list, where);
    };
  }

  /**
   * Finds the one entry whose component holds the selector's value.
   *
   * @param list the list of records
   * @param where the selector
   * @return the entry's position, or {@code -1} when none or several match
   */
  private static int matching(@NotNull List<?> list, @NotNull P4kCorrectionPath.Where where) {
    int found = -1;
    for (int i = 0; i < list.size(); i++) {
      if (unwrapValue(list.get(i)) instanceof Record entry
          && where
              .value()
              .equals(
                  String.valueOf(
                      unwrapValue(get(entry, component(entry.getClass(), where.component())))))) {
        if (found >= 0) {
          return -1;
        }
        found = i;
      }
    }
    return found;
  }

  /**
   * Creates a copy of a record with the values of some components replaced.
   *
   * @param node the record
   * @param changes the new values by component name
   * @return the copy, built through the canonical constructor
   * @throws IllegalArgumentException when the record cannot hold the value
   */
  @NotNull
  static Record with(@NotNull Record node, @NotNull Map<String, Object> changes) {
    RecordComponent[] components = node.getClass().getRecordComponents();
    Class<?>[] types = new Class<?>[components.length];
    Object[] values = new Object[components.length];
    for (int i = 0; i < components.length; i++) {
      types[i] = components[i].getType();
      values[i] =
          changes.containsKey(components[i].getName())
              ? changes.get(components[i].getName())
              : get(node, components[i]);
    }
    try {
      return node.getClass().getDeclaredConstructor(types).newInstance(values);
    } catch (InvocationTargetException e) {
      throw new IllegalArgumentException(
          node.getClass().getSimpleName()
              + " cannot hold the value of "
              + String.join(", ", changes.keySet()),
          e);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Cannot rebuild " + node.getClass().getSimpleName(), e);
    }
  }

  /**
   * Finds a record component by name.
   *
   * @param type the record class
   * @param name the component's name
   * @return the component
   * @throws IllegalArgumentException when the record has no such component
   */
  @NotNull
  static RecordComponent component(@NotNull Class<?> type, @NotNull String name) {
    for (RecordComponent component : type.getRecordComponents()) {
      if (component.getName().equals(name)) {
        return component;
      }
    }
    throw new IllegalArgumentException(name + " is no component of " + type.getSimpleName() + ".");
  }

  /**
   * Reads a component's value.
   *
   * @param node the record
   * @param component the component
   * @return its value
   */
  @Nullable
  static Object get(@NotNull Record node, @NotNull RecordComponent component) {
    try {
      return component.getAccessor().invoke(node);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Cannot read " + component.getName(), e);
    }
  }

  /**
   * Sees through a {@link P4kSourced} to its value or its draft.
   *
   * @param stored a component's value
   * @return what could be read of the sourced value, or the value itself
   */
  @Nullable
  private static Object unwrapValue(@Nullable Object stored) {
    return stored instanceof P4kSourced<?> sourced ? sourced.readable() : stored;
  }

  /**
   * Sees through a {@link P4kSourced} type to its value type.
   *
   * @param type a component's generic type
   * @return the type argument of a sourced type, or the type itself
   */
  @NotNull
  private static Type unwrap(@NotNull Type type) {
    return type instanceof ParameterizedType parameterized
            && parameterized.getRawType() == P4kSourced.class
        ? parameterized.getActualTypeArguments()[0]
        : type;
  }

  /**
   * Returns the element type of a list type.
   *
   * @param type the type
   * @param path the path, for the message
   * @return the element type
   * @throws IllegalArgumentException when the type is no list
   */
  @NotNull
  private static Type elementType(@NotNull Type type, @NotNull P4kCorrectionPath path) {
    if (type instanceof ParameterizedType parameterized
        && parameterized.getRawType() == List.class) {
      return parameterized.getActualTypeArguments()[0];
    }
    throw new IllegalArgumentException("Only a list has entries: " + path.text());
  }

  /**
   * Returns the record class a segment's component lies in.
   *
   * @param type the type reached so far
   * @param segment the segment
   * @return the record class
   * @throws IllegalArgumentException when the type is no record
   */
  @NotNull
  private static Class<?> recordClass(
      @NotNull Type type, @NotNull P4kCorrectionPath.Segment segment) {
    Class<?> raw = rawClass(type);
    if (!raw.isRecord()) {
      throw new IllegalArgumentException(
          segment.component() + " lies in a value without components.");
    }
    return raw;
  }

  /**
   * Returns the class of a type.
   *
   * @param type a class or a parameterized type
   * @return the class
   */
  @NotNull
  private static Class<?> rawClass(@NotNull Type type) {
    if (type instanceof Class<?> c) {
      return c;
    }
    if (type instanceof ParameterizedType parameterized
        && parameterized.getRawType() instanceof Class<?> c) {
      return c;
    }
    throw new IllegalArgumentException("No correction reaches a " + type.getTypeName() + ".");
  }
}

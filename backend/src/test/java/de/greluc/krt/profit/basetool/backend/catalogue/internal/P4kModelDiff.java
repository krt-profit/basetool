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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKey;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Tells what the reader makes of a changed catalogue: the parts of the model that differ, down to
 * the values of a record and the entries of the catalogue's lists. A list a record holds is one
 * value.
 */
final class P4kModelDiff {

  /** The components that name the values of their part nobody can read. */
  private static final Pattern TELLING = Pattern.compile("\\.(unread\\w*|unusable)([.\\[].*)?$");

  /** The changed parts. */
  private final List<Change> changes = new ArrayList<>();

  /** Non-instantiable from outside; see {@link #between}. */
  private P4kModelDiff() {}

  /** What became of a part of the model. */
  enum Mark {
    /** It has no value, for the reason of its gap. */
    MISSING,

    /** It names values nobody can read. */
    TELLS,

    /** It is {@code null}. */
    NULL,

    /** It has the same value of another origin. */
    ORIGIN,

    /** It has another value. */
    OTHER
  }

  /**
   * A part of the model that is read differently.
   *
   * @param path its path
   * @param owner the GUID of the record it belongs to, or {@code null}
   * @param mark what became of it
   * @param gap why it has no value, or {@code null}
   * @param told the values nobody can read that it newly names
   * @param value its new value
   */
  record Change(
      @NotNull String path,
      @Nullable UUID owner,
      @NotNull Mark mark,
      @Nullable P4kGap gap,
      @NotNull Set<String> told,
      @Nullable Object value) {}

  /**
   * A part of the model while it is compared.
   *
   * @param path its path
   * @param owner the GUID of the record it belongs to, or {@code null}
   * @param inList whether it belongs to an entry of a list
   */
  private record Part(@NotNull String path, @Nullable UUID owner, boolean inList) {

    @NotNull
    private Part field(@NotNull String name) {
      return new Part(path + "." + name, owner, inList);
    }

    @NotNull
    private Part entry(@Nullable Object key) {
      return new Part(path + "[" + key + "]", owner, true);
    }

    /** The same part, owned by the value if that is a record of the catalogue. */
    @NotNull
    private Part ownedBy(@NotNull Object value) {
      UUID guid =
          switch (value) {
            case P4kRecord one -> one.parsedGuid();
            case P4kLoadoutDto one -> P4kGuids.parse(one.entityGuid());
            case P4kShipStoreSlug one -> one.identity().parsedGuid();
            default -> null;
          };
      return guid == null ? this : new Part(path, guid, inList);
    }
  }

  /**
   * Compares two readings.
   *
   * @param before the reading of the valid catalogue
   * @param after the reading of the changed one
   * @return the parts that differ
   */
  @NotNull
  static List<Change> between(@NotNull Record before, @NotNull Record after) {
    P4kModelDiff diff = new P4kModelDiff();
    diff.compare(new Part("", null, false), before, after);
    return diff.changes;
  }

  private void compare(@NotNull Part part, @Nullable Object before, @Nullable Object after) {
    if (Objects.equals(before, after)) {
      return;
    }
    if (before instanceof Record one
        && !(one instanceof P4kSourced<?>)
        && !(one instanceof P4kLocalisedText)
        && after != null
        && one.getClass() == after.getClass()) {
      Part owned = part.ownedBy(one);
      for (RecordComponent component : one.getClass().getRecordComponents()) {
        Method accessor = component.getAccessor();
        compare(owned.field(component.getName()), value(accessor, one), value(accessor, after));
      }
    } else if (before instanceof P4kGameTexts && after instanceof P4kGameTexts) {
      compare(part, texts(before), texts(after));
    } else if (before instanceof Map<?, ?> one && after instanceof Map<?, ?> other) {
      Set<Object> keys = new HashSet<>(one.keySet());
      keys.addAll(other.keySet());
      keys.forEach(key -> compare(part.entry(key), one.get(key), other.get(key)));
    } else if (before instanceof Set<?> one && after instanceof Set<?> other) {
      Stream.concat(one.stream(), other.stream())
          .distinct()
          .filter(entry -> one.contains(entry) != other.contains(entry))
          .forEach(entry -> add(part.entry(entry), null, other.contains(entry)));
    } else if (!part.inList()
        && before instanceof List<?> one
        && after instanceof List<?> other
        && one.size() == other.size()) {
      for (int index = 0; index < one.size(); index++) {
        compare(part.entry(index), one.get(index), other.get(index));
      }
    } else {
      add(part, before, after);
    }
  }

  private void add(@NotNull Part part, @Nullable Object before, @Nullable Object after) {
    Set<String> told = told(part.path(), after);
    told.removeAll(told(part.path(), before));
    P4kGap gap = after instanceof P4kSourced<?> sourced ? sourced.gap() : null;
    Mark mark;
    if (gap != null) {
      mark = Mark.MISSING;
    } else if (!told.isEmpty()) {
      mark = Mark.TELLS;
    } else if (after == null) {
      mark = Mark.NULL;
    } else {
      mark = isSameValue(before, after) ? Mark.ORIGIN : Mark.OTHER;
    }
    changes.add(new Change(part.path(), part.owner(), mark, gap, told, usable(after)));
  }

  private static boolean isSameValue(@Nullable Object before, @NotNull Object after) {
    return before instanceof P4kSourced<?> one
        && after instanceof P4kSourced<?> other
        && Objects.equals(one.value(), other.value());
  }

  /**
   * What a value says nobody can read, by its path within the model or by its name; an entry that
   * is {@code null} says so itself.
   */
  @NotNull
  private static Set<String> told(@NotNull String path, @Nullable Object value) {
    Set<String> told = new HashSet<>();
    collectTold(path, value, told);
    return told;
  }

  private static void collectTold(
      @NotNull String path, @Nullable Object value, @NotNull Set<String> told) {
    switch (value) {
      case null -> {}
      case P4kSourced<?> sourced -> {
        collectTold(path, sourced.gap(), told);
        collectTold(path, sourced.value(), told);
      }
      case P4kGap gap when gap == P4kGap.UNREADABLE -> told.add(path);
      case P4kLocalisedText text when P4kLocalisedText.isUnreadable(text) -> told.add(path);
      case P4kUnreadKey key -> told.add(key.dataset() + "." + key.field());
      case Boolean flag when flag && TELLING.matcher(path).find() -> told.add(path);
      case String name when TELLING.matcher(path).find() -> told.add(path + "." + name);
      case Collection<?> entries ->
          entries.forEach(entry -> {
            if (entry == null) {
              told.add(path);
            }
            collectTold(path, entry, told);
          });
      case Map<?, ?> entries ->
          entries.forEach((key, entry) -> collectTold(path + "." + key, entry, told));
      case Record one -> {
        for (RecordComponent component : one.getClass().getRecordComponents()) {
          collectTold(path + "." + component.getName(), value(component.getAccessor(), one), told);
        }
      }
      default -> {}
    }
  }

  /** The texts by key. */
  @Nullable
  private static Object texts(@NotNull Object texts) {
    return ReflectionTestUtils.getField(texts, "byKey");
  }

  /** A value without its draft, whose holes tell a correction more than an import. */
  @Nullable
  private static Object usable(@Nullable Object value) {
    return value instanceof P4kSourced<?> sourced && sourced.draft() != null
        ? P4kSourced.missing(Objects.requireNonNull(sourced.gap()))
        : value;
  }

  @Nullable
  private static Object value(@NotNull Method accessor, @NotNull Object holder) {
    try {
      accessor.setAccessible(true);
      return accessor.invoke(holder);
    } catch (IllegalAccessException | InvocationTargetException e) {
      throw new IllegalStateException(e);
    }
  }
}

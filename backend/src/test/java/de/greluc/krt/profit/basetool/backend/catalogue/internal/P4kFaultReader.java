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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Effect;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Fault;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Place;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kModelDiff.Change;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedTrees;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Tries every fault of {@link P4kCellFaults} on the reader. A fault is tried in one row and, when
 * it changes nothing there, in all of them at once, so it counts as unread only when no row shows
 * it. Each is read in a copy of the catalogue that holds only the datasets its own meets in the
 * model.
 */
@RequiredArgsConstructor
final class P4kFaultReader {

  /** Keeps a hash positive and small enough to count on from it. */
  private static final int MASK = 0xFFFF;

  /** The row a pointer leads into. */
  private static final Pattern ROW = Pattern.compile("^[^\\d]+/\\d+(?=/|$)");

  /** The place of an entry in a list of the model. */
  private static final Pattern INDEX = Pattern.compile("\\[\\d+]");

  /** What the reader makes of the dataset's copy. */
  private final Reading valid;

  /** The dataset's copy of the catalogue. */
  private final ObjectNode root;

  /** The records the valid catalogue stores nothing of. */
  private final Set<UUID> unstored;

  /** Tells which faults to read. */
  private final Predicate<Fault> wanted;

  private final List<Case> cases = new ArrayList<>();
  private final List<String> ended = new ArrayList<>();
  private final List<String> unread = new ArrayList<>();
  private final List<Case> ignored = new ArrayList<>();

  /**
   * What the reader makes of a catalogue.
   *
   * @param catalogue the held part
   * @param loadouts the streamed loadouts
   */
  private record Reading(@NotNull P4kCatalogue catalogue, @NotNull List<P4kLoadoutDto> loadouts) {

    /** Reads a catalogue as the import does. */
    @NotNull
    private static Reading ofExport(@NotNull ObjectNode root) {
      P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();
      byte[] export = P4kTestCatalogues.bytes(root);
      List<P4kLoadoutDto> loadouts = new ArrayList<>();
      reader.readLoadouts(new ByteArrayInputStream(export), loadouts::add);
      return new Reading(reader.read(new ByteArrayInputStream(export), Long.MAX_VALUE), loadouts);
    }

    /** Reads a changed copy of the catalogue this is the reading of. */
    @NotNull
    private Reading ofTree(@NotNull ObjectNode changed) {
      return new Reading(
          P4kReducedTrees.catalogue(changed, catalogue.head()), P4kReducedTrees.loadouts(changed));
    }
  }

  /**
   * What the reader makes of the faults.
   *
   * @param cases the faults it makes something of
   * @param ended the faults that end the reading, one line each
   * @param unread the places of which it reads nothing, whatever is wrong with them
   * @param ignored the faults it does not notice in the places it reads
   */
  record Readings(
      @NotNull List<Case> cases,
      @NotNull List<String> ended,
      @NotNull List<String> unread,
      @NotNull List<Case> ignored) {}

  /**
   * Reads the faults of every place of a catalogue.
   *
   * @param root the envelope, left as it is
   * @param unstored the records an import of it stores nothing of; a fault is read in another one
   *     where there is one
   * @param wanted tells which faults to read
   * @return what the reader makes of the faults
   */
  @NotNull
  static Readings read(
      @NotNull ObjectNode root, @NotNull Set<UUID> unstored, @NotNull Predicate<Fault> wanted) {
    Reading export = Reading.ofExport(root);
    Reading valid = export.ofTree(root);
    if (!valid.equals(export)) {
      throw new IllegalStateException("The tree of the catalogue is not read like its export");
    }
    Map<String, List<Place>> datasets =
        P4kCellFaults.places(root).stream()
            .collect(
                Collectors.groupingBy(
                    place -> P4kFaultPlan.dataset(place.path()),
                    LinkedHashMap::new,
                    Collectors.toList()));
    Map<String, Set<String>> fed =
        datasets.keySet().parallelStream()
            .collect(
                Collectors.toConcurrentMap(
                    dataset -> dataset, dataset -> fedBy(dataset, root, valid)));
    List<P4kFaultReader> readers =
        datasets.entrySet().parallelStream()
            .map(dataset -> {
              ObjectNode copy = withMet(dataset.getKey(), fed, root);
              P4kFaultReader reader =
                  new P4kFaultReader(valid.ofTree(copy), copy, unstored, wanted);
              dataset.getValue().forEach(reader::read);
              return reader;
            })
            .toList();
    return new Readings(
        readers.stream().flatMap(reader -> reader.cases.stream()).toList(),
        readers.stream().flatMap(reader -> reader.ended.stream()).toList(),
        readers.stream().flatMap(reader -> reader.unread.stream()).toList(),
        readers.stream().flatMap(reader -> reader.ignored.stream()).toList());
  }

  /** The parts of the model a dataset feeds: those that change without it. */
  @NotNull
  private static Set<String> fedBy(
      @NotNull String dataset, @NotNull ObjectNode root, @NotNull Reading valid) {
    ObjectNode copy = root.deepCopy();
    empty(dataset, copy);
    return P4kModelDiff.between(valid, valid.ofTree(copy)).stream()
        .map(change -> INDEX.matcher(change.path()).replaceAll("[]"))
        .collect(Collectors.toSet());
  }

  /** A copy of the catalogue without the datasets that feed no part a dataset feeds as well. */
  @NotNull
  private static ObjectNode withMet(
      @NotNull String dataset, @NotNull Map<String, Set<String>> fed, @NotNull ObjectNode root) {
    ObjectNode copy = root.deepCopy();
    Set<String> parts = fed.get(dataset);
    fed.forEach((other, others) -> {
      if (!other.equals(dataset)
          && others.stream()
              .noneMatch(one -> parts.stream().anyMatch(part -> P4kFaultPlan.overlap(one, part)))) {
        empty(other, copy);
      }
    });
    return copy;
  }

  /** Takes the rows of a dataset away. */
  private static void empty(@NotNull String dataset, @NotNull ObjectNode root) {
    JsonNode holder = root;
    JsonNode held = root.get("catalog");
    String name = "catalog";
    for (String step : dataset.split("\\.", -1)) {
      holder = held;
      held = holder.path(step);
      name = step;
    }
    JsonNode rows = held.isArray() ? held : held.path("rows");
    if (rows instanceof ArrayNode list) {
      list.removeAll();
    } else {
      ((ObjectNode) holder).remove(name);
    }
  }

  /** Tries each fault some row can have at a place, except below a place that is not read. */
  private void read(@NotNull Place place) {
    if (unread.stream().anyMatch(outer -> P4kFaultPlan.leadsTo(outer, place.path()))) {
      return;
    }
    int before = cases.size() + ended.size();
    int start = place.path().hashCode() & MASK;
    List<Case> unnoticed = new ArrayList<>();
    for (List<Case> same : faults(place).values()) {
      start++;
      int already = ended.size();
      Case read = first(same, start);
      if (read != null) {
        cases.add(read);
      } else if (ended.size() == already) {
        unnoticed.add(same.getFirst());
      }
    }
    if (cases.size() + ended.size() > before) {
      ignored.addAll(unnoticed);
    } else {
      unread.add(place.path());
    }
  }

  /** The faults of a place by name, each in every row that can have it, one value per row first. */
  @NotNull
  private Map<String, List<Case>> faults(@NotNull Place place) {
    Map<String, List<Case>> faults = new LinkedHashMap<>();
    for (JsonPointer pointer : onePerRowFirst(place.pointers())) {
      for (Fault fault : P4kCellFaults.faults(place.path(), root.at(pointer))) {
        if (wanted.test(fault)) {
          faults
              .computeIfAbsent(fault.name(), _ -> new ArrayList<>())
              .add(new Case(place.path(), pointer, fault, fault.effect(), List.of()));
        }
      }
    }
    return faults;
  }

  /** The first value of each row, then the others. */
  @NotNull
  private static List<JsonPointer> onePerRowFirst(@NotNull List<JsonPointer> pointers) {
    Map<String, JsonPointer> rows = new LinkedHashMap<>();
    List<JsonPointer> others = new ArrayList<>();
    for (JsonPointer pointer : pointers) {
      Matcher row = ROW.matcher(pointer.toString());
      if (rows.putIfAbsent(row.find() ? row.group() : "", pointer) != null) {
        others.add(pointer);
      }
    }
    return Stream.concat(rows.values().stream(), others.stream()).toList();
  }

  /** Finds a row that shows a fault, one that is stored where there is one. */
  @Nullable
  private Case first(@NotNull List<Case> faults, int start) {
    Case found = read(List.of(faults.get(start % faults.size())));
    if (found == null && faults.size() > 1 && read(faults) != null) {
      List<Case> left = faults;
      while (left.size() > 1) {
        List<Case> half = left.subList(0, left.size() / 2);
        left = read(half) == null ? left.subList(half.size(), left.size()) : half;
      }
      found = read(left);
    }
    if (found == null || !found.isUnstored(unstored)) {
      return found;
    }
    Case stored = shown(faults);
    return stored == null || stored.isUnstored(unstored) ? found : stored;
  }

  /** The first of some faults that is read, a stored one before the others. */
  @Nullable
  private Case shown(@NotNull List<Case> faults) {
    Case found = null;
    for (Case one : faults) {
      Case read = read(List.of(one));
      if (read != null && !read.isUnstored(unstored)) {
        return read;
      }
      found = found == null ? read : found;
    }
    return found;
  }

  /** Reads the catalogue with some faults and puts the values back, {@code null} for no change. */
  @Nullable
  private Case read(@NotNull List<Case> faults) {
    Case first = faults.getFirst();
    List<JsonNode> before =
        faults.stream()
            .map(one -> P4kCellFaults.change(root, one.pointer(), one.fault().change()))
            .toList();
    List<Change> changes;
    try {
      changes = P4kModelDiff.between(valid, valid.ofTree(root));
    } catch (RuntimeException e) {
      if (faults.size() == 1) {
        ended.add(first + ": the reading ends with " + P4kFaultPlan.cause(e));
        return null;
      }
      return first;
    } finally {
      for (int index = 0; index < faults.size(); index++) {
        JsonNode value = before.get(index);
        P4kCellFaults.change(root, faults.get(index).pointer(), _ -> value);
      }
    }
    if (changes.isEmpty()) {
      return null;
    }
    boolean isStated =
        changes.stream()
            .map(Change::value)
            .filter(Objects::nonNull)
            .anyMatch(value -> first.fault().isReadIn(value.toString()));
    return new Case(
        first.place(),
        first.pointer(),
        first.fault(),
        isStated ? Effect.MAY_REPLACE : first.effect(),
        changes);
  }
}

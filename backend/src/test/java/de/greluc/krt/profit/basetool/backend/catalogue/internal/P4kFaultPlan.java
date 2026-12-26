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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedTrees;
import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The faults of {@link P4kCellFaults} the reader makes something of, each reading once. */
final class P4kFaultPlan {

  /** How many of a place's values are tried for one the reader reads. */
  private static final int TRIED = 4;

  /** The path of the head in a reading. */
  private static final String HEAD = ".catalogue.head";

  /** What the place of a dataset's rows ends with. */
  private static final String ROWS = ".rows";

  /** The parts of a reading that tell which record a row is. */
  private static final Pattern IDENTITY =
      Pattern.compile("(\\.head\\.unreadKeys|]\\.(guid|className|entityGuid|entityKind))$");

  /** The index of a row in a reading. */
  private static final Pattern ROW = Pattern.compile("\\[\\d+]");

  /** How far apart the tried values are, so that they lie in different records. */
  private static final int STRIDE = 7;

  /** The row a pointer leads into. */
  private static final Pattern ROW_POINTER = Pattern.compile("^[^\\d]+/\\d+(?=/|$)");

  /** Keeps a hash positive and small enough to count on from it. */
  private static final int MASK = 0xFFFF;

  /** The longest part of a message a failure shows. */
  private static final int SHOWN = 160;

  /** The valid catalogue. */
  private final ObjectNode root = new P4kFaultCatalogue().tree();

  private final Reading valid;

  /** Reads the valid catalogue. */
  P4kFaultPlan() {
    Reading export = Reading.ofExport(root);
    valid = export.ofTree(root);
    if (!valid.equals(export)) {
      throw new IllegalStateException("The tree of the catalogue is not read like its export");
    }
  }

  /**
   * Returns the valid catalogue.
   *
   * @return the envelope, changed and put back by its users
   */
  @NotNull
  ObjectNode root() {
    return root;
  }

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
   * A changed value.
   *
   * @param place the place without list indexes
   * @param pointer the value
   * @param fault what is wrong with it
   * @param effect what the change may do
   * @param touched the parts of the model the reader reads differently; what the head says of a
   *     dataset may come from several faults
   * @param owners the GUIDs of the records these parts belong to, as far as they belong to one
   */
  record Case(
      @NotNull String place,
      @NotNull JsonPointer pointer,
      @NotNull Fault fault,
      @NotNull Effect effect,
      @NotNull Set<String> touched,
      @NotNull Set<UUID> owners) {

    @Override
    @NotNull
    public String toString() {
      return place + " (" + fault.name() + ")";
    }

    /**
     * Returns the dataset the value is in.
     *
     * @return the path of the dataset
     */
    @NotNull
    String dataset() {
      return P4kFaultPlan.dataset(place);
    }

    /** Whether nothing stored may change. */
    boolean keeps() {
      return switch (effect) {
        case KEEPS, KEEPS_UNTOLD -> true;
        case MAY_REPLACE, MAY_BE_UNKNOWN, MAY_RENAME -> false;
      };
    }

    /** Whether the reader may no longer know which record the value belongs to. */
    private boolean hidesRecord() {
      return touched.stream().anyMatch(part -> IDENTITY.matcher(part).find());
    }

    private boolean collidesWith(@NotNull Case other) {
      return effect != other.effect && !(keeps() && other.keeps())
          || (hidesRecord() || other.hidesRecord()) && !Collections.disjoint(owners, other.owners)
          || overlap(pointer.toString(), other.pointer.toString())
          || touched.stream()
              .filter(part -> !part.startsWith(HEAD))
              .anyMatch(part -> other.touched.stream().anyMatch(also -> overlap(part, also)));
    }
  }

  /** The dataset of a place, or the object that holds it where the catalogue has no rows. */
  @NotNull
  private static String dataset(@NotNull String place) {
    int rows = place.indexOf('[');
    if (rows < 0) {
      return P4kPledgeSnapshot.DATASET;
    }
    String path = place.substring(0, rows);
    return path.endsWith(ROWS) ? path.substring(0, path.length() - ROWS.length()) : path;
  }

  private static boolean overlap(@NotNull String one, @NotNull String other) {
    return leadsTo(one, other) || leadsTo(other, one);
  }

  /** Whether a path is the other or leads into it. */
  private static boolean leadsTo(@NotNull String outer, @NotNull String path) {
    return path.startsWith(outer)
        && (path.length() == outer.length() || "./[=".indexOf(path.charAt(outer.length())) >= 0);
  }

  /**
   * A fault with what the reader makes of it.
   *
   * @param fault the changed value
   * @param read the parts read differently, each with a fingerprint of its new value
   */
  private record Read(@NotNull Case fault, @NotNull Map<String, Object> read) {

    /** The same fault in a record that is not stored, of which the report tells only that. */
    @NotNull
    private Read untold() {
      return fault.effect() == Effect.KEEPS
          ? new Read(
              new Case(
                  fault.place(),
                  fault.pointer(),
                  fault.fault(),
                  Effect.KEEPS_UNTOLD,
                  fault.touched(),
                  fault.owners()),
              read)
          : this;
    }

    /** What the reader makes of the fault, in whichever row it is. */
    @NotNull
    private Object anywhere() {
      return read.entrySet().stream()
          .map(part -> Map.entry(ROW.matcher(part.getKey()).replaceAll("[]"), part.getValue()))
          .collect(Collectors.toSet());
    }
  }

  /**
   * Lists the faults the reader makes something of, each reading once.
   *
   * @param unstored the records the valid catalogue stores nothing of
   * @param failures receives the faults that end the reading
   * @return the faults
   */
  @NotNull
  List<Case> cases(@NotNull Set<UUID> unstored, @NotNull List<String> failures) {
    List<Case> cases = new ArrayList<>();
    Set<List<Object>> seen = new HashSet<>();
    Map<String, List<Place>> datasets =
        P4kCellFaults.places(root).stream()
            .collect(
                Collectors.groupingBy(
                    place -> dataset(place.path()), LinkedHashMap::new, Collectors.toList()));
    List<Trial> trials =
        datasets.values().parallelStream()
            .map(places -> new Trial(valid, root.deepCopy(), unstored).run(places))
            .toList();
    for (Trial trial : trials) {
      failures.addAll(trial.failures);
      for (Read one : trial.reads) {
        if (seen.add(List.of(one.anywhere(), one.fault().effect() == Effect.KEEPS))) {
          cases.add(one.fault());
        }
      }
    }
    return cases;
  }

  /** Tries the faults of a dataset on a copy of the catalogue. */
  @RequiredArgsConstructor
  private static final class Trial {

    private final Reading valid;
    private final ObjectNode root;

    /** The records the valid catalogue stores nothing of. */
    private final Set<UUID> unstored;

    /** The faults the reader reads differently. */
    private final List<Read> reads = new ArrayList<>();

    /** The faults that end the reading. */
    private final Set<String> failures = new LinkedHashSet<>();

    /** The row to change next by effect, so that the faults of one effect spread over the rows. */
    private final Map<Effect, Integer> next = new EnumMap<>(Effect.class);

    /**
     * Tries the faults of the places the reader reads.
     *
     * @param places the places, outer ones first
     * @return this trial
     */
    @NotNull
    private Trial run(@NotNull List<Place> places) {
      List<String> ignored = new ArrayList<>();
      for (Place place : places) {
        if (ignored.stream().anyMatch(outer -> leadsTo(outer, place.path()))) {
          continue;
        }
        if (isIgnored(place)) {
          ignored.add(place.path());
        } else {
          tryAt(place);
        }
      }
      return this;
    }

    /** Whether the reader makes nothing of the first and the last fault in every row. */
    private boolean isIgnored(@NotNull Place place) {
      return Stream.<Function<List<Fault>, Fault>>of(List::getFirst, List::getLast)
          .allMatch(chosen -> {
            Map<String, Object> read = new LinkedHashMap<>();
            boolean ended =
                read(
                        place.pointers(),
                        pointer ->
                            chosen.apply(P4kCellFaults.faults(place.path(), root.at(pointer))),
                        (path, _, value) -> read.put(path, value))
                    != null;
            return !ended && read.isEmpty();
          });
    }

    /**
     * Tries every fault of a place, each in another row, until the reader reads it in a record that
     * is stored.
     */
    private void tryAt(@NotNull Place place) {
      List<JsonPointer> first = onePerRow(place.pointers());
      List<JsonPointer> others =
          place.pointers().stream().filter(pointer -> !first.contains(pointer)).toList();
      List<Fault> faults = P4kCellFaults.faults(place.path(), root.at(first.getFirst()));
      for (int fault = 0; fault < faults.size(); fault++) {
        Effect effect = faults.get(fault).effect();
        int start = next.getOrDefault(effect, place.path().hashCode() & MASK);
        int ended = failures.size();
        Read found = null;
        for (JsonPointer pointer :
            Stream.concat(spread(first, start), spread(others, start)).toList()) {
          List<Fault> there = P4kCellFaults.faults(place.path(), root.at(pointer));
          Read read = fault < there.size() ? read(place, pointer, there.get(fault)) : null;
          if (read != null && (found == null || !isUnstored(read.fault()))) {
            found = read;
          }
          if (found != null && !isUnstored(found.fault())) {
            break;
          }
        }
        if (found != null) {
          reads.add(isUnstored(found.fault()) ? found.untold() : found);
        }
        if (found != null || failures.size() > ended) {
          next.merge(effect, 1, Integer::sum);
        }
      }
    }

    /** The first value of each row, so that a row with many values gets no more faults. */
    @NotNull
    private static List<JsonPointer> onePerRow(@NotNull List<JsonPointer> pointers) {
      Map<String, JsonPointer> rows = new LinkedHashMap<>();
      for (JsonPointer pointer : pointers) {
        Matcher row = ROW_POINTER.matcher(pointer.toString());
        rows.putIfAbsent(row.find() ? row.group() : "", pointer);
      }
      return List.copyOf(rows.values());
    }

    /** Some of the values, far apart. */
    @NotNull
    private static Stream<JsonPointer> spread(@NotNull List<JsonPointer> pointers, int start) {
      return IntStream.range(0, Math.min(TRIED, pointers.size()))
          .map(tried -> (start + tried * STRIDE) % pointers.size())
          .distinct()
          .mapToObj(pointers::get);
    }

    private boolean isUnstored(@NotNull Case fault) {
      return !fault.owners().isEmpty() && unstored.containsAll(fault.owners());
    }

    /** Tries a fault and tells what the reader makes of it, {@code null} for nothing. */
    @Nullable
    private Read read(@NotNull Place place, @NotNull JsonPointer pointer, @NotNull Fault fault) {
      Map<String, Object> read = new LinkedHashMap<>();
      Set<UUID> owners = new HashSet<>();
      Set<String> texts = new HashSet<>();
      RuntimeException failure =
          read(
              List.of(pointer),
              _ -> fault,
              (path, owner, value) -> {
                String text = String.valueOf(value);
                if (owner != null) {
                  owners.add(owner);
                }
                read.put(path, List.of(text.length(), text.hashCode(), Objects.hashCode(value)));
                if (fault.isReadIn(text)) {
                  texts.add(path);
                }
              });
      if (failure != null) {
        failures.add(
            "%s (%s): the reading ends with %s"
                .formatted(place.path(), fault.name(), cause(failure)));
        return null;
      }
      if (read.isEmpty()) {
        return null;
      }
      Effect effect = texts.isEmpty() ? fault.effect() : Effect.MAY_REPLACE;
      return new Read(new Case(place.path(), pointer, fault, effect, read.keySet(), owners), read);
    }

    /**
     * Reads the catalogue with some changed values and puts them back.
     *
     * @param pointers the values
     * @param faults chooses what is wrong with each
     * @param changed receives what is read differently by path
     * @return what ended the reading, or {@code null}
     */
    @Nullable
    private RuntimeException read(
        @NotNull List<JsonPointer> pointers,
        @NotNull Function<JsonPointer, Fault> faults,
        @NotNull Changes changed) {
      List<JsonNode> before =
          pointers.stream()
              .map(at -> P4kCellFaults.change(root, at, faults.apply(at).change()))
              .toList();
      try {
        compare(new Part("", null, false), valid, valid.ofTree(root), changed);
        return null;
      } catch (RuntimeException e) {
        return e;
      } finally {
        for (int index = 0; index < pointers.size(); index++) {
          JsonNode value = before.get(index);
          P4kCellFaults.change(root, pointers.get(index), _ -> value);
        }
      }
    }
  }

  /** Receives the values of the model that are read differently. */
  @FunctionalInterface
  private interface Changes {

    /**
     * Takes a value.
     *
     * @param path the path of the value
     * @param owner the GUID of the record it belongs to, or {@code null}
     * @param value the new value
     */
    void accept(@NotNull String path, @Nullable UUID owner, @Nullable Object value);
  }

  /**
   * A part of the model.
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
   * Collects what the reader reads differently, down to the values of a record and the entries of
   * the catalogue's lists; a list a record holds is one value.
   *
   * @param part the compared part
   * @param before the value of the valid catalogue
   * @param after the value of the changed one
   * @param changed receives the new values
   */
  private static void compare(
      @NotNull Part part,
      @Nullable Object before,
      @Nullable Object after,
      @NotNull Changes changed) {
    if (Objects.equals(before, after)) {
      return;
    }
    if (before instanceof Record one
        && !(one instanceof P4kSourced<?>)
        && after != null
        && one.getClass() == after.getClass()) {
      Part owned = part.ownedBy(one);
      for (RecordComponent component : one.getClass().getRecordComponents()) {
        Method accessor = component.getAccessor();
        compare(
            owned.field(component.getName()),
            value(accessor, one),
            value(accessor, after),
            changed);
      }
    } else if (before instanceof P4kGameTexts && after instanceof P4kGameTexts) {
      compare(part, texts(before), texts(after), changed);
    } else if (before instanceof Map<?, ?> one && after instanceof Map<?, ?> other) {
      Set<Object> keys = new HashSet<>(one.keySet());
      keys.addAll(other.keySet());
      keys.forEach(key -> compare(part.entry(key), one.get(key), other.get(key), changed));
    } else if (before instanceof Set<?> one && after instanceof Set<?> other) {
      Stream.concat(one.stream(), other.stream())
          .distinct()
          .filter(entry -> one.contains(entry) != other.contains(entry))
          .forEach(entry ->
              changed.accept(part.entry(entry).path(), part.owner(), other.contains(entry)));
    } else if (!part.inList()
        && before instanceof List<?> one
        && after instanceof List<?> other
        && one.size() == other.size()) {
      for (int index = 0; index < one.size(); index++) {
        compare(part.entry(index), one.get(index), other.get(index), changed);
      }
    } else {
      changed.accept(part.path(), part.owner(), usable(after));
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

  /**
   * Puts faults together that change different parts and may do the same.
   *
   * @param cases the faults
   * @return the faults of each import
   */
  @NotNull
  static List<List<Case>> bundles(@NotNull List<Case> cases) {
    List<List<Case>> bundles = new ArrayList<>();
    for (Case one : cases) {
      List<Case> bundle =
          bundles.stream()
              .filter(others -> others.stream().noneMatch(one::collidesWith))
              .findFirst()
              .orElseGet(() -> {
                List<Case> added = new ArrayList<>();
                bundles.add(added);
                return added;
              });
      bundle.add(one);
    }
    return bundles;
  }

  /**
   * Tells what ended a run or a reading.
   *
   * @param failure the exception
   * @return its cause and where the Basetool threw it
   */
  @NotNull
  static String cause(@NotNull Throwable failure) {
    Throwable cause = failure;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    String where =
        Arrays.stream(cause.getStackTrace())
            .filter(frame -> frame.getClassName().contains("basetool"))
            .findFirst()
            .map(frame -> frame.getFileName() + ":" + frame.getLineNumber())
            .orElse("?");
    return "%s %s at %s"
        .formatted(
            cause.getClass().getSimpleName(), shorten(String.valueOf(cause.getMessage())), where);
  }

  /**
   * Shortens a text to one line.
   *
   * @param text the text
   * @return its beginning
   */
  @NotNull
  static String shorten(@NotNull String text) {
    String line = text.replace('\n', ' ');
    return line.length() > SHOWN ? line.substring(0, SHOWN) + "…" : line;
  }
}

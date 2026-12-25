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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedTrees;
import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The faults of {@link P4kCellFaults} the reader makes something of, each reading once. */
final class P4kFaultPlan {

  /** How many of a place's values are tried for one the reader reads. */
  private static final int TRIED = 4;

  /** The path of the head in a reading. */
  private static final String HEAD = ".catalogue.head";

  /** How far apart the tried values are, so that they lie in different records. */
  private static final int STRIDE = 7;

  /** How many items have every value an item can have, so that an import tries many faults. */
  private static final int SPECIMENS = 8;

  /** An RSI id no pledge of the fixture has. */
  private static final int STORE_ID = 999_999;

  /** The longest part of a message a failure shows. */
  private static final int SHOWN = 160;

  /** The valid catalogue. */
  private final ObjectNode root = P4kTestCatalogues.tree();

  private final Reading valid;

  /** Reads the valid catalogue: the fixture with a row in every dataset the reader maps. */
  P4kFaultPlan() {
    addSpecimens();
    completeStarmap();
    P4kReducedRecords.rows(root, P4kReducedRecords.STORE_SLUGS)
        .addObject()
        .put("rsiId", STORE_ID)
        .put("slug", "krt-slug")
        .put("storeName", "Krt Store Name")
        .put("className", "KRT_Class")
        .put("shipGuid", P4kTestCatalogues.PLAYER_SHIP.toString())
        .put("retired", false);
    Reading export = Reading.ofExport(root);
    valid = export.ofTree(root);
    if (!valid.equals(export)) {
      throw new IllegalStateException("The tree of the catalogue is not read like its export");
    }
  }

  /** Adds the copies of the specimen, each with a loadout of its own. */
  private void addSpecimens() {
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    ArrayNode loadouts = P4kReducedRecords.rows(root, P4kCatalogue.LOADOUTS);
    ObjectNode loadout = (ObjectNode) loadouts.get(0).deepCopy();
    for (int copy = 0; copy < SPECIMENS; copy++) {
      UUID item = UUID.randomUUID();
      specimen.addTo(
          root,
          item,
          P4kCellSpecimen.FIRST_RECORD + (long) copy * P4kCellSpecimen.RECORDS,
          List.of());
      P4kReducedRecords.itemName(root, item, "Krt Specimen " + copy);
      loadouts.add(loadout.deepCopy().put("entityKind", "item").put("entityGuid", item.toString()));
    }
  }

  /** Gives the first starmap object an amenity and a jump gate. */
  private void completeStarmap() {
    String amenity = UUID.randomUUID().toString();
    P4kReducedRecords.rows(root, "definitions.starmapAmenities")
        .addObject()
        .put("guid", amenity)
        .put("name", "Krt Clinic");
    ObjectNode object =
        (ObjectNode) P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_OBJECTS).get(0);
    object.putArray("amenities").addObject().put("guid", amenity).put("recordPath", "records/krt");
    P4kStarmapFixtures.addGate(root, P4kReducedRecords.text(object, "guid"), "M");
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
   */
  record Case(
      @NotNull String place,
      @NotNull JsonPointer pointer,
      @NotNull Fault fault,
      @NotNull Effect effect,
      @NotNull Set<String> touched) {

    @Override
    @NotNull
    public String toString() {
      return place + " (" + fault.name() + ")";
    }

    private boolean collidesWith(@NotNull Case other) {
      return effect != other.effect
          || overlap(pointer.toString(), other.pointer.toString())
          || touched.stream()
              .filter(part -> !part.startsWith(HEAD))
              .anyMatch(part -> other.touched.stream().anyMatch(also -> overlap(part, also)));
    }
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
  private record Read(@NotNull Case fault, @NotNull Map<String, Object> read) {}

  /**
   * Lists the faults the reader makes something of, each reading once.
   *
   * @param failures receives the faults that end the reading
   * @return the faults
   */
  @NotNull
  List<Case> cases(@NotNull List<String> failures) {
    List<Case> cases = new ArrayList<>();
    Set<List<Object>> seen = new HashSet<>();
    Map<String, List<Place>> datasets =
        P4kCellFaults.places(root).stream()
            .collect(
                Collectors.groupingBy(
                    place -> place.path().substring(0, place.path().indexOf('[')),
                    LinkedHashMap::new,
                    Collectors.toList()));
    List<Trial> trials =
        datasets.values().parallelStream()
            .map(places -> new Trial(valid, root.deepCopy()).run(places))
            .toList();
    for (Trial trial : trials) {
      failures.addAll(trial.failures);
      for (Read one : trial.reads) {
        if (seen.add(List.of(one.read(), one.fault().effect() == Effect.KEEPS))) {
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

    /** The faults the reader reads differently. */
    private final List<Read> reads = new ArrayList<>();

    /** The faults that end the reading. */
    private final Set<String> failures = new LinkedHashSet<>();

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
                        (path, value) -> read.put(path, value))
                    != null;
            return !ended && read.isEmpty();
          });
    }

    /** Tries every fault of a place, each at another value, until the reader reads it. */
    private void tryAt(@NotNull Place place) {
      List<JsonPointer> pointers = place.pointers();
      int faults = P4kCellFaults.faults(place.path(), root.at(pointers.getFirst())).size();
      for (int fault = 0; fault < faults; fault++) {
        boolean read = false;
        for (int tried = 0; !read && tried < Math.min(TRIED, pointers.size()); tried++) {
          int shift = place.path().hashCode() + fault + tried * STRIDE;
          JsonPointer pointer = pointers.get(Math.floorMod(shift, pointers.size()));
          List<Fault> there = P4kCellFaults.faults(place.path(), root.at(pointer));
          read = fault >= there.size() || isRead(place, pointer, there.get(fault));
        }
      }
    }

    /** Tries a fault and remembers what the reader makes of it. */
    private boolean isRead(
        @NotNull Place place, @NotNull JsonPointer pointer, @NotNull Fault fault) {
      Map<String, Object> read = new LinkedHashMap<>();
      Set<String> texts = new HashSet<>();
      RuntimeException failure =
          read(
              List.of(pointer),
              _ -> fault,
              (path, value) -> {
                String text = String.valueOf(value);
                read.put(path, List.of(text.length(), text.hashCode(), Objects.hashCode(value)));
                if (fault.isReadIn(text)) {
                  texts.add(path);
                }
              });
      if (failure != null) {
        failures.add(
            "%s (%s): the reading ends with %s"
                .formatted(place.path(), fault.name(), cause(failure)));
      } else if (!read.isEmpty()) {
        Effect effect = texts.isEmpty() ? fault.effect() : Effect.MAY_REPLACE;
        reads.add(new Read(new Case(place.path(), pointer, fault, effect, read.keySet()), read));
      }
      return failure != null || !read.isEmpty();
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
        @NotNull BiConsumer<String, Object> changed) {
      List<JsonNode> before =
          pointers.stream()
              .map(at -> P4kCellFaults.change(root, at, faults.apply(at).change()))
              .toList();
      try {
        compare("", valid, valid.ofTree(root), false, changed);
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

  /**
   * Collects what the reader reads differently, down to the values of a record and the entries of
   * the catalogue's lists; a list a record holds is one value.
   *
   * @param path the path of the compared values
   * @param before the value of the valid catalogue
   * @param after the value of the changed one
   * @param inList whether the values belong to an entry of a list
   * @param changed receives the new values by path
   */
  private static void compare(
      @NotNull String path,
      @Nullable Object before,
      @Nullable Object after,
      boolean inList,
      @NotNull BiConsumer<String, Object> changed) {
    if (Objects.equals(before, after)) {
      return;
    }
    if (before instanceof Record one
        && !(one instanceof P4kSourced<?>)
        && after != null
        && one.getClass() == after.getClass()) {
      for (RecordComponent component : one.getClass().getRecordComponents()) {
        Method accessor = component.getAccessor();
        compare(
            path + "." + component.getName(),
            value(accessor, one),
            value(accessor, after),
            inList,
            changed);
      }
    } else if (before instanceof Map<?, ?> one && after instanceof Map<?, ?> other) {
      Set<Object> keys = new HashSet<>(one.keySet());
      keys.addAll(other.keySet());
      keys.forEach(
          key -> compare(path + "[" + key + "]", one.get(key), other.get(key), true, changed));
    } else if (!inList
        && before instanceof List<?> one
        && after instanceof List<?> other
        && one.size() == other.size()) {
      for (int index = 0; index < one.size(); index++) {
        compare(path + "[" + index + "]", one.get(index), other.get(index), true, changed);
      }
    } else {
      changed.accept(path, after);
    }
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

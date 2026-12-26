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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kModelDiff.Change;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kModelDiff.Mark;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import tools.jackson.core.JsonPointer;

/**
 * Chooses which of the faults {@link P4kFaultReader} reads an import has to try, and which of them
 * it can try at once.
 */
final class P4kFaultPlan {

  /** What the place of a dataset's rows ends with. */
  private static final String ROWS = ".rows";

  /** The parts of a reading that tell which record a row is. */
  private static final Pattern IDENTITY =
      Pattern.compile("(\\.head\\.unreadKeys|]\\.(guid|className|entityGuid|entityKind))$");

  /** The index or the GUID of a row in a reading. */
  private static final Pattern ROW = Pattern.compile("\\[(\\d+|\\p{XDigit}{8}(-\\p{XDigit}+){4})]");

  /**
   * The datasets of which one part of the model holds many values, so that a fault is tried at each
   * place that states one.
   */
  private static final Set<String> BY_PLACE = Set.of("loadouts", "configurations.weaponActions");

  /** The ports in a port, which hold the same values as their parent. */
  private static final Pattern NESTED_PORTS = Pattern.compile("(\\.ports\\[])+");

  /** The longest part of a message a failure shows. */
  private static final int SHOWN = 160;

  /** Non-instantiable holder of static helpers. */
  private P4kFaultPlan() {}

  /**
   * A changed value.
   *
   * @param place the place without list indexes
   * @param pointer the value
   * @param fault what is wrong with it
   * @param effect what the change may do
   * @param changes the parts of the model the reader reads differently; what the head says of a
   *     dataset may come from several faults
   * @param touched the paths of these parts
   * @param owners the records they belong to, as far as they belong to one
   */
  record Case(
      @NotNull String place,
      @NotNull JsonPointer pointer,
      @NotNull Fault fault,
      @NotNull Effect effect,
      @NotNull List<Change> changes,
      @NotNull Set<String> touched,
      @NotNull Set<UUID> owners) {

    /**
     * Reads the paths and the owners from the changes.
     *
     * @param place the place without list indexes
     * @param pointer the value
     * @param fault what is wrong with it
     * @param effect what the change may do
     * @param changes the parts of the model the reader reads differently
     */
    Case(
        @NotNull String place,
        @NotNull JsonPointer pointer,
        @NotNull Fault fault,
        @NotNull Effect effect,
        @NotNull List<Change> changes) {
      this(
          place,
          pointer,
          fault,
          effect,
          changes,
          changes.stream().map(Change::path).collect(Collectors.toSet()),
          changes.stream().map(Change::owner).filter(Objects::nonNull).collect(Collectors.toSet()));
    }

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

    /**
     * Tells what the import gets to see of the fault: its dataset, what it may do and what became
     * of which part of the model, and the fault itself where it states another value, with its
     * place where the part holds many.
     *
     * @return the mark; faults with the same one take the same way into the database
     */
    @NotNull
    String mark() {
      Set<String> parts = new TreeSet<>();
      for (Change change : changes) {
        parts.add(
            ROW.matcher(change.path()).replaceAll("[]") + ' ' + change.mark() + ' ' + change.gap());
      }
      boolean isStated =
          !keeps() && changes.stream().anyMatch(change -> change.mark() == Mark.OTHER);
      return String.join(
          " ",
          keeps() || !BY_PLACE.contains(dataset())
              ? dataset()
              : NESTED_PORTS.matcher(place).replaceAll(".ports[]"),
          effect.name(),
          isStated ? fault.name() : "",
          parts.toString());
    }

    /** Whether nothing stored may change. */
    boolean keeps() {
      return switch (effect) {
        case KEEPS, KEEPS_UNTOLD -> true;
        case MAY_REPLACE, MAY_BE_UNKNOWN, MAY_RENAME -> false;
      };
    }

    /** Whether the reader may no longer know which record the value belongs to. */
    boolean hidesRecord() {
      return touched.stream().anyMatch(part -> IDENTITY.matcher(part).find());
    }

    /** The same fault in a record that is not stored, of which the report tells only that. */
    @NotNull
    private Case untold() {
      return effect == Effect.KEEPS
          ? new Case(place, pointer, fault, Effect.KEEPS_UNTOLD, changes)
          : this;
    }

    /**
     * Whether the import of the valid catalogue stores nothing the fault could change.
     *
     * @param unstored the records it stores nothing of
     * @return {@code true} when all records of the fault are among them
     */
    boolean isUnstored(@NotNull Set<UUID> unstored) {
      return !owners.isEmpty() && unstored.containsAll(owners);
    }
  }

  /**
   * Returns the dataset of a place, or the object that holds it where the catalogue has no rows.
   *
   * @param place the place
   * @return the path of the dataset
   */
  @NotNull
  static String dataset(@NotNull String place) {
    int rows = place.indexOf('[');
    if (rows < 0) {
      return P4kPledgeSnapshot.DATASET;
    }
    String path = place.substring(0, rows);
    return path.endsWith(ROWS) ? path.substring(0, path.length() - ROWS.length()) : path;
  }

  /**
   * Whether one of two paths is the other or leads into it.
   *
   * @param one a path
   * @param other another path
   * @return {@code true} when they share a part
   */
  static boolean overlap(@NotNull String one, @NotNull String other) {
    return leadsTo(one, other) || leadsTo(other, one);
  }

  /**
   * Whether a path is another one or leads into it.
   *
   * @param outer the other path
   * @param path the path
   * @return {@code true} when it does
   */
  static boolean leadsTo(@NotNull String outer, @NotNull String path) {
    return path.startsWith(outer)
        && (path.length() == outer.length() || "./[=".indexOf(path.charAt(outer.length())) >= 0);
  }

  /**
   * Chooses one fault per {@link Case#mark}, in a record that is stored where there is one, and
   * puts those together that change different parts and may do the same.
   *
   * @param cases the faults
   * @param unstored the records the valid catalogue stores nothing of
   * @return the faults of each import that has to try some
   */
  @NotNull
  static List<List<Case>> bundles(@NotNull List<Case> cases, @NotNull Set<UUID> unstored) {
    Map<String, List<Case>> alike =
        cases.stream()
            .collect(Collectors.groupingBy(Case::mark, LinkedHashMap::new, Collectors.toList()));
    return bundles(
        alike.values().stream().map(same -> stored(same, unstored)).toList(), new P4kFaultDoubts());
  }

  /**
   * Puts the faults an import left open together again, each apart from those it was taken for.
   *
   * @param doubts the faults, which are no longer open then
   * @return the faults of each import that has to try some
   */
  @NotNull
  static List<List<Case>> bundles(@NotNull P4kFaultDoubts doubts) {
    return bundles(doubts.takeOpen().stream().map(List::of).toList(), doubts);
  }

  @NotNull
  private static List<List<Case>> bundles(
      @NotNull List<List<Case>> alike, @NotNull P4kFaultDoubts doubts) {
    List<List<P4kFaultBundle.Candidate>> choices =
        alike.stream()
            .map(same -> same.stream().map(P4kFaultBundle.Candidate::of).toList())
            .sorted(Comparator.comparingInt(List::size))
            .toList();
    List<P4kFaultBundle> bundles = new ArrayList<>();
    for (List<P4kFaultBundle.Candidate> choice : choices) {
      if (bundles.stream().noneMatch(bundle -> bundle.addOneOf(choice))) {
        bundles.add(new P4kFaultBundle(choice.getFirst(), doubts));
      }
    }
    return bundles.stream().map(P4kFaultBundle::cases).toList();
  }

  /** Those of some faults that are in a stored record, all of them as untold where none is. */
  @NotNull
  private static List<Case> stored(@NotNull List<Case> cases, @NotNull Set<UUID> unstored) {
    List<Case> stored = cases.stream().filter(one -> !one.isUnstored(unstored)).toList();
    return stored.isEmpty() ? cases.stream().map(Case::untold).toList() : stored;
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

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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Faults one import tries at once: they change different parts, may do the same and were not taken
 * for one another before. Unless they may change any row, they leave the same parts of the
 * catalogue incomplete, because the import writes little of such a part and nobody sees what
 * another fault does there.
 */
final class P4kFaultBundle {

  /** The path of the head in a reading, of which several faults may change the same part. */
  private static final String HEAD = ".catalogue.head";

  /** The path of what the head says of the parts that list every record. */
  private static final String COMPLETENESS = HEAD + ".completeness";

  /** The characters a path goes on with into a part of what it leads to. */
  private static final String STEPS = "./[=";

  /** The number of a record, by which the rows of other datasets name it. */
  private static final Pattern RECORD_NUMBER = Pattern.compile(".*[rR]ecordIndex(\\W.*)?");

  /** Which faults must not be tried together. */
  private final P4kFaultDoubts doubts;

  private final List<Candidate> members = new ArrayList<>();

  /** The changed values and the parts of the model that are read differently. */
  private final NavigableSet<String> paths = new TreeSet<>();

  /** The records of the faults. */
  private final Set<UUID> owners = new HashSet<>();

  /** The records the reader may no longer know. */
  private final Set<UUID> hidden = new HashSet<>();

  /**
   * A fault with what tells which others it can be tried with.
   *
   * @param fault the fault
   * @param paths the changed value and the parts of the model that are read differently
   * @param narrowed the parts of the catalogue it leaves incomplete, of which an import removes
   *     nothing
   */
  record Candidate(
      @NotNull Case fault, @NotNull List<String> paths, @NotNull Set<String> narrowed) {

    /**
     * Reads what a fault changes.
     *
     * @param fault the fault
     * @return the candidate
     */
    @NotNull
    static Candidate of(@NotNull Case fault) {
      return new Candidate(
          fault,
          Stream.concat(
                  fault.touched().stream().filter(part -> !part.startsWith(HEAD)),
                  Stream.of(fault.pointer().toString()))
              .toList(),
          fault.touched().stream()
              .filter(part -> part.startsWith(COMPLETENESS))
              .collect(Collectors.toUnmodifiableSet()));
    }
  }

  /**
   * Starts with a fault.
   *
   * @param first the fault
   * @param doubts which faults must not be tried together
   */
  P4kFaultBundle(@NotNull Candidate first, @NotNull P4kFaultDoubts doubts) {
    this.doubts = doubts;
    add(first);
  }

  /**
   * Returns the faults.
   *
   * @return the faults
   */
  @NotNull
  List<Case> cases() {
    return members.stream().map(Candidate::fault).toList();
  }

  /**
   * Adds the first of some faults that collides with none of these.
   *
   * @param choice the faults, of which one is to be tried
   * @return whether one was added
   */
  boolean addOneOf(@NotNull List<Candidate> choice) {
    for (Candidate one : choice) {
      if (!collidesWith(one)) {
        add(one);
        return true;
      }
    }
    return false;
  }

  private void add(@NotNull Candidate one) {
    members.add(one);
    paths.addAll(one.paths());
    owners.addAll(one.fault().owners());
    if (one.fault().hidesRecord()) {
      hidden.addAll(one.fault().owners());
    }
  }

  private boolean collidesWith(@NotNull Candidate candidate) {
    Candidate first = members.getFirst();
    Case one = candidate.fault();
    return one.effect() != first.fault().effect() && !(one.keeps() && first.fault().keeps())
        || one.effect() != Effect.MAY_RENAME && !candidate.narrowed().equals(first.narrowed())
        || !Collections.disjoint(one.owners(), one.hidesRecord() ? owners : hidden)
        || P4kFaultVerdict.standsAlone(one)
        || P4kFaultVerdict.standsAlone(first.fault())
        || candidate.paths().stream().anyMatch(this::overlaps)
        || members.stream()
            .map(Candidate::fault)
            .anyMatch(member -> doubts.isBetween(member, one) || linksRows(member, one));
  }

  /** Whether two faults give two rows the same record number, so that one names the other. */
  private static boolean linksRows(@NotNull Case one, @NotNull Case other) {
    return Stream.of(one, other).allMatch(it -> RECORD_NUMBER.matcher(it.place()).matches())
        && !Collections.disjoint(one.fault().states(), other.fault().states());
  }

  /** Whether a path is one of the bundle's, leads into one or has one lead into it. */
  private boolean overlaps(@NotNull String path) {
    return paths.contains(path)
        || STEPS
            .chars()
            .mapToObj(step -> path + (char) step)
            .anyMatch(inner -> {
              String next = paths.ceiling(inner);
              return next != null && next.startsWith(inner);
            })
        || IntStream.range(1, path.length())
            .filter(end -> STEPS.indexOf(path.charAt(end)) >= 0)
            .anyMatch(end -> paths.contains(path.substring(0, end)));
  }
}

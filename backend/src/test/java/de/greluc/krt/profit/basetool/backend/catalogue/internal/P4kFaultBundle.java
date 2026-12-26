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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/** Faults one import tries at once: they change different parts and may do the same. */
final class P4kFaultBundle {

  /** The path of the head in a reading, of which several faults may change the same part. */
  private static final String HEAD = ".catalogue.head";

  /** The characters a path goes on with into a part of what it leads to. */
  private static final String STEPS = "./[=";

  private final List<Case> cases = new ArrayList<>();

  /** The changed values and the parts of the model that are read differently. */
  private final NavigableSet<String> paths = new TreeSet<>();

  /** The records of the faults. */
  private final Set<UUID> owners = new HashSet<>();

  /** The records the reader may no longer know. */
  private final Set<UUID> hidden = new HashSet<>();

  /**
   * Starts with a fault.
   *
   * @param first the fault
   */
  P4kFaultBundle(@NotNull Case first) {
    add(first);
  }

  /**
   * Returns the faults.
   *
   * @return the faults
   */
  @NotNull
  List<Case> cases() {
    return List.copyOf(cases);
  }

  /**
   * Adds the first of some faults that collides with none of these.
   *
   * @param choice the faults, of which one is to be tried
   * @return whether one was added
   */
  boolean addOneOf(@NotNull List<Case> choice) {
    for (Case one : choice) {
      if (!collidesWith(one)) {
        add(one);
        return true;
      }
    }
    return false;
  }

  private void add(@NotNull Case one) {
    cases.add(one);
    paths.addAll(paths(one));
    owners.addAll(one.owners());
    if (one.hidesRecord()) {
      hidden.addAll(one.owners());
    }
  }

  private boolean collidesWith(@NotNull Case one) {
    Case first = cases.getFirst();
    return one.effect() != first.effect() && !(one.keeps() && first.keeps())
        || !Collections.disjoint(one.owners(), one.hidesRecord() ? owners : hidden)
        || paths(one).stream().anyMatch(this::overlaps);
  }

  @NotNull
  private static List<String> paths(@NotNull Case one) {
    List<String> paths =
        new ArrayList<>(one.touched().stream().filter(part -> !part.startsWith(HEAD)).toList());
    paths.add(one.pointer().toString());
    return paths;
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

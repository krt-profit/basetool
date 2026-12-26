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

package de.greluc.krt.profit.basetool.backend.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import de.greluc.krt.profit.basetool.backend.architecture.fixture.P4kRunViewFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A step of the P4K import reads what identifies a catalogue row through the run's view, because a
 * preview writes nothing onto the row (REQ-P4K-007). The reads that go to the row all the same are
 * listed with their reason, and the list only shrinks.
 */
class P4kRunViewArchitectureTest {

  private static final JavaClasses PRODUCTION = ModuleSubjects.importBackendMainClasses();

  private static final String STEPS = ModuleSubjects.BACKEND_PACKAGE + ".catalogue.internal";

  /** The classes a run starts its steps from. */
  private static final List<String> ENTRIES =
      List.of(
          "P4kReconcilers",
          "P4kSweeper",
          "P4kPledgeReconciler",
          "P4kProductKeyReview",
          "P4kConceptOverrideCheck");

  /** The classes that own the view. */
  private static final Set<String> OWNERS =
      Set.of("P4kImportContext", "P4kPreviewKeys", "P4kRunRows", "P4kRunShips");

  /** The getters of what identifies a row or puts it into a group. */
  private static final Set<String> IDENTITY =
      Set.of(
          "getP4kUuid",
          "getName",
          "getClassName",
          "getScwikiKey",
          "getScwikiUuid",
          "getExternalUuid",
          "getAbbreviation",
          "getShopKey",
          "getCategory",
          "getManufacturer",
          "getOutputItem",
          "displayName");

  /**
   * The direct reads: class, entity with a called or a referenced getter, uses, reason; a getter
   * used for two reasons has a line for each.
   */
  private static final String LIST = "/architecture/p4k-run-view-reads.txt";

  /** The uses the list allows in all, which a change may lower and not raise. */
  private static final int LISTED = 231;

  /** Why a step may read a row directly. */
  private enum Reason {
    /** A method reference that the view or the row writer calls with the run's values at hand. */
    HANDED_TO_VIEW,
    /** Rows of the kind are found by their GUID alone, and no later step reads the value stale. */
    KIND_NEVER_MOVES,
    /** The run has not written the row yet. */
    BEFORE_WRITE,
    /** The step reads the value only where the run keeps the stored one. */
    KEPT_BY_RUN,
    /** Only an APPLY, after its own write, or an admin's action reads it. */
    APPLY_ONLY
  }

  @Test
  @DisplayName("the import's steps read a row's identity through the run's view or are listed")
  void theStepsReadIdentityThroughTheRunsView() {
    Map<String, Integer> listed = listed();
    Set<String> steps =
        ENTRIES.stream().map(name -> STEPS + "." + name).collect(Collectors.toUnmodifiableSet());
    Map<String, Integer> reads = directReads(PRODUCTION, steps);

    assertThat(reads).isNotEmpty();
    assertThat(reads)
        .as(
            "the listed direct reads with their uses; read through P4kRunRows instead of adding"
                + " one")
        .containsExactlyInAnyOrderEntriesOf(listed);
    assertThat(listed.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(LISTED);
  }

  @Test
  @DisplayName("proof: calls and a method reference behind a step are reported with their number")
  void aDirectReadBehindAStepIsReported() {
    JavaClasses planted = P4kRunViewFixtures.imported();

    assertThat(directReads(planted, Set.of(P4kRunViewFixtures.PlantedStep.class.getName())))
        .containsOnly(
            entry("P4kRunViewFixtures Material#getName", 2),
            entry("P4kRunViewFixtures GameItem::getP4kUuid", 1));
  }

  /**
   * Finds the direct reads of the classes the given ones reach within their package.
   *
   * @param classes the imported classes
   * @param entries the full names of the classes to start from
   * @return the uses of each {@code "Class Entity#getter"}, a top-level class and a called getter,
   *     with {@code ::} for a referenced one
   */
  @NotNull
  private static Map<String, Integer> directReads(
      @NotNull JavaClasses classes, @NotNull Set<String> entries) {
    Map<String, Integer> reads = new TreeMap<>();
    Consumer<String> count = read -> reads.merge(read, 1, Integer::sum);
    for (JavaClass step : reached(classes, entries)) {
      String owner = topLevel(step).getSimpleName();
      if (OWNERS.contains(owner)) {
        continue;
      }
      step.getMethodCallsFromSelf()
          .forEach(call -> identityRead(owner, call.getTarget(), "#").ifPresent(count));
      step.getMethodReferencesFromSelf()
          .forEach(handed -> identityRead(owner, handed.getTarget(), "::").ifPresent(count));
    }
    return reads;
  }

  @NotNull
  private static Optional<String> identityRead(
      @NotNull String owner,
      @NotNull AccessTarget.CodeUnitAccessTarget target,
      @NotNull String access) {
    return IDENTITY.contains(target.getName())
            && target.getOwner().isAssignableTo(P4kKeyedRow.class)
        ? Optional.of(owner + " " + target.getOwner().getSimpleName() + access + target.getName())
        : Optional.empty();
  }

  @NotNull
  private static Set<JavaClass> reached(
      @NotNull JavaClasses classes, @NotNull Set<String> entries) {
    Set<JavaClass> reached = new HashSet<>();
    Deque<JavaClass> open = new ArrayDeque<>();
    classes.stream()
        .filter(
            type -> entries.contains(topLevel(type).getName()) || entries.contains(type.getName()))
        .forEach(open::add);
    while (!open.isEmpty()) {
      JavaClass step = open.pop();
      if (!reached.add(step)) {
        continue;
      }
      step.getDirectDependenciesFromSelf().stream()
          .map(Dependency::getTargetClass)
          .map(JavaClass::getBaseComponentType)
          .filter(target -> target.getPackageName().equals(step.getPackageName()))
          .filter(target -> !target.isAssignableTo(P4kKeyedRow.class))
          .forEach(target ->
              classes.stream()
                  .filter(type -> topLevel(type).equals(topLevel(target)))
                  .forEach(open::add));
    }
    return reached;
  }

  @NotNull
  private static JavaClass topLevel(@NotNull JavaClass type) {
    JavaClass outer = type;
    while (outer.getEnclosingClass().isPresent()) {
      outer = outer.getEnclosingClass().get();
    }
    return outer;
  }

  @NotNull
  private static Map<String, Integer> listed() {
    try (InputStream in = P4kRunViewArchitectureTest.class.getResourceAsStream(LIST)) {
      assertThat(in).isNotNull();
      Map<String, Integer> listed = new TreeMap<>();
      Set<String> reasons = new HashSet<>();
      new String(in.readAllBytes(), StandardCharsets.UTF_8)
          .lines()
          .map(line -> line.split(" "))
          .forEach(line -> {
            assertThat(line).as(Arrays.toString(line)).hasSize(4);
            assertThat(Reason.valueOf(line[3])).isNotNull();
            String read = line[0] + " " + line[1];
            assertThat(reasons.add(read + " " + line[3])).as(read).isTrue();
            listed.merge(read, uses(line), Integer::sum);
          });
      return listed;
    } catch (IOException e) {
      throw new IllegalStateException("The list of direct reads cannot be read.", e);
    }
  }

  private static int uses(@NotNull String[] line) {
    try {
      return Integer.parseInt(line[2]);
    } catch (NumberFormatException e) {
      throw new IllegalStateException(
          "The number of uses is no number in the line: " + String.join(" ", line), e);
    }
  }
}

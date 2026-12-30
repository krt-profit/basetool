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

package de.greluc.krt.profit.basetool.backend.db;

import de.greluc.krt.profit.basetool.testsupport.e2e.E2eStackSeed;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The SQL seed scripts of the E2E stack: every {@code .sql} file of {@code
 * frontend/src/e2e/resources}, with what a stack has applied before each (REQ-OPS-067).
 *
 * <p>The scripts of {@link E2eStackSeed#SQL_SEEDS} belong to the stack base. Every other script is
 * applied by the test class that needs it, on top of that base; a script named {@code
 * <stem>-update.sql} follows its seed, and {@code <stem>-cleanup.sql} follows both.
 */
final class E2eSeedFiles {

  /** Where the E2E seeds lie, relative to the backend module the test runs in. */
  static final Path DIRECTORY = Path.of("../frontend/src/e2e/resources");

  private static final String SQL = ".sql";

  private static final String UPDATE_SUFFIX = "-update.sql";

  private static final String SEED_SUFFIX = "-seed.sql";

  private static final String CLEANUP_SUFFIX = "-cleanup.sql";

  private E2eSeedFiles() {}

  /**
   * Lists the file names of every seed script.
   *
   * @return the names, sorted
   * @throws IOException when the directory cannot be read
   */
  static @NotNull @Unmodifiable List<String> names() throws IOException {
    try (Stream<Path> files = Files.list(DIRECTORY)) {
      return files
          .filter(Files::isRegularFile)
          .map(file -> file.getFileName().toString())
          .filter(name -> name.endsWith(SQL))
          .sorted()
          .toList();
    }
  }

  /**
   * Reads a seed script.
   *
   * @param name the script's file name
   * @return its text
   * @throws IOException when the file cannot be read
   */
  static @NotNull String read(@NotNull String name) throws IOException {
    return Files.readString(DIRECTORY.resolve(name));
  }

  /**
   * Names the scripts a test class applies before a script, beyond the stack base.
   *
   * @param name the script's file name, not one of the stack base
   * @param names every seed script's file name
   * @return the seed before an update, and the seed and update before a cleanup, in that order
   * @throws AssertionError if a prerequisite is missing
   */
  static @NotNull @Unmodifiable List<String> appliedBefore(
      @NotNull String name, @NotNull Collection<String> names) {
    boolean cleanup = name.endsWith(CLEANUP_SUFFIX);
    if (!cleanup && !name.endsWith(UPDATE_SUFFIX)) {
      return List.of();
    }
    String suffix = cleanup ? CLEANUP_SUFFIX : UPDATE_SUFFIX;
    String stem = name.substring(0, name.length() - suffix.length());
    List<String> prerequisites =
        cleanup ? List.of(stem + SEED_SUFFIX, stem + UPDATE_SUFFIX) : List.of(stem + SEED_SUFFIX);
    for (String script : prerequisites) {
      if (!names.contains(script)) {
        throw new AssertionError(
            name + " changes the rows of " + script + ", which is not in " + DIRECTORY);
      }
    }
    return prerequisites.stream()
        .filter(script -> !E2eStackSeed.SQL_SEEDS.contains(script))
        .toList();
  }
}

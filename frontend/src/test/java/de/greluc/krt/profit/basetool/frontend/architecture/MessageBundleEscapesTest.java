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

package de.greluc.krt.profit.basetool.frontend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * No message bundle of the repository holds an escape that lost its backslash or its {@code \\u},
 * which {@link java.util.Properties} reads as plain text and a page shows as a broken word.
 */
class MessageBundleEscapesTest {

  /** The folders whose {@code .properties} files are shown to members. */
  private static final List<String> BUNDLE_ROOTS =
      List.of(
          "backend/src/main/resources", "frontend/src/main/resources", "keycloak-theme/krt-theme");

  /** A {@code uXXXX} without its backslash, or a Latin-1 code without its {@code \\u} in a word. */
  private static final Pattern BROKEN_ESCAPE =
      Pattern.compile(
          "(?<!\\\\)u[0-9][0-9a-fA-F]{3}|(?<=\\p{L})(?<!\\\\u)00[a-fA-F][0-9a-fA-F](?=\\p{L})");

  @ParameterizedTest
  @MethodSource("bundles")
  void noBundleHoldsABrokenEscape(Path bundle) throws IOException {
    List<String> lines = Files.readAllLines(bundle, StandardCharsets.UTF_8);
    List<String> broken = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      if (isBroken(lines.get(i))) {
        broken.add((i + 1) + ": " + lines.get(i));
      }
    }

    assertThat(broken).as("lines of %s with a broken escape", bundle).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"a=Eins00e4tze", "a=Einsu00e4tze", "a=u201eLager\\u201c"})
  void aLostBackslashOrPrefix_isFound(String line) {
    assertThat(isBroken(line)).isTrue();
  }

  @Test
  void aWholeEscapeAndAPlainNumber_areFine() {
    assertThat(isBroken("a=Eins\\u00e4tze f\\u00fcr 100 Leute, Schiff A00a, 1.2000")).isFalse();
  }

  private static boolean isBroken(String line) {
    return BROKEN_ESCAPE.matcher(line).find();
  }

  private static Stream<Path> bundles() throws IOException {
    List<Path> bundles = new ArrayList<>();
    for (String root : BUNDLE_ROOTS) {
      try (Stream<Path> files = Files.walk(RepositoryPaths.resolve(root))) {
        files
            .filter(file -> file.getFileName().toString().endsWith(".properties"))
            .forEach(bundles::add);
      }
    }
    return bundles.stream();
  }
}

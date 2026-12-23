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

package de.greluc.krt.profit.basetool.frontend.shell.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asserts that every directory holding a bundled font file also holds its licence text, that the
 * font is listed in {@code frontend/oss-bundled-components.json}, that every container image the
 * list names is still the one its Dockerfile pins (REQ-UI-021, ADR-0422), and that the vendored
 * script library is listed in the version it was built from, its licence beside it (ADR-0484). Runs
 * with the {@code frontend} module as working directory.
 */
@DisplayName("Bundled third-party files")
class OssBundledComponentsTest {

  /** Every directory tree of the repository that ships font files. */
  private static final List<Path> FONT_ROOTS =
      List.of(
          Path.of("src/main/resources/static/fonts"),
          Path.of("../backend/src/main/resources/fonts"),
          Path.of("../keycloak-theme"),
          Path.of("../docker/maintenance"));

  /** The Dockerfiles of the published images whose base layers the bundled list names. */
  private static final List<Path> IMAGE_DOCKERFILES =
      List.of(Path.of("../docker/app/Dockerfile"), Path.of("../docker/keycloak-server/Dockerfile"));

  /** The folder of the vendored browser scripts. */
  private static final Path VENDORED_SCRIPTS = Path.of("src/main/resources/static/js/vendor");

  /** An image reference with its tag, e.g. {@code eclipse-temurin:27-jre-alpine}. */
  private static final Pattern IMAGE_REFERENCE =
      Pattern.compile("[a-z0-9][a-z0-9.-]*(?:/[a-z0-9][a-z0-9.-]*)*:[A-Za-z0-9][A-Za-z0-9._-]*");

  /** A {@code FROM} line; group 1 is the image reference without its digest. */
  private static final Pattern FROM_LINE =
      Pattern.compile("^FROM\\s+([^\\s@]+)", Pattern.MULTILINE);

  @Test
  @DisplayName("every directory with a font file carries OFL.txt beside it")
  void everyFontDirectoryCarriesItsLicence() throws IOException {
    List<Path> fontDirs = fontFiles().map(Path::getParent).distinct().toList();

    assertThat(fontDirs).as("the scan found no fonts; the roots above are wrong").isNotEmpty();
    for (Path dir : fontDirs) {
      assertThat(dir.resolve("OFL.txt")).as(dir.toString()).isRegularFile();
      assertThat(Files.readString(dir.resolve("OFL.txt")))
          .as(dir.toString())
          .contains("SIL OPEN FONT LICENSE Version 1.1")
          .contains("Reserved Font Name \"Lato\"");
    }
  }

  @Test
  @DisplayName("every shipped font family is listed in oss-bundled-components.json")
  void everyFontFamilyIsListed() throws IOException {
    List<String> listed = bundledComponents().stream().map(OssComponent::name).toList();

    List<String> families =
        fontFiles()
            .map(p -> p.getFileName().toString())
            .map(name ->
                name.substring(0, name.indexOf('-') > 0 ? name.indexOf('-') : name.indexOf('.')))
            .distinct()
            .toList();

    assertThat(families).isNotEmpty();
    assertThat(listed).containsAll(families);
  }

  @Test
  @DisplayName("the vendored three.js is listed in the installed version, its licence beside it")
  void theVendoredLibraryIsListedInItsVersion() throws IOException {
    String installed =
        JsonMapper.builder()
            .build()
            .readTree(Path.of("package-lock.json").toFile())
            .at("/packages/node_modules~1three/version")
            .asString();

    assertThat(bundledComponents())
        .filteredOn(component -> "three.js".equals(component.name()))
        .singleElement()
        .extracting(OssComponent::version)
        .isEqualTo(installed);
    assertThat(VENDORED_SCRIPTS.resolve("three.LICENSE.txt"))
        .content()
        .contains("The MIT License", "three.js authors", "Permission is hereby granted");
  }

  @Test
  @DisplayName("every vendored script belongs to a listed library")
  void everyVendoredScriptBelongsToTheListedLibrary() throws IOException {
    try (Stream<Path> files = Files.list(VENDORED_SCRIPTS)) {
      assertThat(files.map(file -> file.getFileName().toString()))
          .isNotEmpty()
          .allMatch(name -> name.startsWith("three"));
    }
  }

  @Test
  @DisplayName("every image a bundled component names is still a base its Dockerfile pins")
  void everyNamedImageIsStillPinned() throws IOException {
    Set<String> pinned = new HashSet<>();
    for (Path dockerfile : IMAGE_DOCKERFILES) {
      Matcher from = FROM_LINE.matcher(Files.readString(dockerfile));
      while (from.find()) {
        pinned.add(from.group(1));
      }
    }

    List<String> named =
        bundledComponents().stream()
            .flatMap(c -> IMAGE_REFERENCE.matcher(c.version()).results())
            .map(MatchResult::group)
            .distinct()
            .toList();

    assertThat(named)
        .as("the bundled list names no image; the pattern above is wrong")
        .isNotEmpty();
    assertThat(pinned).containsAll(named);
  }

  /**
   * The hand-kept components of {@code oss-bundled-components.json}.
   *
   * @return every bundled component in file order
   */
  private static List<OssComponent> bundledComponents() {
    return JsonMapper.builder()
        .build()
        .readValue(Path.of("oss-bundled-components.json").toFile(), OssLicenseReport.class)
        .components();
  }

  /**
   * Every font file under the roots.
   *
   * @return the {@code .ttf}, {@code .otf}, {@code .woff} and {@code .woff2} files
   * @throws IOException when a root cannot be walked
   */
  private static Stream<Path> fontFiles() throws IOException {
    Stream<Path> all = Stream.empty();
    for (Path root : FONT_ROOTS) {
      try (Stream<Path> walk = Files.walk(root)) {
        List<Path> fonts =
            walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().matches("(?i).+\\.(ttf|otf|woff2?)$"))
                .toList();
        all = Stream.concat(all, fonts.stream());
      }
    }
    return all;
  }
}

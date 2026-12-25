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

package de.greluc.krt.profit.basetool.frontend.template;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessSearchKind;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationEntry;
import de.greluc.krt.profit.basetool.frontend.navigation.model.NavigationGroup;
import de.greluc.krt.profit.basetool.frontend.navigation.web.NavigationRegistry;
import de.greluc.krt.profit.basetool.frontend.support.ClasspathAssets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** Holds every icon that a script, a template or the navigation names to a symbol of the sprite. */
class IconNamesTest {

  private static final String SPRITE = "kernel/fragments/icons.html";

  private static final Pattern SYMBOL = Pattern.compile("\\sid=\"krt-icon-([^\"]+)\"");

  /** A reference to a symbol; a dollar sign after the name starts a value that is put in. */
  private static final Pattern REFERENCE = Pattern.compile("#krt-icon-([a-z0-9-]*)(\\$?)");

  /** An icon name that a script hands to the palette or a template to the navigation. */
  private static final Pattern NAMED =
      Pattern.compile("\\bicon: '([a-z0-9-]+)'|(?<!th:)data-(?:nav|palette)-icon=\"([a-z0-9-]+)\"");

  /** Files that put a name into the reference which {@link #everyHandedNameIsASymbol()} checks. */
  private static final Set<String> COMPOSING =
      Set.of(
          "kernel/krt-palette-view.js",
          "kernel/fragments/mobile-nav.html",
          "kernel/fragments/nav-entries.html",
          "kernel/fragments/nav-rail.html");

  /** Selection floor of the scan over all templates and scripts. */
  private static final int MIN_REFERENCES = 100;

  @Test
  void everyReferenceNamesASymbol() throws IOException {
    Set<String> symbols = symbols();
    List<Reference> references = references();

    assertThat(references).as("selection floor").hasSizeGreaterThan(MIN_REFERENCES);
    assertThat(references)
        .filteredOn(reference -> !reference.composed() && !symbols.contains(reference.icon()))
        .as("icons that the sprite does not hold and that stay empty")
        .isEmpty();
  }

  @Test
  void onlyTheNavigationComposesAReference() throws IOException {
    assertThat(references())
        .filteredOn(reference -> reference.composed() && !COMPOSING.contains(reference.file()))
        .as("write the whole name of the icon, so that this test can look it up")
        .isEmpty();
  }

  @Test
  void everyHandedNameIsASymbol() throws IOException {
    Set<String> names = new TreeSet<>();
    for (Source source : sources()) {
      Matcher found = NAMED.matcher(source.text());
      while (found.find()) {
        names.add(Objects.requireNonNullElseGet(found.group(1), () -> found.group(2)));
      }
    }
    NavigationRegistry registry = new NavigationRegistry();
    Stream.concat(
            registry.groups().stream().map(NavigationGroup::icon),
            registry.entries().stream().map(NavigationEntry::icon))
        .filter(Objects::nonNull)
        .forEach(names::add);
    Stream.of(QuickAccessSearchKind.values()).map(QuickAccessSearchKind::icon).forEach(names::add);

    assertThat(names).contains("gear", "logout", "more");
    assertThat(symbols()).containsAll(names);
  }

  private static @NotNull Set<String> symbols() throws IOException {
    String sprite = Files.readString(ClasspathAssets.templates().resolve(SPRITE));
    return SYMBOL
        .matcher(sprite)
        .results()
        .map(found -> found.group(1))
        .collect(Collectors.toCollection(TreeSet::new));
  }

  private static @NotNull List<Reference> references() throws IOException {
    List<Reference> references = new ArrayList<>();
    for (Source source : sources()) {
      Matcher found = REFERENCE.matcher(source.text());
      while (found.find()) {
        references.add(new Reference(source.file(), found.group(1), !found.group(2).isEmpty()));
      }
    }
    return references;
  }

  private static @NotNull List<Source> sources() throws IOException {
    List<Source> sources = new ArrayList<>();
    for (Path root : List.of(ClasspathAssets.templates(), ClasspathAssets.scripts())) {
      try (Stream<Path> files = Files.walk(root)) {
        for (Path file : files.filter(IconNamesTest::isSource).toList()) {
          String name = root.relativize(file).toString().replace('\\', '/');
          sources.add(new Source(name, Files.readString(file)));
        }
      }
    }
    return sources;
  }

  private static boolean isSource(@NotNull Path file) {
    String name = file.getFileName().toString();
    return name.endsWith(".html") || name.endsWith(".js");
  }

  /**
   * A template or script.
   *
   * @param file its path below the root of its tree
   * @param text its content
   */
  private record Source(@NotNull String file, @NotNull String text) {}

  /**
   * A reference to an icon.
   *
   * @param file the file that holds it
   * @param icon the name as far as the file writes it out
   * @param composed whether a value is put into the name
   */
  private record Reference(@NotNull String file, @NotNull String icon, boolean composed) {}
}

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

import de.greluc.krt.profit.basetool.frontend.support.ClasspathAssets;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

/**
 * Holds the one rule that lets the {@code hidden} attribute hide every element, whatever {@code
 * display} its class sets, and keeps stylesheets and scripts from showing an element that carries
 * it (REQ-UI-004).
 */
class HiddenAttributeTest {

  private static final String RULE = "[hidden]:not([hidden='until-found'])";

  /** A display that no layer and no inline style beats. */
  private static final Pattern IMPORTANT_DISPLAY =
      Pattern.compile("(?<![-\\w])display:\\s*([^;]+?)\\s*!important\\s*;");

  /** The base layer of the kernel stylesheet, up to the components layer. */
  private static final Pattern BASE_LAYER =
      Pattern.compile("(?s)@layer base \\{(.*?)@layer components \\{");

  /** An opening tag that carries the plain {@code hidden} attribute. */
  private static final Pattern HIDDEN_ELEMENT =
      Pattern.compile("<[a-z][^<>]*?\\shidden(?=[\\s>/])[^<>]*>");

  private static final Pattern ID = Pattern.compile("\\sid=\"([\\w-]+)\"");

  /** A script variable that receives an inline display other than {@code none} or the empty one. */
  private static final Pattern SHOWN_INLINE =
      Pattern.compile("(\\w+)\\.style\\.display\\s*=\\s*(?!'';|'none';)[^;]*'[a-z-]+'");

  private static final Pattern ELEMENT_BY_ID =
      Pattern.compile("(\\w+)\\s*=\\s*[^;]*?getElementById\\(\\s*'([\\w-]+)'\\s*,?\\s*\\)");

  /** The rule stands in the first layer, where an important declaration beats every later layer. */
  @Test
  void oneRuleOfTheBaseLayerHidesEveryHiddenElement() throws IOException, URISyntaxException {
    Matcher base =
        BASE_LAYER.matcher(
            Files.readString(
                CssSources.mainResources().resolve("static/css/kernel/styles.css"),
                StandardCharsets.UTF_8));
    assertThat(base.find()).isTrue();

    assertThat(CssRules.declarations(CssRules.parse(base.group(1)), RULE))
        .singleElement()
        .satisfies(
            body -> assertThat(CssRules.declares(body, "display", "none !important")).isTrue());
  }

  @Test
  void noStylesheetShowsAnElementAgainstTheRule() throws IOException {
    List<String> offenders = new ArrayList<>();
    for (Path sheet : CssSources.files(ClasspathAssets.stylesheets(), ".css")) {
      for (CssRules.Rule rule : CssRules.read(sheet)) {
        Matcher display = IMPORTANT_DISPLAY.matcher(rule.body());
        while (display.find()) {
          if (!"none".equals(display.group(1))) {
            offenders.add(sheet.getFileName() + ": " + rule.selector());
          }
        }
      }
    }

    assertThat(offenders).as("an important display would beat the hidden attribute").isEmpty();
  }

  /**
   * An inline display loses against the rule, so a script shows such an element by the attribute.
   */
  @Test
  void noScriptShowsATemplatesHiddenElementByItsInlineDisplay() throws IOException {
    Set<String> hiddenIds = hiddenElementIds();
    assertThat(hiddenIds).contains("missions-loading-indicator", "refinery-loading-indicator");

    List<String> offenders = new ArrayList<>();
    for (Path script : CssSources.files(ClasspathAssets.scripts(), ".js")) {
      String source = Files.readString(script, StandardCharsets.UTF_8);
      Set<String> shown =
          SHOWN_INLINE
              .matcher(source)
              .results()
              .map(match -> match.group(1))
              .collect(Collectors.toUnmodifiableSet());
      ELEMENT_BY_ID
          .matcher(source)
          .results()
          .filter(match -> shown.contains(match.group(1)) && hiddenIds.contains(match.group(2)))
          .forEach(match -> offenders.add(script.getFileName() + ": #" + match.group(2)));
    }

    assertThat(offenders).isEmpty();
  }

  private static @NotNull @Unmodifiable Set<String> hiddenElementIds() throws IOException {
    List<String> ids = new ArrayList<>();
    for (Path template : CssSources.files(ClasspathAssets.templates(), ".html")) {
      HIDDEN_ELEMENT
          .matcher(Files.readString(template, StandardCharsets.UTF_8))
          .results()
          .flatMap(element -> ID.matcher(element.group()).results())
          .forEach(id -> ids.add(id.group(1)));
    }
    return Set.copyOf(ids);
  }
}

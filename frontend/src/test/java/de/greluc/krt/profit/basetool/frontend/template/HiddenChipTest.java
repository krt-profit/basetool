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

import de.greluc.krt.profit.basetool.frontend.template.CssRules.Rule;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/**
 * Build-time check that a chip honours its {@code hidden} attribute through the kernel alone, as
 * the design system's {@code .chip} contract has it: the kernel's {@code .chip[hidden]} rule hides
 * a chip in every tone, and no other stylesheet adds a hidden rule of its own for a chip.
 */
class HiddenChipTest {

  /** The kernel stylesheet, which carries the design system's component layer. */
  private static final String KERNEL = "static/css/kernel/styles.css";

  /** A combinator run, which splits a selector into its compound selectors. */
  private static final Pattern COMBINATOR = Pattern.compile("\\s*[\\s>+~]\\s*");

  /** A chip class in a compound selector: {@code .chip} or a class ending in {@code -chip}. */
  private static final Pattern CHIP_CLASS = Pattern.compile("\\.(?:[\\w-]*[-_])?chip(?![\\w-])");

  /**
   * Asserts that the kernel hides a chip that carries the {@code hidden} attribute.
   *
   * @throws IOException if the stylesheet cannot be read
   * @throws URISyntaxException if the classpath root cannot be resolved
   */
  @Test
  void theKernelHidesAChipThatCarriesTheHiddenAttribute() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(KERNEL), ".chip[hidden]"))
        .as("a `.chip[hidden]` rule of the kernel sets `display: none`")
        .anyMatch(body -> CssRules.declares(body, "display", "none"));
  }

  /**
   * Asserts that no stylesheet besides the kernel carries a rule that targets a chip by its {@code
   * hidden} attribute.
   *
   * @throws IOException if a stylesheet cannot be read
   * @throws URISyntaxException if the classpath root cannot be resolved
   */
  @Test
  void noOtherStylesheetAddsAHiddenRuleForAChip() throws IOException, URISyntaxException {
    Path cssRoot = CssSources.mainResources().resolve("static/css");
    Path kernel = CssSources.mainResources().resolve(KERNEL);
    List<Path> sheets = CssSources.files(cssRoot, ".css");
    List<String> offenders = new ArrayList<>();
    for (Path sheet : sheets) {
      if (sheet.equals(kernel)) {
        continue;
      }
      for (Rule rule : CssRules.read(sheet)) {
        rule.entries().stream()
            .filter(HiddenChipTest::targetsAHiddenChip)
            .forEach(entry -> offenders.add(cssRoot.relativize(sheet) + ": " + entry));
      }
    }
    assertThat(sheets).as("the stylesheets are still there to be checked").hasSizeGreaterThan(20);
    assertThat(offenders)
        .as("the kernel's `.chip[hidden]` hides every chip; a page adds no rule of its own")
        .isEmpty();
  }

  /**
   * Tells whether a selector's last compound names a chip class together with {@code [hidden]}.
   *
   * @param selector one selector of a rule's selector list, with single spaces
   * @return whether the selector targets a chip by its hidden attribute
   */
  private static boolean targetsAHiddenChip(@NotNull String selector) {
    String[] compounds = COMBINATOR.split(selector.strip());
    String last = compounds[compounds.length - 1];
    return last.contains("[hidden]") && CHIP_CLASS.matcher(last).find();
  }
}

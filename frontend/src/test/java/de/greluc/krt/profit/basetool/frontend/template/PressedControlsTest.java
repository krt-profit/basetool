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

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Holds the design system's look of a toggle and of a button that stays on (REQ-UI-028). */
class PressedControlsTest {

  private static final String STYLES = "static/css/kernel/styles.css";

  private static final String PRESSED =
      ":is(.krt-toggle, .btn:not(.nav-star))[aria-pressed='true']";

  @Test
  void aPressedControlLooksLikeASelection() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(STYLES), PRESSED).getFirst())
        .contains("linear-gradient(var(--control-selected-bg) 0 0)")
        .contains("border-color: var(--control-selected-border)")
        .contains("inset 0 -3px 0 0 var(--control-selected-border)");
  }

  @Test
  void hoverKeepsAPressedControlApartFromOneAtRest() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(STYLES), PRESSED + ":hover:not(:disabled)"))
        .singleElement()
        .satisfies(rule ->
            assertThat(rule)
                .contains("--control-selected-border: var(--color-accent-light)")
                .contains("background-color: var(--control-bg-hover)"));
  }

  @Test
  void aToggleShowsTheFocusRing() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(STYLES), ".krt-toggle:focus-visible"))
        .singleElement()
        .satisfies(rule ->
            assertThat(CssRules.declares(rule, "outline", "2px solid var(--color-primary)"))
                .isTrue());
  }

  @Test
  void theStartPageButtonHasNoPressedLookOfItsOwn() throws IOException, URISyntaxException {
    List<String> selectors =
        CssRules.read(STYLES).stream().flatMap(rule -> rule.entries().stream()).toList();

    assertThat(selectors)
        .contains(".nav-start-page")
        .noneMatch(selector -> selector.startsWith(".nav-start-page[aria-pressed"))
        .noneMatch(selector -> selector.startsWith(".nav-start-page:hover"));
  }
}

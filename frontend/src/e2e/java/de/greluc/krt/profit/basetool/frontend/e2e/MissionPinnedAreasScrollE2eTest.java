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

package de.greluc.krt.profit.basetool.frontend.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ReducedMotion;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Verifies that a control of the mission edit form brought into view by a scroll or by focus lands
 * clear of the pinned head and the sticky save bar (REQ-MISSION-038).
 */
@Tag("e2e")
class MissionPinnedAreasScrollE2eTest {

  /** Provisions the shared stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = "test-admin";
  private static final String PASSWORD = "test-admin-pw";

  /** The edit form's control the checks bring into view. */
  private static final String CONTROL = "#mission-meeting-point";

  /** Scrolls the page to its top. */
  private static final String TO_TOP = "() => window.scrollTo({ top: 0, behavior: 'instant' })";

  /** Scrolls the page to its end. */
  private static final String TO_END =
      "() => window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'instant' })";

  /**
   * Hit-tests the control's top and bottom edge at its horizontal centre and names what covers
   * either edge; an empty result means both edges are the control's own.
   */
  private static final String COVERED_EDGES =
      """
      control => {
        const describe = (el) => el
            ? el.tagName.toLowerCase() + (el.id ? '#' + el.id : '')
                + (el.classList.length ? '.' + [...el.classList].join('.') : '')
            : 'nothing';
        const box = control.getBoundingClientRect();
        const x = box.left + box.width / 2;
        return [['top', box.top + 2], ['bottom', box.bottom - 2]]
            .map(([edge, y]) => [edge, document.elementFromPoint(x, y)])
            .filter(([, hit]) => hit !== control && !control.contains(hit))
            .map(([edge, hit]) => edge + ' edge at ' + Math.round(box.top) + '..'
                + Math.round(box.bottom) + ' under ' + describe(hit))
            .join('; ');
      }
      """;

  private static Playwright playwright;
  private static Browser browser;
  private static String missionId;

  /** Launches the browser and, for the ephemeral stack, seeds one mission to edit. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    if (STACK.managesStack()) {
      BackendSeeder seeder = new BackendSeeder();
      seeder.ensureIridiumMembership(USERNAME, PASSWORD);
      missionId = seeder.createMission(USERNAME, PASSWORD, "E2E pinned areas mission", true);
    }
  }

  /** Releases the browser and the Playwright driver process. */
  @AfterAll
  static void tearDown() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
  }

  /**
   * Scrolls the control into view with each alignment from the page's end, and focuses it from both
   * ends of the page; each time both of its edges must be its own.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param touch whether the context reports a touch screen
   */
  @ParameterizedTest(name = "{0}x{1}")
  @CsvSource({"1280, 720, false", "375, 812, true"})
  void aControlBroughtIntoViewIsClearOfThePinnedAreas(int width, int height, boolean touch) {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    Path auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(auth)
                .setViewportSize(width, height)
                .setHasTouch(touch)
                .setReducedMotion(ReducedMotion.REDUCE))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/missions/" + missionId + "?tab=verw");
        page.waitForLoadState();
        Locator control = page.locator(CONTROL);
        List<String> covered = new ArrayList<>();
        for (String block : List.of("start", "center", "end")) {
          page.evaluate(TO_END);
          control.evaluate(
              "(el, block) => el.scrollIntoView({ block, behavior: 'instant' })", block);
          record(covered, "scrollIntoView " + block, control);
        }
        for (String from : List.of(TO_TOP, TO_END)) {
          page.evaluate(from);
          control.evaluate("el => { el.blur(); el.focus(); }");
          record(covered, "focus from " + (TO_TOP.equals(from) ? "top" : "end"), control);
        }
        assertThat(covered).as("covered at %dx%d", width, height).isEmpty();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "mission-pinned-areas-" + width + "x" + height);
        throw failure;
      }
    }
  }

  /**
   * Records what covers the control's edges after a move, if anything.
   *
   * @param covered the findings so far
   * @param move the move that brought the control into view
   * @param control the control
   */
  private static void record(
      @NotNull List<String> covered, @NotNull String move, @NotNull Locator control) {
    String edges = (String) control.evaluate(COVERED_EDGES);
    if (!edges.isEmpty()) {
      covered.add(move + ": " + edges);
    }
  }
}

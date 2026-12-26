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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks without a stack that the entries of a link picker show the name and the technical key on
 * lines of their own, and that the candidate cards of a review case that share a row, and their
 * preview buttons, start at the same height.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class CandidateListLayoutE2eTest {

  private static final String ORIGIN = "https://candidates.test";

  /** A link picker's list and a review case's candidates as the catalogue scripts render them. */
  private static final String FIXTURE =
      """
      <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/pages/catalogue/admin-p4k-import.css">
      </head><body><main>
      <ul class="link-candidates"><li><span><span class="cell-title">New Babbage</span>
        <span class="cell-sub data-value--mono">Stanton4_NewBabbage · LandingZone</span></span>
        <button type="button" class="btn btn-ghost btn-xs">Auswählen</button></li></ul>
      <ul class="p4k-review-candidates">
        <li class="card card--inset p4k-review-candidate"><div class="p4k-review-heading"><h5>Pyro / RAB-A</h5>
          <button class="btn btn-ghost btn-xs" type="button">Vorschau</button></div></li>
        <li class="card card--inset p4k-review-candidate"><div class="p4k-review-heading"><h5>Stanton / ArcCorp / Area18</h5>
          <button class="btn btn-ghost btn-xs" type="button">Vorschau</button></div></li>
        <li class="card card--inset p4k-review-candidate"><div class="p4k-review-heading"><h5>Stanton / ArcCorp / ARC-L1 Wide Forest Station</h5>
          <button class="btn btn-ghost btn-xs" type="button">Vorschau</button></div></li></ul>
      </main></body></html>
      """;

  /** The width at which three candidate cards share a row. */
  private static final int DESKTOP_WIDTH = 1280;

  private static final int HEIGHT = 800;

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the configured browser. */
  @BeforeAll
  static void openBrowser() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, false);
  }

  /** Releases the browser and the Playwright driver process. */
  @AfterAll
  static void closeBrowser() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
  }

  /**
   * Asserts that the key starts below the name.
   *
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {375, DESKTOP_WIDTH})
  void aPickerEntry_showsNameAndKeyOnLinesOfTheirOwn(int width) {
    try (BrowserContext context = fixtureContext(width)) {
      Page page = openFixture(context);

      double nameBottom = edge(page, ".link-candidates .cell-title", "bottom");
      double keyTop = edge(page, ".link-candidates .cell-sub", "top");

      assertThat(keyTop).isGreaterThanOrEqualTo(nameBottom);
    }
  }

  /**
   * Asserts that the cards of one row and their preview buttons have the same upper edge, however
   * long a title is.
   *
   * @param selector the elements to compare, one for each card
   */
  @ParameterizedTest
  @ValueSource(strings = {".p4k-review-candidate", ".p4k-review-candidate .btn"})
  void theCandidateCardsOfARow_startAtTheSameHeight(String selector) {
    try (BrowserContext context = fixtureContext(DESKTOP_WIDTH)) {
      Page page = openFixture(context);

      List<?> tops =
          (List<?>)
              page.evaluate(
                  """
                  selector => [...document.querySelectorAll(selector)]
                    .map(element => Math.round(element.getBoundingClientRect().top))
                  """,
                  selector);

      assertThat(tops).hasSize(3);
      assertThat(tops.stream().distinct().count()).as("upper edges %s", tops).isEqualTo(1);
    }
  }

  /**
   * Reads an edge of an element's box.
   *
   * @param page the fixture page
   * @param selector the element
   * @param side the edge's name in the element's client rectangle
   * @return the position in CSS pixels
   */
  private static double edge(Page page, String selector, String side) {
    return ((Number)
            page.locator(selector)
                .evaluate("(element, side) => element.getBoundingClientRect()[side]", side))
        .doubleValue();
  }

  /**
   * A context that answers the fixture origin from the checkout's assets.
   *
   * @param width the viewport width in CSS pixels
   * @return the context; the caller closes it
   */
  private static BrowserContext fixtureContext(int width) {
    BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, HEIGHT));
    context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, FIXTURE));
    return context;
  }

  /**
   * Opens the fixture and waits for its fonts.
   *
   * @param context the fixture context
   * @return the loaded page
   */
  private static Page openFixture(BrowserContext context) {
    Page page = context.newPage();
    page.navigate(ORIGIN + "/");
    page.evaluate("() => document.fonts.ready.then(() => true)");
    return page;
  }
}

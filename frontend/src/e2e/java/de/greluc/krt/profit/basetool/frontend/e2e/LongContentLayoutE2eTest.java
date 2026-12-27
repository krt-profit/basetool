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
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks without a stack, on the markup of the shipped templates, that long or wide content stays
 * in its place: the number of ships of a type on one line, the delete button of a form row inside
 * the row, and the lists of the trade routes inside their card.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class LongContentLayoutE2eTest {

  private static final String ORIGIN = "https://long-content.test";

  private static final int HEIGHT = 800;

  /** The narrowest window whose lists are tables and not stacked cards, in CSS pixels. */
  private static final int NARROWEST_TABLE = 769;

  private static final String PAGE =
      """
      <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/kernel/overflow.css">
      <link rel="stylesheet" href="%s">
      </head><body><main>%s</main></body></html>
      """;

  /** The menu a row of a list ends with, which the shipped template takes from a fragment. */
  private static final String MENU =
      "<button type=\"button\" class=\"btn btn-ghost btn-icon overflow-menu__toggle\"></button>";

  private static final String MENU_FRAGMENT =
      "(?s)<th:block th:replace=[^>]*overflowMenu.*?</th:block>\\s*</th:block>";

  /** Tells on how many lines the text of each matching element stands. */
  private static final String LINES =
      """
      selector => [...document.querySelectorAll(selector)].map(element => {
        const text = document.createRange();
        text.selectNodeContents(element);
        return new Set([...text.getClientRects()].map(line => Math.round(line.top))).size;
      })
      """;

  /** Lists the words of each matching element that stand on more than one line. */
  private static final String BROKEN_WORDS =
      """
      selector => [...document.querySelectorAll(selector)].flatMap(element => {
        const text = element.firstChild;
        return [...text.data.matchAll(/\\S+/g)].filter(word => {
          const range = document.createRange();
          range.setStart(text, word.index);
          range.setEnd(text, word.index + word[0].length);
          return new Set([...range.getClientRects()].map(line => Math.round(line.top))).size > 1;
        }).map(word => word[0]);
      })
      """;

  /** Tells how many pixels an element stands out on the right of an element around it. */
  private static final String OVERHANG =
      """
      ([inner, outer]) => {
        const element = document.querySelector(inner);
        return element.getBoundingClientRect().right
          - element.closest(outer).getBoundingClientRect().right;
      }
      """;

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
   * Asserts that a number of ships with three digits stands on one line.
   *
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {360, 768, 1024, 1280})
  void theNumberOfShips_staysOnOneLine(int width) throws IOException {
    String table =
        StaticFixtureServer.cut(
            "templates/hangar/hangar.html",
            "<table class=\"data-table data-table--stack hangar-tree\"",
            "</table>");
    try (BrowserContext context =
        fixtureContext(width, "/css/pages/hangar/hangar-squadron.css", card(table))) {
      Page page = openFixture(context);
      setText(page, ".hangar-tree__count", "128");

      assertThat((List<?>) page.evaluate(LINES, ".hangar-tree__count"))
          .isNotEmpty()
          .allMatch(Integer.valueOf(1)::equals);
    }
  }

  /**
   * Asserts that the delete button of an order's material row ends with the row.
   *
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {360, 768, 1024, 1280})
  void theDeleteButtonOfAnOrder_staysInItsRow(int width) throws IOException {
    String row =
        StaticFixtureServer.cut(
            "templates/joborder/orders-create.html",
            "<div class=\"material-row material-grid\"",
            "</button>");
    assertButtonInRow(
        width, "/css/pages/joborder/orders-create.css", form("", row), ".material-row");
  }

  /**
   * Asserts that the delete button of a stock entry's row ends with the row.
   *
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {360, 768, 1024, 1280})
  void theDeleteButtonOfAStockEntry_staysInItsRow(int width) throws IOException {
    String button =
        StaticFixtureServer.cut(
            "templates/inventory/fragments/inventory-entry-row.html",
            "<button type=\"button\" class=\"btn btn-ghost btn-icon entry-row__remove\"",
            "</button>");
    String row =
        """
        <div class="entry-row entry-grid"><div class="form-group entry-row__catalog"></div>
        <div class="form-group entry-row__quality"></div><div class="form-group entry-row__amount">
        </div><div class="form-group entry-row__location"></div>
        """
            + button;
    assertButtonInRow(
        width, "/css/pages/inventory/inventory-input.css", form("", row), ".entry-row");
  }

  /**
   * Asserts that the delete button of a refinery order's material ends with the row.
   *
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {360, 768, 1024, 1280})
  void theDeleteButtonOfARefineryOrder_staysInItsRow(int width) throws IOException {
    String cells =
        StaticFixtureServer.cut(
            "templates/refinery/refinery-orders-create.html",
            "<div class=\"form-group rod-good__in\">",
            "rfc-remove-material");
    String row = "<div class=\"material-entry rod-good\">" + cells + "\"></button></div>";
    assertButtonInRow(
        width, "/css/refinery/refinery-order-form.css", form("rod-form", row), ".rod-good");
  }

  /**
   * Asserts that a list of trade routes stays in its card when a member writes the longest name, or
   * a note, as one word.
   *
   * @param list the template's name of the list
   * @param width the viewport width in CSS pixels
   */
  @ParameterizedTest
  @CsvSource({
    "savedRoutes, 360", "savedRoutes, 810", "savedRoutes, 1024", "savedRoutes, 1600",
    "unitRoutes, 360", "unitRoutes, 810", "unitRoutes, 1024", "unitRoutes, 1600",
    "sharedRoutes, 360", "sharedRoutes, 810", "sharedRoutes, 1024", "sharedRoutes, 1600"
  })
  void aRouteNamedWithOneLongWord_staysInItsCard(String list, int width) throws IOException {
    try (BrowserContext context = routeListContext(list, width)) {
      Page page = openRouteList(context);
      setText(page, ".cell-title, .cell-sub", RoutePlannerSteps.unbrokenName("E2EList"));

      assertThat(overhang(page, "table", ".card")).isLessThanOrEqualTo(1);
    }
  }

  /**
   * Asserts that no list of trade routes breaks an ordinary word of a title, at the narrowest table
   * and with larger text as well.
   *
   * @param list the template's name of the list
   * @param textPercent the size of the text in percent of the browser's default
   */
  @ParameterizedTest
  @CsvSource({
    "savedRoutes, 100", "savedRoutes, 125", "unitRoutes, 100", "unitRoutes, 125",
    "sharedRoutes, 100", "sharedRoutes, 125", "endedFlights, 100", "endedFlights, 125"
  })
  void anOrdinaryTitleOfARoute_keepsItsWordsWhole(String list, int textPercent) throws IOException {
    try (BrowserContext context = routeListContext(list, NARROWEST_TABLE)) {
      Page page = openRouteList(context);
      setText(page, "td > .chip:not(:has(~ .cell-sub))", "Abgebrochen an Stopp 2");
      page.evaluate(
          "percent => { document.documentElement.style.fontSize = percent + '%'; }", textPercent);

      assertThat((List<?>) page.evaluate(BROKEN_WORDS, ".cell-title")).isEmpty();
    }
  }

  private static BrowserContext routeListContext(String list, int width) throws IOException {
    String table =
        StaticFixtureServer.cut(
                "templates/traderoute/routes.html",
                "<div class=\"card card--flush\" th:unless=\"${" + list + ".isEmpty()}\"",
                "</table>")
            .replaceAll(MENU_FRAGMENT, MENU);
    return fixtureContext(
        width,
        "/css/pages/traderoute/routes.css",
        "<div id=\"route-lists\">" + table + "</div></div>");
  }

  private static Page openRouteList(BrowserContext context) {
    Page page = openFixture(context);
    setText(page, ".utc-time, time", "27.12.2954, 15:26");
    return page;
  }

  private static void assertButtonInRow(int width, String css, String form, String row) {
    try (BrowserContext context = fixtureContext(width, css, form)) {
      assertThat(overhang(openFixture(context), row + " .btn-icon", row)).isLessThanOrEqualTo(1);
    }
  }

  private static String card(String content) {
    return "<div class=\"card card--flush\">" + content + "</div>";
  }

  private static String form(String type, String row) {
    return "<form class=\"form-layout card "
        + type
        + "\"><fieldset class=\"form-section\">"
        + row
        + "</div></fieldset></form>";
  }

  private static void setText(Page page, String selector, String text) {
    page.locator(selector)
        .evaluateAll(
            "(elements, text) => elements.forEach(element => { element.textContent = text; })",
            text);
  }

  private static double overhang(Page page, String inner, String outer) {
    return ((Number) page.evaluate(OVERHANG, List.of(inner, outer))).doubleValue();
  }

  /**
   * A context that answers the fixture origin from the checkout's assets.
   *
   * @param width the viewport width in CSS pixels
   * @param css the path of the page's own stylesheet
   * @param content the content of the page
   * @return the context; the caller closes it
   */
  private static BrowserContext fixtureContext(int width, String css, String content) {
    BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, HEIGHT));
    String html = PAGE.formatted(css, content);
    context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, html));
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

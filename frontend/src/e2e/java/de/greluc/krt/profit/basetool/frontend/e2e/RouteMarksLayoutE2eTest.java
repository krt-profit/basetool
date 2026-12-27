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

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks without a stack that the marks the route tool draws wrap on a phone and that its lists of
 * terminals break no ordinary word, all drawn by the scripts of the tool (REQ-TRADE-077).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class RouteMarksLayoutE2eTest {

  private static final String ORIGIN = "https://route-marks.test";

  private static final int PHONE_WIDTH = 360;
  private static final int HEIGHT = 800;

  /** The text size of the browser's default, in percent. */
  private static final int USUAL_TEXT = 100;

  /** The name of a commodity that is one word wider than the phone. */
  private static final String LONG_COMMODITY =
      "Quantumtreibstoffzusatzkonzentratbehaelterersatzteilpaket";

  /** What the names of the route tool's texts start with in the message bundle. */
  private static final String TEXTS = "traderoute.page.";

  /** The boxes the planner and the mission tab draw candidates and routes in. */
  private static final String FIXTURE =
      """
      <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/pages/traderoute/routes.css">
      </head><body><main>
      <section class="card"><div class="route-panel" id="candidates"></div></section>
      <section class="card" id="hits"></section>
      <ol class="mission-routes__list"><li class="card mission-route" id="route"></li></ol>
      </main></body></html>
      """;

  /** Gives the page its texts, which its templates provide otherwise. */
  private static final String PROVIDE_TEXTS =
      """
      (texts) => {
        window.krtRouteI18n = texts;
        window.krtI18nText = (text, key) => text ?? key;
      }
      """;

  /**
   * Draws a candidate that carries every mark, one of them with the name of a commodity, and that
   * is not on the route yet.
   */
  private static final String DRAW_CANDIDATE =
      """
      async (commodityName) => {
        const { krtHtml } = await import('/js/kernel/krt-html.js');
        const { candidateList } = await import('/js/traderoute/route-candidates.js');
        const availability = { value: 60 };
        const trade = { side: 'SALE', commodityName, scu: 8, price: 100, availability };
        const candidate = {
          rank: 1,
          stop: {
            terminalId: 'a',
            terminalName: 'Area 18',
            violations: ['AVOIDED'],
            trades: [trade],
          },
          overTimeLimit: true,
          reachesMinimumProfit: true,
        };
        const view = { key: 'upToHere', request: {}, taken: new Set(), verb: 'candidate.insert' };
        krtHtml.set(
          document.querySelector('#candidates'),
          candidateList({ upToHere: [candidate] }, view),
        );
      }
      """;

  /**
   * Draws a terminal that is on the route already, which gives it the widest button, as a candidate
   * with all its figures and as a hit of the terminal search.
   */
  private static final String DRAW_TAKEN_TERMINAL =
      """
      async () => {
        const { krtHtml } = await import('/js/kernel/krt-html.js');
        const { candidateList } = await import('/js/traderoute/route-candidates.js');
        const { terminalList } = await import('/js/traderoute/route-terminal-search.js');
        const id = 'a';
        const taken = new Set([id]);
        const verb = 'candidate.insert';
        const place = { locationKind: 'SPACE_STATION', starSystemName: 'Stanton' };
        const candidate = {
          rank: 1,
          stop: {
            ...place,
            terminalId: id,
            terminalName: 'Everus Harbor',
            bodyName: 'Hurston',
            violations: ['AVOIDED'],
            trades: [
              {
                side: 'SALE',
                commodityName: 'Medical Supplies',
                scu: 8,
                price: 100,
                availability: { value: 60 },
              },
            ],
          },
          figures: { profit: 1_234_567, seconds: 4_000, profitPerHour: 987_654 },
          reachesMinimumProfit: true,
        };
        krtHtml.set(
          document.querySelector('#candidates'),
          candidateList(
            { now: { profit: 1_000_000, seconds: 3_000 }, upToHere: [candidate] },
            { key: 'upToHere', request: {}, taken, verb },
          ),
        );
        const system = 's';
        const request = {
          places: { starSystemIds: [], locationKinds: [], loadingModes: [], monitoring: 'ANY' },
          offers: {},
          excludedTerminalIds: [id],
          avoided: { starSystemIds: [system] },
        };
        const terminal = { ...place, id, name: 'Everus Harbor', starSystemId: system };
        krtHtml.set(
          document.querySelector('#hits'),
          terminalList([terminal], request, taken, verb),
        );
      }
      """;

  /** Lists the words that stand on more than one line. */
  private static final String BROKEN_WORDS =
      """
      () => {
        const broken = [];
        for (const line of document.querySelectorAll('.route-candidate')) {
          const texts = document.createTreeWalker(line, NodeFilter.SHOW_TEXT);
          while (texts.nextNode()) {
            const text = texts.currentNode;
            if (!text.parentElement.checkVisibility()) continue;
            for (const { 0: word, index } of text.data.matchAll(/[\\p{L}\\d]+/gu)) {
              const range = document.createRange();
              range.setStart(text, index);
              range.setEnd(text, index + word.length);
              const tops = [...range.getClientRects()].map(({ top }) => Math.round(top));
              if (new Set(tops).size > 1) broken.push(word);
            }
          }
        }
        return broken;
      }
      """;

  /** Draws a mission route whose ship flies for a unit of that name. */
  private static final String DRAW_MISSION_ROUTE =
      """
      async (unitName) => {
        const { krtHtml } = await import('/js/kernel/krt-html.js');
        const { routeTile } = await import('/js/traderoute/mission-route-tile.js');
        const ships = [{ unitName, shipTypeName: 'Constellation Taurus', aboard: true }];
        const route = { name: 'Route', title: 'Area 18', ships, fleetSelected: true };
        const place = { index: 0, count: 1, manageable: false, open: false };
        krtHtml.set(document.querySelector('#route'), routeTile(route, place));
      }
      """;

  private static Playwright playwright;
  private static Browser browser;
  private static Map<String, String> texts;

  /**
   * Reads the German texts of the route tool and launches the configured browser.
   *
   * @throws IOException when the message bundle cannot be read
   */
  @BeforeAll
  static void openBrowser() throws IOException {
    Properties messages = new Properties();
    try (Reader bundle =
        Files.newBufferedReader(StaticFixtureServer.RESOURCES.resolve("messages_de.properties"))) {
      messages.load(bundle);
    }
    texts =
        messages.stringPropertyNames().stream()
            .filter(name -> name.startsWith(TEXTS))
            .collect(
                Collectors.toMap(name -> name.substring(TEXTS.length()), messages::getProperty));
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
   * Asserts that no mark of a candidate leaves its box or widens the page.
   *
   * @param commodity a name of several words, or of one word wider than the phone
   */
  @ParameterizedTest
  @ValueSource(strings = {"Medical Supplies", LONG_COMMODITY})
  void theMarksOfACandidateWrapOnAPhone(String commodity) {
    assertTidyWith(DRAW_CANDIDATE, commodity);
  }

  /** Asserts that the unfolded reasons of a candidate wrap a commodity wider than the phone. */
  @Test
  void theReasonsOfACandidateWrapOnAPhone() {
    try (BrowserContext context = fixtureContext(PHONE_WIDTH)) {
      Page page = draw(context, USUAL_TEXT, DRAW_CANDIDATE, LONG_COMMODITY);

      page.locator(".route-candidate__reasons > summary").click();

      assertThat(
              page.locator(".route-candidate__reasons li")
                  .filter(RoutePlannerSteps.named(LONG_COMMODITY)))
          .isVisible();
      PageLayout.assertTidy(page);
    }
  }

  /**
   * Asserts that no ship of a mission route leaves its tile or widens the page.
   *
   * @param unit a name of several words, or of one word wider than the phone
   */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "Bravo Frachtsicherung und Geleitschutz",
        "Frachtsicherungsgeschwaderbereitschaftsfuehrungsgruppe"
      })
  void theShipsOfAMissionRouteWrapOnAPhone(String unit) {
    assertTidyWith(DRAW_MISSION_ROUTE, unit);
  }

  /**
   * Asserts that a terminal's button leaves its name, its marks and its figures room for whole
   * words.
   *
   * @param width the width of the window
   * @param textPercent the size of the text
   */
  @ParameterizedTest
  @CsvSource({"360, 100", "360, 125", "1025, 100", "1025, 125", "1280, 125"})
  void aTerminalBreaksNoWord(int width, int textPercent) {
    try (BrowserContext context = fixtureContext(width)) {
      Page page = draw(context, textPercent, DRAW_TAKEN_TERMINAL, null);

      assertThat(page.locator(".route-candidate")).hasCount(2);
      assertEquals(List.of(), page.evaluate(BROKEN_WORDS));
      PageLayout.assertTidy(page);
    }
  }

  private static void assertTidyWith(String drawing, String name) {
    try (BrowserContext context = fixtureContext(PHONE_WIDTH)) {
      Page page = draw(context, USUAL_TEXT, drawing, name);

      assertThat(page.locator(".chip").filter(RoutePlannerSteps.named(name))).isVisible();
      PageLayout.assertTidy(page);
    }
  }

  /** Opens a context of that width that answers the fixture's origin from the checkout. */
  private static BrowserContext fixtureContext(int width) {
    BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setViewportSize(width, HEIGHT));
    context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, FIXTURE));
    return context;
  }

  /** Opens the fixture with its texts in that size, draws into it and waits for its fonts. */
  private static Page draw(
      BrowserContext context, int textPercent, String drawing, @Nullable String name) {
    Page page = context.newPage();
    page.navigate(ORIGIN + "/");
    page.evaluate(
        "(percent) => { document.documentElement.style.fontSize = `${percent}%`; }", textPercent);
    page.evaluate(PROVIDE_TEXTS, texts);
    page.evaluate(drawing, name);
    page.evaluate("() => document.fonts.ready.then(() => true)");
    return page;
  }
}

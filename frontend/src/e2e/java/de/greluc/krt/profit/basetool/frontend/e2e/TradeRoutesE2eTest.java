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
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.MINE;
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.chooseForMission;
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.named;
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.BoundingBox;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Searches, saves, shares and opens a trade route between two seeded terminals and pulls it into a
 * mission (REQ-TRADE-072 to REQ-TRADE-078, REQ-TRADE-088, REQ-TRADE-104, REQ-TRADE-107,
 * REQ-TRADE-112, REQ-TRADE-183, REQ-TRADE-185, REQ-TRADE-194).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class TradeRoutesE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final String FLIGHT_API = "/api/v1/trade-routes/flight";
  private static final String FLIGHT_STEP = "[data-testid='flight-layer'] #flight-step";
  private static final String CURRENT_ENTRY = "#starmap-route-body .is-current";
  private static final String ENTRY_IS_CLEAR =
      """
      () => {
        const box = part => document.querySelector(part).getBoundingClientRect();
        const entry = box('#starmap-route-body .is-current');
        return entry.top >= box('#starmap-route').top - 1
          && entry.bottom <= box('[data-map-flight-buttons]').top + 1;
      }
      """;
  private static final String STEP_IS_IN_SIGHT =
      """
      () => {
        const step = document.querySelector("[data-map-flight='on']");
        const { left, top, right, bottom } = step.getBoundingClientRect();
        const middle = (left + right) / 2;
        return window.scrollY === 0
          && [top + 2, bottom - 2].every(y => step.contains(document.elementFromPoint(middle, y)));
      }
      """;
  private static final String REFUSAL =
      """
      {"status":400,"code":"BAD_REQUEST",
       "detail":"Nicht gespeichert: Der Flug wurde inzwischen geändert. Du siehst jetzt den \
      aktuellen Stand."}
      """;
  private static final String REASON_IS_IN_SIGHT =
      """
      () => {
        const reason = document.querySelector('.map-section__notice > span');
        const { left, top, right, bottom } = reason.getBoundingClientRect();
        const middle = (left + right) / 2;
        return [top + 2, bottom - 2].every(y =>
          reason.parentElement.contains(document.elementFromPoint(middle, y)));
      }
      """;
  private static final int PHONE_WIDTH = 360;
  private static final int PHONE_HEIGHT = 780;
  private static final int SIDEWAYS_WIDTH = 844;
  private static final int SIDEWAYS_HEIGHT = 390;
  private static final int SMALL_SIDEWAYS_WIDTH = 667;
  private static final int SMALL_SIDEWAYS_HEIGHT = 375;
  private static final int LEAST_SIDEWAYS_WIDTH = 568;
  private static final int LEAST_SIDEWAYS_HEIGHT = 320;
  private static final int LOW_BAR_HEIGHT = 46;
  private static final int TOUCH_ROW_HEIGHT = 46;
  private static final int LEAST_NAME_WIDTH = 64;
  private static final int TABLET_WIDTH = 810;
  private static final int WINDOW_HEIGHT = 800;
  private static final int WIDE_FROM = 1025;

  /** What answers with the job of a search: its start and every read by its UUID. */
  private static final Pattern JOB =
      Pattern.compile("/api/proxy/trade-routes/jobs/(search|[0-9a-f-]{36})$");

  /** Takes a step of the running flight. */
  private static final Pattern POSITION = Pattern.compile("/position$");

  /** The list of the member's saved routes, which also takes a new one. */
  private static final Pattern SAVED = Pattern.compile("/api/proxy/trade-routes/saved$");

  /** The ships a member can plan with. */
  private static final Pattern SHIPS =
      Pattern.compile("/api/proxy/trade-routes/choices/ships\\?summary=true$");

  /** The longest thing the card of a ship says about it. */
  private static final String LONGEST_MARK = "kein Frachtraum mit diesem Loadout";

  /** The widest window in which a table stacks its cells. */
  private static final int STACKED_UP_TO = 768;

  /** Counts the different widths among the fields of the dialog with the stop times. */
  private static final String STOP_TIME_FIELD_WIDTHS =
      """
      () => new Set([...document.querySelectorAll('#route-times-modal input[data-route-time]')]
          .map(field => Math.round(field.getBoundingClientRect().width))).size
      """;

  /** Tells how many pixels the drive of a fleet entry has beyond its chosen text. */
  private static final String FLEET_DRIVE_SPARE =
      """
      () => {
        const select = document.querySelector('[data-fleet-drive]');
        const { font, paddingLeft, paddingRight } = getComputedStyle(select);
        const pen = document.createElement('canvas').getContext('2d');
        pen.font = font;
        const text = pen.measureText(select.selectedOptions[0].textContent.trim()).width;
        return select.clientWidth - parseFloat(paddingLeft) - parseFloat(paddingRight) - text;
      }
      """;

  /** Tells, while both show, whether the page's line stands clear below the maintenance banner. */
  private static final String LINE_BESIDE_BANNER =
      """
      () => {
        const banner = document.querySelector('#krt-maintenance-banner[data-state="back"]');
        const line = document.querySelector('[data-testid="route-page-notice"]');
        if (!banner || line.hidden) return null;
        const { bottom } = banner.getBoundingClientRect();
        const { top } = line.getBoundingClientRect();
        return top >= bottom ? 'clear' : `covered: starts at ${top}, banner ends at ${bottom}`;
      }
      """;

  private static final int MOST_STOPS = 10;

  /** The position of the stop the index jumps to, far from both ends of the route. */
  private static final int JUMP = 5;

  /** Below how many pixels under the bar a tile counts as brought to it. */
  private static final int NEAR = 48;

  /** A phone, a tablet and two desktops, the last width being the one the tests go on with. */
  private static final int[] WINDOW_WIDTHS = {PHONE_WIDTH, TABLET_WIDTH, 1024, 1600};

  private static Playwright playwright;
  private static Browser browser;
  private static RoutePlannerSteps planner;

  /** Launches the browser, seeds two terminals with a price each and switches the tool on. */
  @BeforeAll
  static void setUp() {
    Assumptions.assumeTrue(STACK.managesStack(), "the terminals are seeded over JDBC");
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, true);
    planner = new RoutePlannerSteps(browser, STACK.baseUrl(), USERNAME, PASSWORD);
    planner.prepare();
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

  /** Compares the same cargo at the default margin and at zero on a phone (REQ-TRADE-200). */
  @Test
  void aMarginChangesCapitalAndCautiousProfitButNotExpectedProfit() {
    try (BrowserContext context =
        planner.signedIn(
            new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        Locator expected = page.locator("[data-figure='profit'] .kpi-value");
        Locator cautious = page.locator("[data-figure='profit'] .kpi-sub");
        Locator capital = page.locator("[data-figure='capital'] .kpi-value");
        assertThat(expected).containsText(Pattern.compile("1[.,]500"));
        assertThat(cautious).containsText(Pattern.compile("1[.,]325"));
        assertThat(capital).containsText(Pattern.compile("1[.,]050"));
        PageLayout.assertTidy(page);

        page.locator("[data-testid='route-expand']").click();
        page.locator("[data-route-group='offers'] > summary").click();
        Locator margin = page.locator("[data-testid='route-safety-margin']");
        assertThat(margin).hasValue("5");
        margin.fill("0");
        margin.blur();
        page.locator("#route-search").click();
        assertThat(capital).containsText(Pattern.compile("1[.,]000"));
        assertThat(expected).containsText(Pattern.compile("1[.,]500"));
        assertThat(cautious).hasText("");
        PageLayout.assertTidy(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-margin");
        throw failure;
      }
    }
  }

  /** Only a whole safety margin and commodity limit may reach a search (REQ-TRADE-073). */
  @Test
  void invalidRouteNumbersStayVisibleUntilCorrected() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        page.locator("[data-route-group='offers'] > summary").click();
        Locator margin = page.locator("[data-testid='route-safety-margin']");
        Locator error = page.locator("#route-margin-error");
        Locator search = page.locator("#route-search");
        List<JsonObject> searches = new ArrayList<>();
        page.onRequest(request -> {
          if (request.url().endsWith("/api/proxy/trade-routes/jobs/search")) {
            searches.add(JsonParser.parseString(request.postData()).getAsJsonObject());
          }
        });

        margin.fill("1,5");
        margin.blur();
        search.click();
        assertThat(margin).isFocused();
        assertThat(margin).hasValue("1,5");
        assertThat(margin).hasAttribute("aria-invalid", "true");
        assertThat(error).isVisible();
        margin.fill("");
        margin.pressSequentially("1.5");
        search.click();
        assertThat(margin).hasValue("1.5");
        assertThat(error).isVisible();
        margin.fill("1x5");
        search.click();
        assertThat(margin).hasValue("1x5");
        assertThat(error).isVisible();

        margin.fill("30");
        margin.blur();
        assertThat(margin).hasValue("25");
        assertThat(page.locator("#route-cut-margin")).isVisible();
        margin.fill("5,0");
        margin.blur();
        assertThat(margin).hasValue("5");
        assertThat(error).isHidden();
        page.locator("[data-route-group='commodities'] > summary").click();
        Locator limit = page.locator("[data-testid='route-commodity-limit']");
        assertThat(limit).hasValue("3");
        limit.fill("1,5");
        search.click();
        assertThat(limit).isFocused();
        assertThat(limit).hasValue("1,5");
        assertThat(page.locator("#route-commodity-limit-error")).isVisible();
        limit.fill("0");
        limit.blur();
        assertThat(page.locator("#route-commodity-limit-error")).isHidden();
        page.waitForResponse("**/api/proxy/trade-routes/jobs/search", search::click);
        assertThat(page.locator("[data-testid='route-status']"))
            .hasClass(Pattern.compile("alert-success"));
        assertEquals(1, searches.size());
        JsonObject request = searches.getFirst();
        assertEquals("5", request.get("safetyMarginPercent").toString());
        assertEquals(
            "0", request.getAsJsonObject("commodities").get("maxDistinctCommodities").toString());
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-invalid-numbers");
        throw failure;
      }
    }
  }

  /** Searches a route, saves it, sees it in another tab, shares it and opens it by its code. */
  @Test
  void aMemberSearchesSavesAndSharesARoute() {
    String name = RoutePlannerSteps.unbrokenName("E2ERoute");
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page list = context.newPage();
      Page page = context.newPage();
      try {
        E2eSupport.navigate(list, STACK.baseUrl() + "/trade-routes/routes");
        planner.findRoute(page);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        assertEquals(
            page.locator("#route-ship-0-reserve").boundingBox().y,
            page.locator("#route-ship-0-capital").boundingBox().y,
            1,
            "the fields beside each other stand on one line");
        assertEquals(
            page.locator("#route-ship-0-drive").boundingBox().width,
            page.locator("#route-ship-0-count").boundingBox().width,
            1,
            "the count leaves no gap beside it");
        page.locator("[data-testid='route-times']").click();
        assertThat(page.locator("#route-times-modal")).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        page.setViewportSize(STACKED_UP_TO, WINDOW_HEIGHT);
        assertEquals(1, ((Number) page.evaluate(STOP_TIME_FIELD_WIDTHS)).intValue());
        page.setViewportSize(WINDOW_WIDTHS[WINDOW_WIDTHS.length - 1], WINDOW_HEIGHT);
        page.keyboard().press("Escape");

        E2eSupport.awaitRoomOf(list.locator("#route-lists"));
        save(page, name);

        Locator row = list.locator("[data-testid='saved-route-row']").filter(named(name));
        assertThat(row).hasCount(1);
        PageLayout.assertTidyAt(list, WINDOW_HEIGHT, WINDOW_WIDTHS);

        page.locator("[data-route-action='share']").click();
        page.locator("#route-share-name").fill(name);
        page.locator("[data-testid='route-share-modal-submit']").click();
        Locator code = page.locator("[data-testid='route-share-code']");
        assertThat(code).hasText(Pattern.compile("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{2}"));
        String shared = code.textContent().trim();

        page.keyboard().press("Escape");
        page.locator("[data-testid='route-code']").click();
        page.locator("#route-open-code").fill(shared);
        page.locator("[data-testid='route-open-modal-submit']").click();
        assertThat(page.locator("#route-title")).containsText(name);
        assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        E2eSupport.navigate(list, STACK.baseUrl() + "/trade-routes/routes?tab=shared");
        PageLayout.assertTidyAt(list, WINDOW_HEIGHT, WINDOW_WIDTHS);
        assertLinkOpensAfterSignIn(shared.replace("-", ""), name);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes");
        E2eSupport.dump(list, "trade-routes-list");
        throw failure;
      }
    }
  }

  /** Keeps the found route over a reload and scrolls nothing sideways on a phone. */
  @Test
  void aPhoneShowsTheRouteWithoutSidewaysScrollingAndKeepsItOverAReload() {
    try (BrowserContext context =
        planner.signedIn(
            new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        assertThat(page.locator("[data-testid='route-expand']")).isVisible();
        PageLayout.assertTidy(page);

        Locator pin = page.locator("[data-route-edit='pin'][data-stop='0']");
        pin.click();
        assertThat(pin).hasAttribute("aria-pressed", "true");

        page.reload();
        assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
        assertThat(pin).hasAttribute("aria-pressed", "true");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-phone");
        throw failure;
      }
    }
  }

  /** Keeps the longest mark of a ship inside its card on a phone (REQ-TRADE-072). */
  @Test
  void theLongestMarkOfAShipStaysInsideItsCardOnAPhone() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        page.route(SHIPS, TradeRoutesE2eTest::answerWithShipsThatCarryNothing);
        page.reload();
        assertThat(page.locator("[data-route-ship] .chip").filter(named(LONGEST_MARK))).isVisible();
        page.setViewportSize(PHONE_WIDTH, WINDOW_HEIGHT);
        page.locator("[data-testid='route-expand']").click();
        PageLayout.assertTidy(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-longest-mark");
        throw failure;
      }
    }
  }

  /** Answers with the real ships, none of whose types carries anything with its loadout. */
  private static void answerWithShipsThatCarryNothing(Route route) {
    APIResponse real = route.fetch();
    JsonObject ships = JsonParser.parseString(real.text()).getAsJsonObject();
    for (JsonElement type : ships.getAsJsonArray("types")) {
      type.getAsJsonObject().addProperty("refusal", "NO_CARGO_IN_LOADOUT");
    }
    route.fulfill(new Route.FulfillOptions().setResponse(real).setBody(ships.toString()));
  }

  /** Draws a route of the most stops a search allows on a phone and jumps to one of them. */
  @Test
  void aRouteOfTenStopsFitsAPhoneAndItsIndexJumpsToAStop() {
    try (BrowserContext context =
        planner.signedIn(
            new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        Locator index = page.locator(".route-index");
        assertThat(index).hasCount(0);

        page.route(JOB, TradeRoutesE2eTest::answerWithLongRoutes);
        page.locator("[data-testid='route-expand']").click();
        page.locator("#route-search").click();
        Locator tiles = page.locator("[data-route-stop-tile]");
        assertThat(tiles).hasCount(MOST_STOPS);
        assertThat(index).isVisible();
        PageLayout.assertTidy(page);

        Locator chip = index.locator("[data-route-jump='" + JUMP + "']");
        chip.click();
        assertThat(chip).hasAttribute("aria-current", "true");
        assertThat(index.locator("[aria-current]")).hasCount(1);
        double gap = tiles.nth(JUMP).boundingBox().y - bottomOf(index);
        assertTrue(gap >= 0 && gap < NEAR, () -> "the tile starts " + gap + " px below the bar");

        page.setViewportSize(TABLET_WIDTH, PHONE_HEIGHT);
        assertThat(tiles).hasCount(MOST_STOPS);
        assertThat(index).isHidden();
        PageLayout.assertTidy(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-ten-stops");
        throw failure;
      }
    }
  }

  /** Answers with the real state of a job, the stops and legs of its routes repeated. */
  private static void answerWithLongRoutes(Route route) {
    APIResponse real = route.fetch();
    JsonObject job = JsonParser.parseString(real.text()).getAsJsonObject();
    JsonElement result = job.get("result");
    if (result != null && result.isJsonObject()) {
      for (JsonElement found : result.getAsJsonObject().getAsJsonArray("routes")) {
        repeat(found.getAsJsonObject().getAsJsonArray("stops"), MOST_STOPS);
        repeat(found.getAsJsonObject().getAsJsonArray("legs"), MOST_STOPS - 1);
      }
    }
    route.fulfill(new Route.FulfillOptions().setResponse(real).setBody(job.toString()));
  }

  private static void repeat(JsonArray entries, int count) {
    int own = entries.size();
    while (entries.size() < count) {
      entries.add(entries.get(entries.size() % own).deepCopy());
    }
  }

  /** Puts the request beside the result from 1,025 px and above it below that (REQ-TRADE-072). */
  @Test
  void theRequestStandsBesideTheResultOnAWideWindowOnly() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      planner.findRoute(page);
      page.setViewportSize(WIDE_FROM, WINDOW_HEIGHT);
      assertThat(page.locator("[data-testid='route-expand']")).isHidden();
      assertTrue(resultTop(page) < requestBottom(page));

      page.setViewportSize(WIDE_FROM - 1, WINDOW_HEIGHT);
      assertThat(page.locator("[data-testid='route-expand']")).isVisible();
      assertThat(page.locator("[data-route-line]")).containsText("3 Stopps");
      assertTrue(resultTop(page) >= requestBottom(page));
    }
  }

  private static double requestBottom(Page page) {
    return bottomOf(page.locator("#route-request"));
  }

  private static double bottomOf(Locator element) {
    BoundingBox box = element.boundingBox();
    return box.y + box.height;
  }

  private static double resultTop(Page page) {
    return page.locator("#route-result").boundingBox().y;
  }

  /** Saves a route whose job is gone: the planner plans it anew first (REQ-TRADE-050). */
  @Test
  void aRouteWhoseJobExpiredIsPlannedAnewBeforeItIsSaved() {
    String name = "E2E Expired " + UUID.randomUUID();
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        page.evaluate(
            """
            () => {
              const work = JSON.parse(sessionStorage.getItem('trade_route_work'));
              const { id } = work.job;
              sessionStorage.setItem(
                'trade_route_work',
                JSON.stringify(work).replaceAll(id, crypto.randomUUID()));
            }
            """);
        page.reload();
        assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);

        save(page, name);

        assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
        E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/routes");
        assertThat(page.locator("[data-testid='saved-route-row']").filter(named(name))).hasCount(1);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-expired");
        throw failure;
      }
    }
  }

  /**
   * Loses the answer to a save whose dialog is closed by then, at the end of a phone's page: the
   * line of the page tells of it, and once the tool answers again neither the header nor the
   * maintenance banner covers it (REQ-TRADE-111).
   */
  @Test
  void aLostAnswerShowsOnThePageClearOfTheBanner() {
    try (BrowserContext context =
        planner.signedIn(
            new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        AtomicReference<Route> saving = new AtomicReference<>();
        page.route(
            SAVED,
            route -> {
              if ("POST".equals(route.request().method())) {
                saving.set(route);
              } else {
                route.resume();
              }
            });
        page.locator("[data-route-action='save']").click();
        page.locator("#route-save-name").fill("E2E Lost " + UUID.randomUUID());
        page.locator("[data-testid='route-save-modal-submit']").click();
        page.waitForCondition(() -> saving.get() != null);
        page.keyboard().press("Escape");
        assertThat(page.locator("#route-save-modal")).isHidden();
        page.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
        saving.get().abort();

        assertEquals("clear", page.waitForFunction(LINE_BESIDE_BANNER).jsonValue());
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-lost-answer");
        throw failure;
      }
    }
  }

  /** Opens a saved route again after a search of the same tab took its place (REQ-TRADE-108). */
  @Test
  void aSavedRouteOpensAgainAfterAnotherSearch() {
    String name = "E2E Reopened " + UUID.randomUUID();
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        save(page, name);
        Locator source = page.locator("#route-source");

        openSaved(page, name);
        assertThat(source).containsText(name);
        page.locator("#route-search").click();
        assertThat(source).isHidden();
        assertThat(page.locator("[data-testid='route-status']"))
            .hasClass(Pattern.compile("alert-success"));

        openSaved(page, name);
        assertThat(source).containsText(name);
        assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-reopened");
        throw failure;
      }
    }
  }

  /**
   * Opens a saved route on the starmap, measures beside it over a reload, goes back to it and
   * closes it (REQ-TRADE-188, REQ-TRADE-191 to REQ-TRADE-193).
   */
  @Test
  void aSavedRouteOpensOnTheStarmapAndComesBackWithTheHistory() {
    String name = "E2E Map " + UUID.randomUUID();
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        save(page, name);
        openOnStarmap(page, name);

        Locator route = page.locator("[data-testid='starmap-route']");
        Locator level = page.locator("#starmap-crumbs [aria-current]");
        Locator measurement = page.locator("#starmap-measure");
        Locator toggle = page.locator("#starmap-measure-toggle");
        assertThat(route).containsText(name);
        assertThat(route.locator("[data-map-route-stop]")).hasCount(2);
        assertThat(level).containsText("E2E Trade System");

        page.locator("#starmap-crumbs [data-map-level='']").click();
        toggle.click();
        assertThat(route).isHidden();
        page.reload();
        assertThat(measurement).isVisible();
        assertThat(level).not().containsText("E2E Trade System");
        toggle.click();
        assertThat(route).isVisible();

        route.locator("[data-map-route-stop]").first().click();
        assertThat(page).hasURL(Pattern.compile("object="));
        page.locator("[data-map-route-close]").click();
        assertThat(route).isHidden();
        assertThat(page).not().hasURL(Pattern.compile("savedRoute="));
        page.goBack();
        assertThat(route).isVisible();
        assertThat(page).hasURL(Pattern.compile("savedRoute="));
        assertThat(level).not().containsText("E2E Trade System");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-starmap");
        throw failure;
      }
    }
  }

  /**
   * Walks over the starmap before the route of the address is there, goes back to the first entry
   * and loads it again, which neither moves the map nor ends the measurement (REQ-TRADE-192).
   */
  @Test
  void anEntryLeftBeforeTheRouteWasThereOpensNothingAnew() {
    String name = "E2E Late " + UUID.randomUUID();
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        save(page, name);
        List<Route> held = new ArrayList<>();
        Predicate<String> savedRoute = url -> url.contains("/api/proxy/trade-routes/saved/");
        page.route(savedRoute, held::add);
        openOnStarmap(page, name);
        page.waitForCondition(() -> !held.isEmpty());

        Locator route = page.locator("[data-testid='starmap-route']");
        Locator level = page.locator("#starmap-crumbs [aria-current]");
        page.locator("#starmap-list [data-map-id]").filter(named("E2E Trade System")).click();
        assertThat(level).containsText("E2E Trade System");
        page.locator("#starmap-crumbs [data-map-level='']").click();
        held.forEach(Route::resume);
        assertThat(route).containsText(name);
        assertThat(level).not().containsText("E2E Trade System");

        page.goBack();
        assertThat(level).containsText("E2E Trade System");
        page.goBack();
        assertThat(level).not().containsText("E2E Trade System");
        page.locator("#starmap-measure-toggle").click();
        page.unroute(savedRoute);
        page.reload();
        assertThat(page.locator("#starmap-measure")).isVisible();
        assertThat(level).not().containsText("E2E Trade System");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-routes-starmap-late");
        throw failure;
      }
    }
  }

  /**
   * Flies a route on the starmap of two devices: a double tap takes one step, a step reaches the
   * other device without a reload, and the end leaves the route without its buttons
   * (REQ-TRADE-194).
   */
  @Test
  void aFlightIsSteppedOnTheStarmapOfTwoDevices() {
    try (BrowserContext first = planner.signedIn(new Browser.NewContextOptions());
        BrowserContext second =
            planner.signedIn(
                new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = first.newPage();
      Page other = second.newPage();
      try {
        planner.findRoute(page);
        page.locator("[data-route-action='fly']").click();
        assertThat(page.locator(FLIGHT_STEP)).isVisible();
        page.locator(".flight-map > a").click();
        Locator view = page.locator("[data-map-flight='view']");
        assertThat(view).hasAttribute("data-map-flight-step", "0");
        E2eSupport.navigate(other, page.url());
        assertThat(other.locator("[data-map-flight='view']")).isVisible();

        view.click();
        tickEveryJob(page);
        page.keyboard().press("Escape");
        page.locator("[data-map-flight='on']").dblclick();
        assertThat(other.locator("[data-map-flight='back']"))
            .hasAttribute("data-map-flight-step", "1");
        assertThat(page.locator("[data-map-flight='back']")).isVisible();
        assertCurrentEntryIsClear(other);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        other.reload();
        assertThat(other.locator("[data-testid='flight-bar']")).isVisible();
        assertCurrentEntryIsClear(other);
        assertFocusLeavesTheList(other);
        other.setViewportSize(SIDEWAYS_WIDTH, SIDEWAYS_HEIGHT);
        assertFlightFitsALowWindow(other);
        other.setViewportSize(SMALL_SIDEWAYS_WIDTH, SMALL_SIDEWAYS_HEIGHT);
        assertFlightFitsALowWindow(other);
        assertDetailsLeaveTheList(other);
        assertARefusalIsInSight(other);
        other.setViewportSize(SIDEWAYS_WIDTH, SIDEWAYS_HEIGHT);
        assertLostStepKeepsTheRouteName(other);
        other.setViewportSize(PHONE_WIDTH, PHONE_HEIGHT);

        other.locator("[data-map-flight='on']").click();
        assertThat(view).hasAttribute("data-map-flight-step", "2");
        assertCurrentEntryIsClear(page);
        assertCurrentEntryIsClear(other);
        view.click();
        tickEveryJob(page);
        page.locator("[data-flight-act='finish']").click();
        assertThat(page.locator("#flight-end")).isVisible();
        assertThat(other.locator("[data-map-flight]")).hasCount(0);
        assertThat(other.locator("[data-testid='starmap-route'] [data-map-route-stop]"))
            .hasCount(2);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-flight");
        E2eSupport.dump(other, "starmap-flight-second");
        throw failure;
      } finally {
        endFlight();
      }
    }
  }

  /**
   * Waits until the current stop or leg stands in the list and clear of the buttons of the flight.
   */
  private static void assertCurrentEntryIsClear(Page page) {
    assertThat(page.locator(CURRENT_ENTRY)).hasCount(1);
    page.waitForFunction(ENTRY_IS_CLEAR);
  }

  /** Checks the one line of the flight's bar and the step that shows without scrolling the page. */
  private static void assertFlightFitsALowWindow(Page page) {
    page.evaluate("() => window.scrollTo(0, 0)");
    page.waitForFunction(STEP_IS_IN_SIGHT);
    double bar = page.locator("[data-testid='flight-bar']").boundingBox().height;
    assertTrue(bar <= LOW_BAR_HEIGHT, () -> "the bar is " + bar + "px high");
    PageLayout.assertTidy(page);
  }

  /**
   * Checks that the reason why a step does not count shows beside the step without scrolling. In
   * the lowest window, where the page has to be scrolled to the buttons, it still fits beside them.
   */
  private static void assertARefusalIsInSight(Page page) {
    page.route(
        POSITION,
        step ->
            step.fulfill(
                new Route.FulfillOptions()
                    .setStatus(HttpURLConnection.HTTP_BAD_REQUEST)
                    .setContentType("application/problem+json")
                    .setBody(REFUSAL)));
    page.locator("[data-map-flight='on']").click();
    assertThat(page.locator(".map-section__notice")).isVisible();
    page.waitForFunction(REASON_IS_IN_SIGHT);
    page.waitForFunction(STEP_IS_IN_SIGHT);
    page.setViewportSize(LEAST_SIDEWAYS_WIDTH, LEAST_SIDEWAYS_HEIGHT);
    Locator notice = page.locator(".map-section__notice");
    page.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
    page.waitForFunction(REASON_IS_IN_SIGHT);
    BoundingBox reason = notice.boundingBox();
    BoundingBox step = page.locator("[data-map-flight='on']").boundingBox();
    assertEquals(step.y, reason.y, 1, "the reason stands beside the button");
    assertTrue(
        step.height <= TOUCH_ROW_HEIGHT,
        () -> "the reason makes the row " + step.height + "px high");
    page.unroute(POSITION);
  }

  /** Checks the line about a step without an answer, which stands below the name of the route. */
  private static void assertLostStepKeepsTheRouteName(Page page) {
    page.route(POSITION, Route::abort);
    page.locator("[data-map-flight='on']").click();
    Locator bar = page.locator("[data-testid='flight-bar']");
    Locator lost = bar.locator("[data-flight-bar='unsure']");
    assertThat(lost).isVisible();
    BoundingBox name = bar.locator(".flight-bar__name").boundingBox();
    BoundingBox line = lost.boundingBox();
    assertTrue(name.width >= LEAST_NAME_WIDTH, () -> "the name is " + name.width + "px wide");
    assertTrue(line.y >= name.y + name.height, "the line stands below the name");
    assertEquals(bar.boundingBox().width, line.width, 1, "the line takes the whole width");
    PageLayout.assertTidy(page);
    page.unroute(POSITION);
  }

  /**
   * Checks that the list stays where the member scrolled it while the details of a stop hide it.
   */
  private static void assertDetailsLeaveTheList(Page page) {
    Locator list = page.locator("#starmap-route");
    Object scrolled =
        list.evaluate("list => { list.scrollTop = list.scrollHeight; return list.scrollTop; }");
    assertNotEquals(0, ((Number) scrolled).intValue(), "the list scrolls");
    assertEquals(false, page.evaluate(ENTRY_IS_CLEAR), "the entry is out of view");
    list.locator("[data-map-route-stop]").first().dispatchEvent("click");
    Locator close = page.locator("[data-details-close]");
    assertThat(close).isVisible();
    assertThat(list).isHidden();
    close.click();
    assertThat(list).isVisible();
    page.evaluate("() => new Promise(done => requestAnimationFrame(() => setTimeout(done)))");
    assertEquals(scrolled, list.evaluate("list => list.scrollTop"));
    list.evaluate("list => { list.scrollTop = 0; }");
  }

  /** Checks that neither the way to a button of the flight nor its focus scrolls the list. */
  private static void assertFocusLeavesTheList(Page page) {
    Locator list = page.locator("#starmap-route");
    list.evaluate("list => { list.scrollTop = 0; }");
    Locator step = page.locator("[data-map-flight='on']");
    step.scrollIntoViewIfNeeded();
    step.focus();
    assertEquals(0, ((Number) list.evaluate("list => list.scrollTop")).intValue());
  }

  /** Ticks what is loaded at the stop the open flight view shows. */
  private static void tickEveryJob(Page page) {
    assertThat(page.locator(FLIGHT_STEP)).isVisible();
    Locator open = page.locator("[data-flight-tick]:not(:checked)");
    for (int left = open.count(); left > 0; left--) {
      open.first().click();
      assertThat(open).hasCount(left - 1);
      assertThat(page.locator(".flight-job[aria-busy]")).hasCount(0);
    }
  }

  /** Gives up a flight a failed test left behind, which every page of the member would show. */
  private static void endFlight() {
    BackendSeeder seeder = new BackendSeeder();
    if (seeder.attemptGetStatus(USERNAME, PASSWORD, FLIGHT_API) != HttpURLConnection.HTTP_OK) {
      return;
    }
    JsonObject flight =
        JsonParser.parseString(seeder.getBody(USERNAME, PASSWORD, FLIGHT_API)).getAsJsonObject();
    seeder.postBody(
        USERNAME,
        PASSWORD,
        FLIGHT_API + "/" + flight.get("id").getAsString() + "/abandon",
        "{\"routeCounter\":" + flight.get("routeCounter").getAsLong() + "}");
  }

  /** Reports from the place details of the starmap in a dialog that fits a phone. */
  @Test
  void theReportDialogOfTheStarmapFitsAPhone() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/starmap?tab=trade&object=" + MINE);
        page.locator("[data-map-report]").first().click();
        assertThat(page.locator("#rating-report-modal")).isVisible();
        assertThat(page.locator("[data-rating-pick]")).isVisible();
        PageLayout.assertTidyAt(page, PHONE_HEIGHT, PHONE_WIDTH);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-report");
        throw failure;
      }
    }
  }

  /** Pulls a saved route into a mission, sees it in another tab and on the operation's page. */
  @Test
  void aSavedRouteJoinsAMissionAndShowsOnItsOperation() {
    String name = RoutePlannerSteps.unbrokenName("E2EMission");
    String operation = new BackendSeeder().createOperation(USERNAME, PASSWORD, name);
    String tab = planner.createMission(name, operation);
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page watching = context.newPage();
      Page page = context.newPage();
      try {
        planner.findRoute(page);
        save(page, name);

        E2eSupport.navigate(watching, tab);
        assertThat(watching.locator("#mission-routes-empty")).isVisible();
        E2eSupport.awaitRooms(watching, RoutePlannerSteps.missionRoom(watching));
        E2eSupport.navigate(page, tab);
        chooseForMission(page, name);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        page.locator("[data-testid='mission-route-add-submit']").click();

        assertThat(page.locator("[data-mission-route]").filter(named(name))).hasCount(1);
        assertThat(watching.locator("[data-mission-route]").filter(named(name))).hasCount(1);
        page.locator("[data-mission-open]").click();
        assertThat(page.locator("[data-mission-plan] [data-route-stop-tile]")).hasCount(2);
        assertThat(page.locator("[data-fleet-drive]")).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);

        E2eSupport.navigate(page, STACK.baseUrl() + "/operations/" + operation);
        assertThat(page.locator("[data-testid='operation-routes']")).containsText(name);
        page.locator("#optab-missions").click();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);

        watching.setViewportSize(PHONE_WIDTH, WINDOW_HEIGHT);
        E2eSupport.navigate(watching, tab + "&lang=de");
        assertThat(watching.locator("#tab-routes"))
            .isInViewport(new LocatorAssertions.IsInViewportOptions().setRatio(1));
        watching.locator("[data-mission-open]").click();
        assertThat(watching.locator("[data-fleet-drive]")).isVisible();
        for (int width : WINDOW_WIDTHS) {
          watching.setViewportSize(width, WINDOW_HEIGHT);
          double spare = ((Number) watching.evaluate(FLEET_DRIVE_SPARE)).doubleValue();
          assertTrue(spare >= 0, "the drive lacks " + -spare + " px at " + width);
        }
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "mission-routes");
        E2eSupport.dump(watching, "mission-routes-watching");
        throw failure;
      }
    }
  }

  /** Puts a found route into a unit's list, sees it in another tab and opens its page. */
  @Test
  void aRouteJoinsTheListOfAUnitAndOpensOnItsPage() {
    String name = RoutePlannerSteps.unbrokenName("E2EUnit");
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page list = context.newPage();
      Page page = context.newPage();
      try {
        E2eSupport.navigate(list, STACK.baseUrl() + "/trade-routes/routes?tab=unit");
        planner.findRoute(page);
        page.locator("[data-route-action='unit']").click();
        page.locator("#route-unit-name").fill(name);
        E2eSupport.awaitRooms(
            list, list.locator("#route-lists").getAttribute("data-unit-topics").split(" "));
        page.locator("[data-testid='route-unit-modal-submit']").click();
        assertThat(page.locator("#route-unit-modal")).isHidden();

        Locator row = list.locator("[data-testid='unit-route-row']").filter(named(name));
        assertThat(row).hasCount(1);
        PageLayout.assertTidyAt(list, WINDOW_HEIGHT, WINDOW_WIDTHS);
        row.locator("a").first().click();
        assertThat(list.locator("#route-title")).containsText(name);
        assertThat(list.locator("[data-route-stop-tile]")).hasCount(2);
        PageLayout.assertTidyAt(list, WINDOW_HEIGHT, WINDOW_WIDTHS);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "unit-routes");
        E2eSupport.dump(list, "unit-routes-list");
        throw failure;
      }
    }
  }

  /** Reports a danger and a commodity from the fold, and finds both among the own reports. */
  @Test
  void aReportAboutAPlaceShowsAmongTheOwnOnes() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/ratings");
        assertThat(page.locator("[data-testid='rated-place']").first()).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        page.locator("[data-testid='rated-place']")
            .filter(named("E2E Trade Mine"))
            .locator("a")
            .first()
            .click();
        page.locator("[data-testid='rated-danger'] [data-rating-report]").first().click();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        page.locator("[data-rating-ask]").first().click();
        page.locator("[data-testid='rating-report-submit']").click();
        assertThat(page.locator("#rating-report-modal")).isHidden();

        Locator fold = page.locator("[data-testid='rating-fold']").first();
        fold.locator("summary").click();
        Locator line = fold.locator("[data-rating-report]").first();
        String goods = "[data-rating-report='" + line.getAttribute("data-rating-report") + "']";
        line.click();
        page.locator("[data-rating-ask]").first().click();
        page.locator("[data-testid='rating-report-submit']").click();
        assertThat(page.locator("[data-testid='rating-fold'] " + goods)).hasCount(0);
        assertThat(page.locator(goods)).isFocused();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);

        E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/ratings?tab=mine");
        assertThat(page.locator("#rating-reports tbody tr").filter(named("E2E Trade Mine")))
            .hasCount(2);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-ratings");
        throw failure;
      }
    }
  }

  /** Follows a link with an unknown code to the note that names it as unknown. */
  @Test
  void anUnknownCodeIsNamedAsUnknown() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/code/0000000000");
      assertThat(page.locator("#route-unknown")).isVisible();
    }
  }

  private static void openOnStarmap(Page page, String name) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/routes");
    Locator row = page.locator("[data-testid='saved-route-row']").filter(named(name));
    row.locator(".overflow-menu [aria-haspopup]").click();
    row.locator("[data-testid='saved-route-map']").click();
  }

  /** Follows the link of a shared route signed out, signs in and expects the route. */
  private static void assertLinkOpensAfterSignIn(String code, String name) {
    String link = STACK.baseUrl() + "/trade-routes/code/" + code;
    try (BrowserContext signedOut =
        browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) {
      E2eSupport.assertLoginRedirect(signedOut, link);
      Page page = signedOut.newPage();
      E2eSupport.login(page, STACK.baseUrl(), USERNAME, PASSWORD);
      page.waitForURL(url -> url.split("\\?", 2)[0].equals(link));
      assertThat(page.locator("#route-title")).containsText(name);
      assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
    }
  }

  private static void openSaved(Page page, String name) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/routes");
    page.locator("[data-testid='saved-route-row']")
        .filter(named(name))
        .locator("a")
        .first()
        .click();
  }
}

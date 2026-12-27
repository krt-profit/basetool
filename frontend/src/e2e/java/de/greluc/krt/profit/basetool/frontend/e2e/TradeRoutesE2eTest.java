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
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.chooseForMission;
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.named;
import static de.greluc.krt.profit.basetool.frontend.e2e.RoutePlannerSteps.save;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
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
 * REQ-TRADE-112, REQ-TRADE-183, REQ-TRADE-185).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class TradeRoutesE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final int PHONE_WIDTH = 360;
  private static final int PHONE_HEIGHT = 780;
  private static final int TABLET_WIDTH = 810;
  private static final int WINDOW_HEIGHT = 800;
  private static final int WIDE_FROM = 1025;

  /** What answers with the job of a search: its start and every read by its UUID. */
  private static final Pattern JOB =
      Pattern.compile("/api/proxy/trade-routes/jobs/(search|[0-9a-f-]{36})$");

  /** The list of the member's saved routes, which also takes a new one. */
  private static final Pattern SAVED = Pattern.compile("/api/proxy/trade-routes/saved$");

  /** The ships a member can plan with. */
  private static final Pattern SHIPS = Pattern.compile("/api/proxy/trade-routes/choices/ships$");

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

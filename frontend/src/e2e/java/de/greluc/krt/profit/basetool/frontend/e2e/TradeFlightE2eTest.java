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
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Flies a trade route between two seeded terminals, on one device, on two and as the fleet of a
 * mission (REQ-TRADE-134, REQ-TRADE-144, REQ-TRADE-155 to REQ-TRADE-162, REQ-TRADE-164).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class TradeFlightE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final int PHONE_WIDTH = 360;
  private static final int PHONE_HEIGHT = 780;
  private static final int WINDOW_HEIGHT = 800;
  private static final int DESKTOP_WIDTH = 1024;
  private static final int WIDE_WIDTH = 1600;

  /** Scroll distance that carries the head of a mission past its pinned tabs, in CSS pixels. */
  private static final int SCROLL_PAST_HEAD_PX = 900;

  /** Makes the page long enough for a distance and scrolls it. */
  private static final String SCROLL_PAST_THE_HEAD =
      """
      (distance) => {
        const room = document.createElement('div');
        room.style.height = `${distance + window.innerHeight}px`;
        document.querySelector('.tab-panes').append(room);
        window.scrollTo(0, distance);
      }
      """;

  /** A phone, a tablet and two desktops, the last width being the one the tests go on with. */
  private static final int[] WINDOW_WIDTHS = {PHONE_WIDTH, 810, DESKTOP_WIDTH, WIDE_WIDTH};

  /** Phones held sideways with the bars of the browser, as width and height. */
  private static final int[][] LOW_WINDOWS = {{667, 270}, {568, 320}};

  /** Lists the buttons of the foot that leave the window, lie under something or are too small. */
  private static final String HIDDEN_BUTTONS =
      """
      (layer) =>
        [...document.querySelectorAll(`${layer} .flight-foot > button`)]
          .filter((button) => {
            const { left, top, right, bottom, height } = button.getBoundingClientRect();
            const upper = document.elementFromPoint((left + right) / 2, (top + bottom) / 2);
            return top < 0 || bottom > window.innerHeight || height < 44 || !button.contains(upper);
          })
          .map((button) => button.textContent.trim())
      """;

  private static final String LAYER = "[data-testid='flight-layer']";
  private static final String TICK = LAYER + " [data-flight-tick]";
  private static final String NOTICE = LAYER + " [data-flight-notice]";
  private static final String END = LAYER + " [data-flight-end='close']";
  private static final String BAR = "[data-testid='flight-bar']";
  private static final String REACHABLE_AGAIN = "#krt-maintenance-banner[data-state='back']";
  private static final String TICKS = "**/api/proxy/trade-routes/flight/*/loading-jobs/*";

  private static Playwright playwright;
  private static Browser browser;
  private static RoutePlannerSteps planner;

  /** Launches the browser and prepares the route tool. */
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

  /** Flies the whole route and finds it among the ended flights. */
  @Test
  void aMemberFliesARouteToItsEnd() {
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page page = context.newPage();
      try {
        takeOff(page);
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        assertOneColumn(page);
        assertUsableInLowWindows(page, TICK);
        act(page, "adjust").click();
        assertThat(page.locator(LAYER + " #flight-adjust")).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        act(page, "adjusted").click();

        tick(page);
        act(page, "on").click();
        assertThat(act(page, "back")).isVisible();
        assertUsableInLowWindows(page, LAYER + " .flight-step__figures");
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        act(page, "on").click();
        tick(page);
        act(page, "finish").click();

        assertThat(page.locator(END)).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
        page.locator(END).click();
        assertThat(page.locator(BAR)).isHidden();

        E2eSupport.navigate(page, STACK.baseUrl() + "/trade-routes/routes?tab=flights");
        assertThat(page.locator("[data-testid='ended-flight-row']").first()).isVisible();
        PageLayout.assertTidyAt(page, WINDOW_HEIGHT, WINDOW_WIDTHS);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "trade-flight");
        throw failure;
      }
    }
  }

  /** Follows a flight on a phone and a desktop, through a lost answer, and gives it up. */
  @Test
  void aFlightIsTheSameOnTwoDevicesAndALostAnswerIsNamed() {
    try (BrowserContext phone =
            planner.signedIn(
                new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT));
        BrowserContext desktop = planner.signedIn(new Browser.NewContextOptions())) {
      Page flying = phone.newPage();
      Page watching = desktop.newPage();
      try {
        takeOff(flying);
        PageLayout.assertTidy(flying);
        E2eSupport.navigate(watching, STACK.baseUrl() + "/trade-routes/routes");
        assertThat(watching.locator(BAR)).isVisible();
        PageLayout.assertTidyAt(watching, WINDOW_HEIGHT, WINDOW_WIDTHS);
        watching.locator("[data-testid='flight-bar-open']").click();
        assertThat(watching.locator(TICK)).hasCount(1);

        flying.route(TICKS, Route::abort);
        flying.locator(TICK).click();
        assertThat(flying.locator(NOTICE)).isVisible();
        assertThat(flying.locator(TICK)).not().isChecked();
        PageLayout.assertTidy(flying);
        flying.locator(REACHABLE_AGAIN + " button").click();
        assertThat(flying.locator(NOTICE)).isVisible();
        assertUsableInLowWindows(flying, TICK);
        flying.setViewportSize(PHONE_WIDTH, PHONE_HEIGHT);
        flying.unroute(TICKS);

        tick(watching);
        assertThat(flying.locator(TICK)).isChecked();

        abandon(flying);
        PageLayout.assertTidy(flying);
        assertThat(watching.locator(LAYER)).isHidden();
        assertThat(watching.locator(BAR)).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(flying, "trade-flight-phone");
        E2eSupport.dump(watching, "trade-flight-desktop");
        throw failure;
      }
    }
  }

  /** Starts the flight of a mission route, which another tab of the mission shows until it ends. */
  @Test
  void theFlightOfAMissionShowsInItsTab() {
    String name = RoutePlannerSteps.unbrokenName("E2EFlight");
    String operation = new BackendSeeder().createOperation(USERNAME, PASSWORD, name);
    String tab = planner.createMission(name, operation);
    try (BrowserContext context = planner.signedIn(new Browser.NewContextOptions())) {
      Page flying = context.newPage();
      Page watching = context.newPage();
      try {
        planner.findRoute(flying);
        RoutePlannerSteps.save(flying, name);
        E2eSupport.navigate(flying, tab);
        chooseForMission(flying, name);
        flying.locator("[data-testid='mission-route-add-submit']").click();
        assertThat(flying.locator("[data-mission-route]").filter(named(name))).hasCount(1);
        E2eSupport.navigate(watching, tab);
        E2eSupport.awaitRooms(watching, RoutePlannerSteps.missionRoom(watching));
        openPlan(flying, name);
        openPlan(watching, name);

        flying.locator("[data-mission-plan] [data-mission-flight='start']").click();
        assertThat(flying.locator(TICK)).hasCount(1);
        Locator card = watching.locator(".mission-flight");
        assertThat(card).isVisible();
        PageLayout.assertTidyAt(watching, WINDOW_HEIGHT, WINDOW_WIDTHS);

        abandon(flying);
        assertThat(card).isHidden();
        assertThat(watching.locator("[data-mission-flight='details']")).isVisible();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(flying, "mission-flight");
        E2eSupport.dump(watching, "mission-flight-watching");
        throw failure;
      }
    }
  }

  /** Pins the head of a mission right below the page header that holds the bar of a flight. */
  @Test
  void theHeadOfAMissionPinsBelowTheBarOfAFlight() {
    String name = RoutePlannerSteps.unbrokenName("E2EFlight");
    String operation = new BackendSeeder().createOperation(USERNAME, PASSWORD, name);
    String tab = planner.createMission(name, operation);
    try (BrowserContext context =
        planner.signedIn(
            new Browser.NewContextOptions().setViewportSize(PHONE_WIDTH, PHONE_HEIGHT))) {
      Page page = context.newPage();
      try {
        takeOff(page);
        E2eSupport.navigate(page, tab);
        assertThat(page.locator(BAR)).isVisible();
        page.evaluate(SCROLL_PAST_THE_HEAD, SCROLL_PAST_HEAD_PX);
        assertThat(page.locator("#mission-head-mini")).isVisible();
        assertPinnedBelowTheHeader(page, "#mission-head-mini");
        page.setViewportSize(DESKTOP_WIDTH, WINDOW_HEIGHT);
        assertThat(page.locator("#mission-head-mini")).isHidden();
        assertPinnedBelowTheHeader(page, "#mission-head-sticky");

        page.locator("[data-testid='flight-bar-open']").click();
        assertThat(page.locator(TICK)).hasCount(1);
        abandon(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "mission-head-below-flight-bar");
        throw failure;
      }
    }
  }

  /**
   * Fails when the head of a flight and its stop do not start and end at the same place in a window
   * wider than the column of the flight.
   *
   * @param page the page that shows a stop of the flight
   */
  private static void assertOneColumn(Page page) {
    page.setViewportSize(WIDE_WIDTH, WINDOW_HEIGHT);
    page.waitForFunction(
        """
        (layer) => {
          const box = (part) =>
            document.querySelector(`${layer} ${part}`).getBoundingClientRect();
          const head = box('.flight-head__line');
          const stop = box('.flight-step');
          return Math.abs(head.left - stop.left) <= 1 && Math.abs(head.right - stop.right) <= 1;
        }
        """,
        LAYER);
  }

  /**
   * Fails when a button at the foot of the flight cannot be pressed in a low window, or the heading
   * of the step or its last part cannot be scrolled into view.
   *
   * @param page the page that shows a step of the flight, which keeps the last size
   * @param part the selector of the last part
   */
  private static void assertUsableInLowWindows(Page page, String part) {
    for (int[] size : LOW_WINDOWS) {
      page.setViewportSize(size[0], size[1]);
      assertEquals(List.of(), page.evaluate(HIDDEN_BUTTONS, LAYER), "at " + size[0] + " px");
      Locator.ClickOptions reach = new Locator.ClickOptions().setTrial(true);
      page.locator(LAYER + " .flight-step__name").click(reach);
      page.locator(part).last().click(reach);
      PageLayout.assertTidy(page);
    }
  }

  /**
   * Fails when an element does not come to rest at the lower edge of the page header.
   *
   * @param page the scrolled page
   * @param pinned the selector of the element
   */
  private static void assertPinnedBelowTheHeader(Page page, String pinned) {
    page.waitForFunction(
        """
        (selector) => {
          const header = document.querySelector('body > header').getBoundingClientRect();
          const { top } = document.querySelector(selector).getBoundingClientRect();
          return Math.abs(top - header.bottom) <= 1.5;
        }
        """,
        pinned);
  }

  /**
   * Searches a route and starts a flight on it.
   *
   * @param page the page, which then shows the first stop of the flight
   */
  private static void takeOff(Page page) {
    planner.findRoute(page);
    page.locator("[data-route-action='fly']").click();
    assertThat(page.locator(TICK)).hasCount(1);
  }

  private static void tick(Page page) {
    page.locator(TICK).click();
    assertThat(page.locator(".flight-job[aria-busy]")).hasCount(0);
    assertThat(page.locator(TICK)).isChecked();
  }

  private static void abandon(Page page) {
    act(page, "abandon").click();
    page.locator(".krt-confirm-overlay .krt-confirm-ok").click();
    assertThat(page.locator(END)).isVisible();
  }

  private static void openPlan(Page page, String name) {
    page.locator("[data-mission-route]").filter(named(name)).locator("[data-mission-open]").click();
  }

  /** Finds a button of the flight once it no longer rests. */
  private static Locator act(Page page, String name) {
    return page.locator(LAYER + " [data-flight-act='" + name + "']:not([aria-disabled])");
  }
}

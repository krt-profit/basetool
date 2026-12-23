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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Verifies that on a touch device a participant can be dragged from the "Ohne Einheit" pool into a
 * unit by press-and-hold, and that the drag scrolls at and cancels beyond both edges of the band
 * the pinned chrome leaves free (REQ-MISSION-005).
 *
 * <p>Synthetic {@code PointerEvent}s drive the board's own drag logic end to end; the platform's
 * native long-press and scroll behaviour is asserted only indirectly, as computed style and a
 * cancelled event.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class MissionCrewBoardTouchDragE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  /** The unit the held participant is dropped into. */
  private static final String UNIT = "E2E Touch Drag Unit";

  /** The participant's row while they wait in the "Ohne Einheit" pool. */
  private static final String POOL_ROW = "#board-pool .person-row";

  /** The participant's row once they are aboard a unit. */
  private static final String UNIT_ROW = ".board-units .drop-zone .person-row";

  /** How far below the pinned tab dock a held pointer rests, inside the free band's top zone. */
  private static final int BELOW_DOCK_PX = 8;

  /** Units enough that the phone's crew board scrolls the head away and pins the tab dock. */
  private static final int LONG_BOARD_UNITS = 4;

  /** Phone viewport width of REQ-UI-009. */
  private static final int PHONE_WIDTH = 375;

  private static final int PHONE_HEIGHT = 812;

  /**
   * Comfortably past the board's 320 ms hold. Long enough that a slow CI runner still gets the
   * activation timer in, short enough not to pad the suite.
   */
  private static final int HOLD_WAIT_MS = 700;

  /** How long a cancelled drag gets to show any crew request it would wrongly send. */
  private static final int SETTLE_WAIT_MS = 1_000;

  /**
   * Opens an arrow function body that defines {@code visibleBottom()}: the top of the pinned bottom
   * bar when one is fixed and shown, otherwise the viewport height. Callers append the rest of the
   * body and its closing brace.
   */
  private static final String VISIBLE_BOTTOM_JS =
      """
      () => {
        const visibleBottom = () => {
          let bottom = window.innerHeight;
          for (const bar of document.querySelectorAll('.mobile-tabbar, .krt-footer')) {
            if (getComputedStyle(bar).position !== 'fixed') continue;
            const r = bar.getBoundingClientRect();
            if (r.height > 0 && r.top < bottom) bottom = r.top;
          }
          return bottom;
        };
      """;

  /**
   * Releases the touch pointer {@code id} of the row matching {@code sel} on the centre of the
   * unit's drop hint, which must already be in view.
   */
  private static final String DROP_ON_UNIT_HINT_JS =
      """
      ([sel, id]) => {
        const row = document.querySelector(sel);
        const hint = document.querySelector('.board-units .drop-zone .drop-hint');
        const r = hint.getBoundingClientRect();
        const x = r.left + r.width / 2;
        const y = r.top + r.height / 2;
        for (const type of ['pointermove', 'pointerup']) {
          row.dispatchEvent(new PointerEvent(type, {
            bubbles: true, cancelable: true, pointerId: id, pointerType: 'touch',
            isPrimary: true, clientX: x, clientY: y
          }));
        }
      }
      """;

  private static Playwright playwright;
  private static Browser browser;
  private static String missionId;
  private static String longBoardMissionId;

  /**
   * Launches the browser and, for the ephemeral stack, seeds the user's IRIDIUM membership and two
   * missions owned by that squadron, each with the user as its one registered participant (who
   * therefore starts in the "Ohne Einheit" pool): one with a single empty unit to drop them into,
   * one with {@link #LONG_BOARD_UNITS} empty units.
   */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    if (STACK.managesStack()) {
      BackendSeeder seeder = new BackendSeeder();
      seeder.ensureIridiumMembership(USERNAME, PASSWORD);
      String userId = seeder.getUserId(USERNAME, PASSWORD);
      missionId = seedMissionWithPooledUser(seeder, "E2E Touch Drag Mission", userId, 1);
      longBoardMissionId =
          seedMissionWithPooledUser(
              seeder, "E2E Touch Drag Long Mission", userId, LONG_BOARD_UNITS);
    }
  }

  /**
   * Creates a mission with the user as its one registered participant and empty units, the first
   * named {@link #UNIT}.
   *
   * @param seeder the backend seeder
   * @param name the mission's name
   * @param userId the {@code app_user} id of the participant and each unit's responsible person
   * @param units how many units to add
   * @return the new mission's id
   */
  private static String seedMissionWithPooledUser(
      BackendSeeder seeder, String name, String userId, int units) {
    String id = seeder.createMission(USERNAME, PASSWORD, name, true);
    seeder.addRegisteredParticipant(USERNAME, PASSWORD, id, userId);
    for (int n = 1; n <= units; n++) {
      seeder.addUnitWithResponsible(USERNAME, PASSWORD, id, n == 1 ? UNIT : UNIT + " " + n, userId);
    }
    return id;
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
   * Holds the pool row, drags it to the bottom edge just above the phone tab bar so the board
   * scrolls the unit's drop zone out from under the bar, and drops it there; the participant is
   * then aboard that unit and gone from the pool. Releasing the unit row over the tab bar
   * afterwards cancels the drag instead of unassigning it.
   */
  @Test
  void aHeldTouchDragMovesAParticipantIntoAUnit() {
    withCrewBoardOnAPhone(
        missionId,
        page -> {
          assertThat(page.locator(POOL_ROW)).hasCount(1);
          assertThat(page.locator(UNIT_ROW)).hasCount(0);

          pressAndHold(page, POOL_ROW, 1);
          page.evaluate(
              VISIBLE_BOTTOM_JS
                  + """
                    const row = document.querySelector('#board-pool .person-row');
                    const r = row.getBoundingClientRect();
                    row.dispatchEvent(new PointerEvent('pointermove', {
                      bubbles: true, cancelable: true, pointerId: 1, pointerType: 'touch',
                      isPrimary: true, clientX: r.left + r.width / 2, clientY: visibleBottom() - 8
                    }));
                  }
                  """);
          page.waitForFunction(
              VISIBLE_BOTTOM_JS
                  + """
                    const hint = document.querySelector('.board-units .drop-zone .drop-hint');
                    return hint.getBoundingClientRect().bottom <= visibleBottom();
                  }
                  """);
          page.evaluate(DROP_ON_UNIT_HINT_JS, List.of(POOL_ROW, 1));

          assertThat(page.locator(UNIT_ROW)).hasCount(1);
          assertThat(page.locator(POOL_ROW)).hasCount(0);

          List<String> crewDeletes = recordCrewDeletes(page);
          pressAndHold(page, UNIT_ROW, 3);
          page.evaluate(
              VISIBLE_BOTTOM_JS
                  + """
                    const row = document.querySelector('.board-units .drop-zone .person-row');
                    const y = (visibleBottom() + window.innerHeight) / 2;
                    for (const type of ['pointermove', 'pointerup']) {
                      row.dispatchEvent(new PointerEvent(type, {
                        bubbles: true, cancelable: true, pointerId: 3, pointerType: 'touch',
                        isPrimary: true, clientX: window.innerWidth / 2, clientY: y
                      }));
                    }
                  }
                  """);
          page.waitForTimeout(SETTLE_WAIT_MS);

          assertTrue(crewDeletes.isEmpty(), "release over the tab bar unassigned: " + crewDeletes);
          assertThat(page.locator(UNIT_ROW)).hasCount(1);
          assertThat(page.locator(POOL_ROW)).hasCount(0);
        });
  }

  /**
   * Holds a row with the board scrolled to its end and rests the pointer just below the pinned tab
   * dock, where the free band starts: the page scrolls up, although that point lies far below the
   * viewport's own top edge.
   */
  @Test
  void aTouchDragHeldAtTheTopOfTheFreeBandScrollsThePageUp() {
    withCrewBoardOnAPhone(
        longBoardMissionId,
        page -> {
          String anyRow = "#crew-board-results .person-row";
          double end = scrollToEnd(page);
          assertDockPinned(page);

          pressAndHold(page, anyRow, 4);
          double y = dockEdge(page, "bottom") + BELOW_DOCK_PX;
          touchAt(page, anyRow, 4, y, "pointermove");
          page.waitForFunction("end => window.scrollY < end", end);
          touchAt(page, anyRow, 4, y, "pointercancel");
        });
  }

  /**
   * Drops the participant into the unit, scrolls the board to its end and releases the held unit
   * row over the pinned tab dock: the drag is cancelled instead of unassigning the participant.
   */
  @Test
  void aTouchReleaseOverThePinnedTabDockIsCancelled() {
    withCrewBoardOnAPhone(
        longBoardMissionId,
        page -> {
          page.locator(".board-units .drop-zone .drop-hint")
              .first()
              .evaluate("el => el.scrollIntoView({ block: 'center', behavior: 'instant' })");
          pressAndHold(page, POOL_ROW, 5);
          page.evaluate(DROP_ON_UNIT_HINT_JS, List.of(POOL_ROW, 5));
          assertThat(page.locator(UNIT_ROW)).hasCount(1);

          List<String> crewDeletes = recordCrewDeletes(page);
          scrollToEnd(page);
          assertDockPinned(page);
          pressAndHold(page, UNIT_ROW, 6);
          double y = (dockEdge(page, "top") + dockEdge(page, "bottom")) / 2;
          touchAt(page, UNIT_ROW, 6, y, "pointermove", "pointerup");
          page.waitForTimeout(SETTLE_WAIT_MS);

          assertTrue(crewDeletes.isEmpty(), "release over the tab dock unassigned: " + crewDeletes);
          assertThat(page.locator(UNIT_ROW)).hasCount(1);
          assertThat(page.locator(POOL_ROW)).hasCount(0);
        });
  }

  /**
   * Collects the URL of every crew {@code DELETE} the page sends from now on, the request a drag
   * that unassigns a participant makes.
   *
   * @param page the opened crew board
   * @return the live list of crew {@code DELETE} URLs
   */
  private static List<String> recordCrewDeletes(Page page) {
    List<String> crewDeletes = new CopyOnWriteArrayList<>();
    page.onRequest(request -> {
      if ("DELETE".equals(request.method()) && request.url().contains("/crew/")) {
        crewDeletes.add(request.url());
      }
    });
    return crewDeletes;
  }

  /**
   * Scrolls the page to its end at once.
   *
   * @param page the opened crew board
   * @return the vertical scroll offset at the end
   */
  private static double scrollToEnd(Page page) {
    return ((Number)
            page.evaluate(
                """
                () => {
                  window.scrollTo({
                    top: document.scrollingElement.scrollHeight, behavior: 'instant'
                  });
                  return window.scrollY;
                }
                """))
        .doubleValue();
  }

  /**
   * Asserts that the mission's tab dock stands at its sticky offset, so it is pinned over the board
   * rather than scrolling with the page.
   *
   * @param page the opened crew board
   */
  private static void assertDockPinned(Page page) {
    Object pinned =
        page.evaluate(
            """
            () => {
              const dock = document.querySelector('.mission-head-dock');
              const offset = parseFloat(getComputedStyle(dock).top);
              return Math.abs(dock.getBoundingClientRect().top - offset) < 1;
            }
            """);
    assertTrue(Boolean.TRUE.equals(pinned), "the board must scroll far enough to pin the tab dock");
  }

  /**
   * Reads one edge of the mission's tab dock, which the phone class pins below the site header and
   * the strip of the condensed head (REQ-MISSION-033).
   *
   * @param page the opened crew board
   * @param edge {@code "top"} or {@code "bottom"}
   * @return the edge's client y in pixels
   */
  private static double dockEdge(Page page, String edge) {
    return ((Number)
            page.evaluate(
                "edge =>"
                    + " document.querySelector('.mission-head-dock').getBoundingClientRect()[edge]",
                edge))
        .doubleValue();
  }

  /**
   * Dispatches touch pointer events for an armed drag at the viewport's horizontal centre.
   *
   * @param page the opened crew board
   * @param rowSelector the CSS selector of the held row
   * @param pointerId the pointer id the press used
   * @param y the client y of the events
   * @param types the event types, dispatched in order
   */
  private static void touchAt(
      Page page, String rowSelector, int pointerId, double y, String... types) {
    page.evaluate(
        """
        ([sel, id, y, types]) => {
          const row = document.querySelector(sel);
          for (const type of types) {
            row.dispatchEvent(new PointerEvent(type, {
              bubbles: true, cancelable: true, pointerId: id, pointerType: 'touch',
              isPrimary: true, clientX: window.innerWidth / 2, clientY: y
            }));
          }
        }
        """,
        List.of(rowSelector, pointerId, y, List.of(types)));
  }

  /**
   * Presses a touch pointer on the centre of the first row matching the selector and waits past the
   * board's hold delay, so the drag is armed.
   *
   * @param page the opened crew board
   * @param rowSelector the CSS selector of the row to press
   * @param pointerId the pointer id the later move and release events must repeat
   */
  private static void pressAndHold(Page page, String rowSelector, int pointerId) {
    page.evaluate(
        """
        ([sel, id]) => {
          const row = document.querySelector(sel);
          const r = row.getBoundingClientRect();
          row.dispatchEvent(new PointerEvent('pointerdown', {
            bubbles: true, cancelable: true, pointerId: id, pointerType: 'touch',
            isPrimary: true, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2
          }));
        }
        """,
        List.of(rowSelector, pointerId));
    page.waitForTimeout(HOLD_WAIT_MS);
  }

  /**
   * Asserts the two halves of the long-press suppression on a person row: the CSS that keeps the
   * browser's selection UI and callout off it while leaving vertical panning and pinch-zoom with
   * the browser, and the board's own cancellation of the {@code contextmenu} the platform raises on
   * the press the drag starts on.
   */
  @Test
  void aTouchPressOnARowSuppressesTheBrowsersLongPressMenu() {
    withCrewBoardOnAPhone(
        missionId,
        page -> {
          @SuppressWarnings("unchecked")
          Map<String, Object> style =
              (Map<String, Object>)
                  page.evaluate(
                      """
                      () => {
                        const cs = getComputedStyle(document.querySelector('.person-row'));
                        return {
                          touchAction: cs.touchAction,
                          userSelect: cs.userSelect || cs.webkitUserSelect,
                          callout: cs.webkitTouchCallout || 'unsupported'
                        };
                      }
                      """);
          assertTrue(
              String.valueOf(style.get("touchAction")).contains("pan-y"),
              "row touch-action keeps vertical panning, was: " + style.get("touchAction"));
          assertEquals("none", style.get("userSelect"), "row user-select");

          Object prevented =
              page.evaluate(
                  """
                  () => {
                    const row = document.querySelector('.person-row');
                    const r = row.getBoundingClientRect();
                    row.dispatchEvent(new PointerEvent('pointerdown', {
                      bubbles: true, cancelable: true, pointerId: 2, pointerType: 'touch',
                      isPrimary: true, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2
                    }));
                    const menu = new MouseEvent('contextmenu', { bubbles: true, cancelable: true });
                    row.dispatchEvent(menu);
                    row.dispatchEvent(new PointerEvent('pointercancel', {
                      bubbles: true, cancelable: true, pointerId: 2, pointerType: 'touch',
                      isPrimary: true
                    }));
                    return menu.defaultPrevented;
                  }
                  """);
          assertTrue(Boolean.TRUE.equals(prevented), "contextmenu cancelled during a touch press");
        });
  }

  /**
   * Opens a seeded mission's crew tab in a touch-reporting phone-class context and hands the page
   * to the caller.
   *
   * @param id the mission to open
   * @param body the assertions to run against the opened crew board
   */
  private void withCrewBoardOnAPhone(String id, Consumer<Page> body) {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState)
                .setViewportSize(PHONE_WIDTH, PHONE_HEIGHT)
                .setHasTouch(true))) {
      Page page = context.newPage();
      E2eSupport.navigate(page, baseUrl + "/missions/" + id + "?tab=crew");
      page.waitForLoadState();
      body.accept(page);
    }
  }
}

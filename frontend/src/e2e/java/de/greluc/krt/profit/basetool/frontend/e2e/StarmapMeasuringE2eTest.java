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
import static org.awaitility.Awaitility.await;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.ReducedMotion;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Measures over three seeded outposts on the starmap page {@code /starmap}: the distance, the
 * flight time of a chosen ship, taking a point back, and the same with keys alone (REQ-MAP-001,
 * REQ-MAP-004, REQ-MAP-025).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class StarmapMeasuringE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final String SYSTEM = "0e2e0000-0000-4000-8000-000000009100";
  private static final String WEST = "0e2e0000-0000-4000-8000-000000009101";
  private static final String EAST = "0e2e0000-0000-4000-8000-000000009102";
  private static final String NORTH = "0e2e0000-0000-4000-8000-000000009103";
  private static final String SHIP_TYPE = "0e2e0000-0000-4000-8000-000000009120";
  private static final String PLANET = "0e2e0000-0000-4000-8000-000000009105";
  private static final int PHONE_WIDTH = 375;
  private static final int NARROW_PHONE_WIDTH = 320;
  private static final int PHONE_HEIGHT = 812;
  private static final int LOW_PHONE_HEIGHT = 667;
  private static final int LOWEST_PHONE_HEIGHT = 568;
  private static final int SIDEWAYS_WIDTH = 667;
  private static final int SIDEWAYS_HEIGHT = 375;
  private static final int TABLET_WIDTH = 1024;
  private static final int TABLET_HEIGHT = 768;

  private static final Duration FOCUS_SCROLL_TIMEOUT = Duration.ofSeconds(5);

  private static Playwright playwright;
  private static Browser browser;

  /**
   * Launches the browser and seeds the outposts and a ship. An admin's visibility change makes the
   * backend build its geometry with the outposts.
   */
  @BeforeAll
  static void setUp() {
    Assumptions.assumeTrue(STACK.managesStack(), "the outposts are seeded over JDBC");
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, true);
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    seeder.seedSql("/starmap-measuring-e2e-seed.sql");
    seeder.showSeededMapObject(USERNAME, PASSWORD, WEST);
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

  /** Chooses three points, the last by keyboard, then a ship, and takes the last point back. */
  @Test
  void aMemberMeasuresAndTakesAPointBack() {
    onTheMap(page -> {
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      Locator legs = page.locator("#starmap-measure-body .route-leg");
      Locator total = page.locator("#starmap-measure-body .measure__total");

      row(page, WEST).click();
      assertThat(points).hasCount(1);
      row(page, EAST).click();
      assertThat(total).containsText("5 Gm");
      press(row(page, NORTH), "Enter");
      assertThat(points).hasCount(3);
      assertThat(legs.last()).containsText("2 Gm");
      assertThat(total).containsText("7 Gm");

      E2eSupport.selectComboboxByValue(
          page.locator(".krt-combobox:has(#starmap-measure-ship) .krt-combobox__input"),
          "type:" + SHIP_TYPE);
      assertThat(total).containsText(Pattern.compile("7 Gm · \\d+(:\\d\\d min| s)"));
      assertThat(page.locator("#starmap-measure-body")).containsText("E2E Measuring Drive");

      page.locator("[data-measure-do='back']").click();
      assertThat(points).hasCount(2);
      assertThat(total).containsText(Pattern.compile("5 Gm · \\d+(:\\d\\d min| s)"));
    });
  }

  /**
   * Selects a place, opens a tab and filters, then builds a chain of three points, shortens it and
   * ends it, with keys alone and without the drawing (REQ-MAP-008, REQ-MAP-025).
   */
  @Test
  void theKeyboardAndTheListAreEnough() {
    onTheMap(page -> {
      press(row(page, SYSTEM), "Enter");
      press(row(page, WEST), "Enter");
      assertThat(row(page, WEST)).hasAttribute("aria-current", "true");
      Locator shops = page.locator("#starmap-details-tabs [data-details-tab='shops']");
      press(shops, "Enter");
      assertThat(shops).hasAttribute("aria-current", "page");

      press(page.locator("#starmap-filter > [aria-controls]"), "Enter");
      Locator outposts = page.locator("#starmap-filter [data-map-filter='kind:OUTPOST']");
      press(outposts, "Enter");
      assertThat(row(page, EAST)).hasCount(0);
      press(outposts, "Enter");
      assertThat(row(page, EAST)).isVisible();
      press(outposts, "Escape");
      assertThat(outposts).isHidden();

      Locator toggle = page.locator("#starmap-measure-toggle");
      press(toggle, "Enter");
      assertThat(toggle).hasAttribute("aria-pressed", "true");
      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      Locator total = page.locator("#starmap-measure-body .measure__total");
      press(row(page, WEST), "Enter");
      press(row(page, EAST), "Enter");
      assertThat(total).containsText("5 Gm");
      press(row(page, NORTH), "Enter");
      assertThat(points).hasCount(3);
      assertThat(total).containsText("7 Gm");
      press(page.locator("[data-measure-do='back']"), "Enter");
      assertThat(points).hasCount(2);
      assertThat(total).containsText("5 Gm");
      press(page.locator("#starmap-measure-avoid"), "Escape");
      assertThat(page.locator("#starmap-measure")).isHidden();
      assertThat(toggle).hasAttribute("aria-pressed", "false");
      assertThat(toggle).isFocused();
    });
  }

  /**
   * On a phone the half-open sheet shows the first way and the end of the measurement, on a planet
   * too, whose own button scrolls with the points (REQ-MAP-032).
   *
   * @param height the height of the phone in pixels
   */
  @ParameterizedTest
  @ValueSource(ints = {PHONE_HEIGHT, LOW_PHONE_HEIGHT})
  void onAPhoneTheHalfOpenSheetShowsTheFirstWayAndItsEnd(int height) {
    onTheMap(page -> {
      measureOnAPhone(page, PHONE_WIDTH, height);
      assertFirstWayAndEndShow(page, height);

      row(page, PLANET).click();
      assertThat(page.locator("[data-measure-do='body']")).hasCount(1);
      assertFirstWayAndEndShow(page, height);

      Locator field = page.locator(".krt-combobox:has(#starmap-measure-ship) .krt-combobox__input");
      E2eSupport.selectComboboxByValue(field, "type:" + SHIP_TYPE);
      assertThat(page.locator("#starmap-measure-drive")).isVisible();
      BoundingBox ship = field.boundingBox();
      BoundingBox drive = page.locator("#starmap-measure-drive").boundingBox();
      Assertions.assertEquals(ship.width, drive.width, 1, "both fields are equally wide");
    });
  }

  /** A point that takes the focus stands above the buttons, also where they need two rows. */
  @ParameterizedTest
  @ValueSource(ints = {LOW_PHONE_HEIGHT, LOWEST_PHONE_HEIGHT})
  void aFocusedPointIsNotBehindTheButtons(int height) {
    onTheMap(page -> {
      measureOnAPhone(page, NARROW_PHONE_WIDTH, height);
      BoundingBox back = page.locator("[data-measure-do='back']").boundingBox();
      BoundingBox end = page.locator("[data-measure-do='end']").boundingBox();
      Assertions.assertTrue(end.y >= back.y + back.height, "the buttons stand in two rows");

      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      Locator actions = page.locator(".measure__actions--chain");
      points.first().focus();
      for (int index = 1; index < points.count(); index++) {
        Locator focused = points.nth(index);
        page.keyboard().press("Tab");
        assertThat(focused).isFocused();
        await("measurement point " + index + " above the buttons")
            .pollInSameThread()
            .pollDelay(Duration.ZERO)
            .atMost(FOCUS_SCROLL_TIMEOUT)
            .until(() -> {
              BoundingBox point = focused.boundingBox();
              return point.y + point.height <= actions.boundingBox().y;
            });
      }
    });
  }

  /**
   * Measures the planet itself from a small phone in landscape orientation (REQ-MAP-032).
   *
   * @param first whether the planet is the first point
   * @param motion the browser's motion preference
   */
  @ParameterizedTest
  @CsvSource({"true, NO_PREFERENCE", "false, NO_PREFERENCE", "true, REDUCE", "false, REDUCE"})
  void onAPhoneHeldSidewaysAPlanetItselfBecomesAPoint(
      boolean first, @NotNull ReducedMotion motion) {
    onTheMap(page -> {
      page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(motion));
      page.setViewportSize(SIDEWAYS_WIDTH, SIDEWAYS_HEIGHT);
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      if (!first) {
        row(page, WEST).click();
        page.locator("[data-map-control='reset']").click();
      }
      row(page, PLANET).click();
      page.locator("[data-measure-do='body']").click();
      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      assertThat(points).hasCount(first ? 1 : 2);
      if (!first) {
        assertThat(points.first()).hasAttribute("data-measure-of", WEST);
      }
      assertThat(points.last()).hasAttribute("data-measure-of", PLANET);
    });
  }

  /**
   * In a window too low for fixed buttons they scroll with the points: the grip names the total,
   * the map stays in view, and at the top of the sheet the newest point shows (REQ-MAP-032).
   *
   * @param width the width of the window in pixels
   * @param height its height in pixels
   */
  @ParameterizedTest
  @CsvSource({"667, 270", "568, 320", "320, 480"})
  void inALowWindowTheNewestPointShowsAndTheButtonsFollowIt(int width, int height) {
    onTheMap(page -> {
      measureOnAPhone(page, width, height);
      assertThat(page.locator("#starmap-list-grip")).containsText(Pattern.compile("\\d"));
      Assertions.assertTrue(
          page.locator("#starmap .map-page__stage").boundingBox().height > 0, "the map shows");

      Locator sheet = page.locator("#starmap-places");
      sheet.evaluate("places => { places.scrollTop = 0; }");
      BoundingBox places = sheet.boundingBox();
      BoundingBox grip = sheet.locator(".map-page__grip").boundingBox();
      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      BoundingBox newest = points.last().boundingBox();
      Assertions.assertTrue(
          newest.y >= grip.y + grip.height - 1, "the newest point is not cut above");
      Assertions.assertTrue(
          newest.y + newest.height <= places.y + places.height + 1,
          "the newest point is not cut below");

      page.locator("[data-measure-do='back']").click();
      assertThat(points).hasCount(2);
      page.locator("[data-measure-do='end']").click();
      assertThat(page.locator("#starmap-measure")).isHidden();

      E2eSupport.navigate(page, STACK.baseUrl() + "/starmap?object=" + PLANET);
      assertThat(page.locator("#starmap-crumbs [aria-current]"))
          .hasAttribute("data-map-level", PLANET);
      page.locator("#starmap-measure-toggle").click();
      page.locator("[data-measure-do='body']").click();
      assertThat(points).hasCount(1);
      assertThat(points).hasAttribute("data-measure-of", PLANET);
    });
  }

  /** On a tablet the measurement and its buttons end above the fixed footer. */
  @Test
  void theMeasurementEndsAboveTheFooter() {
    onTheMap(page -> {
      page.setViewportSize(TABLET_WIDTH, TABLET_HEIGHT);
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      for (String place : List.of(WEST, EAST, NORTH)) {
        row(page, place).click();
      }
      assertThat(page.locator(".measure__total")).containsText(Pattern.compile("\\d"));
      BoundingBox footer = page.locator(".krt-footer").boundingBox();
      BoundingBox places = page.locator("#starmap-places").boundingBox();
      Assertions.assertTrue(places.y + places.height <= footer.y + 1, "the panel");
      page.locator("[data-measure-do='end']").click();
      assertThat(page.locator("#starmap-measure")).isHidden();
    });
  }

  /**
   * On a tablet the measurement fades where it is cut, and the fade gives way to the open list of
   * ships, which reaches beyond it (REQ-MAP-032).
   */
  @Test
  void theMeasurementFadesWhereItIsCutButNotOverTheOpenShips() {
    onTheMap(page -> {
      page.setViewportSize(TABLET_WIDTH, TABLET_HEIGHT);
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      for (String place : List.of(WEST, EAST, NORTH)) {
        row(page, place).click();
      }

      Locator measurement = page.locator("#starmap-measure");
      assertThat(measurement).hasClass(Pattern.compile("is-clipped-end"));
      assertThat(measurement).hasCSS("mask-image", Pattern.compile("linear-gradient"));

      Locator ship = page.locator(".krt-combobox:has(#starmap-measure-ship) .krt-combobox__input");
      ship.click();
      assertThat(ship).hasAttribute("aria-expanded", "true");
      assertThat(measurement).hasCSS("mask-image", "none");
      ship.press("Escape");
      assertThat(ship).hasAttribute("aria-expanded", "false");

      measurement.evaluate("section => { section.scrollTop = section.scrollHeight; }");
      assertThat(measurement).not().hasClass(Pattern.compile("is-clipped-end"));
      assertThat(measurement).hasClass(Pattern.compile("is-clipped-start"));
    });
  }

  /** The search raises the lowest sheet and keeps its field until a hit became a point. */
  @Test
  void onAPhoneTheSearchKeepsItsFieldWhileMeasuring() {
    onTheMap(page -> {
      page.setViewportSize(PHONE_WIDTH, PHONE_HEIGHT);
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      row(page, WEST).click();
      Locator search = page.locator("#starmap-search");
      assertThat(search).isHidden();

      Locator sheet = page.locator("#starmap-places");
      page.locator("#starmap-places .map-page__grip").focus();
      page.keyboard().press("ArrowDown");
      assertThat(sheet).hasAttribute("data-sheet", "peek");
      search.click();
      page.keyboard().type("E2E Measuring East");
      assertThat(sheet).hasAttribute("data-sheet", "half");
      assertThat(search).isVisible();
      assertThat(search).hasValue("E2E Measuring East");
      assertThat(row(page, WEST)).hasCount(0);

      row(page, EAST).click();
      assertThat(page.locator("#starmap-measure-body [data-measure-point]")).hasCount(2);
      assertThat(search).hasValue("");
      assertThat(search).isHidden();
      assertThat(row(page, WEST)).hasCount(1);
    });
  }

  /**
   * Measures over the three outposts on a phone, whose sheet stays half open.
   *
   * @param page the page with the map
   * @param width the width of the phone in pixels
   * @param height its height in pixels
   */
  private static void measureOnAPhone(Page page, int width, int height) {
    page.setViewportSize(width, height);
    row(page, SYSTEM).click();
    page.locator("#starmap-measure-toggle").click();
    for (String place : List.of(WEST, EAST, NORTH)) {
      row(page, place).click();
    }
    assertThat(page.locator("#starmap-measure-body [data-measure-point]")).hasCount(3);
    assertThat(page.locator(".measure__total")).containsText(Pattern.compile("\\d"));
    assertThat(page.locator("#starmap-places")).hasAttribute("data-sheet", "half");
  }

  /**
   * Asserts that the first two points and the button that ends the measurement are in sight.
   *
   * @param page the page with the measurement
   * @param height the height of the phone in pixels
   */
  private static void assertFirstWayAndEndShow(Page page, int height) {
    Locator points = page.locator("#starmap-measure-body [data-measure-point]");
    BoundingBox section = page.locator("#starmap-measure").boundingBox();
    BoundingBox buttons = page.locator(".measure__actions--chain").boundingBox();
    BoundingBox end = page.locator("[data-measure-do='end']").boundingBox();
    BoundingBox second = points.nth(1).boundingBox();
    Assertions.assertTrue(points.first().boundingBox().y >= section.y, "the first point");
    Assertions.assertTrue(second.y + second.height <= buttons.y, "the second point");
    Assertions.assertTrue(end.y + end.height <= section.y + section.height, "the end button");
    Assertions.assertTrue(end.y + end.height <= height, "the end button on screen");
    BoundingBox list = page.locator("#starmap-list").boundingBox();
    Assertions.assertEquals(section.x, list.x, 1, "the list stands under the points");
  }

  /**
   * Runs a journey on the signed-in member's map and keeps a picture of a failure.
   *
   * @param journey what the member does
   */
  private static void onTheMap(Consumer<Page> journey) {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap");
        journey.accept(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-measuring");
        throw failure;
      }
    }
  }

  /**
   * Presses a key on an element that takes the focus.
   *
   * @param part the element
   * @param key the key
   */
  private static void press(Locator part, String key) {
    part.focus();
    assertThat(part).isFocused();
    part.page().keyboard().press(key);
  }

  /**
   * Finds the row of an object in the list beside the map.
   *
   * @param page the page
   * @param id the object's or the star system's id
   * @return the row
   */
  private static Locator row(Page page, String id) {
    return page.locator("#starmap-list [data-map-id='" + id + "']").first();
  }
}

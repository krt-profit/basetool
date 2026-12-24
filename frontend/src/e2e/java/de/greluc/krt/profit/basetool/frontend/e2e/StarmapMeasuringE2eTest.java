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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.BoundingBox;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Measures over three seeded outposts on the starmap page {@code /starmap}: the distance, the
 * flight time of a chosen ship, taking a point back, and the same with keys alone (REQ-MAP-001,
 * REQ-MAP-004, REQ-MAP-025).
 */
@Tag("e2e")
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
  private static final int PHONE_WIDTH = 375;
  private static final int PHONE_HEIGHT = 812;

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
    Assertions.assertEquals(
        200,
        seeder.putForStatus(
            USERNAME,
            PASSWORD,
            "/api/v1/catalog/admin/starmap/objects/" + WEST + "/visibility",
            "{\"override\":\"VISIBLE\",\"version\":0}"));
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
   * On a phone the half-open sheet shows the first way and the end of the measurement
   * (REQ-MAP-032).
   */
  @Test
  void onAPhoneTheHalfOpenSheetShowsTheFirstWayAndItsEnd() {
    onTheMap(page -> {
      page.setViewportSize(PHONE_WIDTH, PHONE_HEIGHT);
      row(page, SYSTEM).click();
      page.locator("#starmap-measure-toggle").click();
      for (String place : List.of(WEST, EAST, NORTH)) {
        row(page, place).click();
      }
      Locator points = page.locator("#starmap-measure-body [data-measure-point]");
      assertThat(points).hasCount(3);
      assertThat(page.locator("#starmap-places")).hasAttribute("data-sheet", "half");
      BoundingBox sheet = page.locator("#starmap-measure").boundingBox();
      BoundingBox end = page.locator("[data-measure-do='end']").boundingBox();
      BoundingBox second = points.nth(1).boundingBox();
      Assertions.assertTrue(points.first().boundingBox().y >= sheet.y, "the first point");
      Assertions.assertTrue(second.y + second.height <= end.y, "the second point");
      Assertions.assertTrue(end.y + end.height <= sheet.y + sheet.height, "the end button");
      Assertions.assertTrue(end.y + end.height <= PHONE_HEIGHT, "the end button on screen");

      Locator field = page.locator(".krt-combobox:has(#starmap-measure-ship) .krt-combobox__input");
      E2eSupport.selectComboboxByValue(field, "type:" + SHIP_TYPE);
      assertThat(page.locator("#starmap-measure-drive")).isVisible();
      BoundingBox ship = field.boundingBox();
      BoundingBox drive = page.locator("#starmap-measure-drive").boundingBox();
      Assertions.assertEquals(ship.width, drive.width, 1, "both fields are equally wide");
    });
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

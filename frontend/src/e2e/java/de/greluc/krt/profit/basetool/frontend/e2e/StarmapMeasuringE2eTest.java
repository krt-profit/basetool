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
import java.nio.file.Path;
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
 * flight time of a chosen ship and taking a point back (REQ-MAP-001, REQ-MAP-004).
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
        row(page, SYSTEM).click();
        page.locator("#starmap-measure-toggle").click();
        Locator points = page.locator("#starmap-measure-body [data-measure-point]");
        Locator legs = page.locator("#starmap-measure-body .route-leg");
        Locator total = page.locator("#starmap-measure-body .measure__total");

        row(page, WEST).click();
        assertThat(points).hasCount(1);
        row(page, EAST).click();
        assertThat(total).containsText("5 Gm");
        row(page, NORTH).focus();
        page.keyboard().press("Enter");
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
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-measuring");
        throw failure;
      }
    }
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

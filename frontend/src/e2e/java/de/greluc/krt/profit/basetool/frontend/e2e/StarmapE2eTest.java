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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The starmap page {@code /starmap} draws the seeded star system, goes into it and into its planet,
 * selects a place and comes back out by keyboard (REQ-MAP-013, REQ-MAP-025).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class StarmapE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final String SYSTEM = "0e2e0000-0000-4000-8000-000000009000";
  private static final String PLANET = "0e2e0000-0000-4000-8000-000000009002";
  private static final String OUTPOST = "0e2e0000-0000-4000-8000-000000009003";

  /** Asks the browser what the page asks before it offers the view 3D. */
  private static final String HAS_WEBGL2 =
      "() => document.createElement('canvas').getContext('webgl2') !== null";

  /** Keeps what the enforced Content-Security-Policy refuses, Trusted Types included. */
  private static final String RECORD_VIOLATIONS =
      "window.refusedByPolicy = [];"
          + "document.addEventListener('securitypolicyviolation', event =>"
          + " window.refusedByPolicy.push(event.effectiveDirective + ' ' + event.blockedURI));";

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the browser and, for the ephemeral stack, seeds a star system of three objects. */
  @BeforeAll
  static void setUp() {
    Assumptions.assumeTrue(STACK.managesStack(), "the star system is seeded over JDBC");
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, true);
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    seeder.seedSql("/starmap-e2e-seed.sql");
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

  /** Walks from the overview to an outpost with the list and back out with Escape on the map. */
  @Test
  void aMemberGoesToAPlaceAndBackOut() {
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
        Locator level = page.locator("#starmap-crumbs [aria-current]");
        Locator map = page.locator("#starmap-canvas");

        row(page, SYSTEM).click();
        assertThat(level).containsText("E2E Starmap System");
        assertThat(map.locator("[data-map-scene] *").first()).isAttached();

        row(page, PLANET).click();
        assertThat(level).containsText("E2E Starmap Planet");

        row(page, OUTPOST).click();
        assertThat(row(page, OUTPOST)).hasAttribute("aria-current", "true");
        assertThat(page.locator("#starmap-voice")).containsText("E2E Starmap Outpost");

        map.focus();
        page.keyboard().press("Escape");
        assertThat(page.locator("#starmap-list [aria-current]")).hasCount(0);
        assertThat(level).containsText("E2E Starmap Planet");
        page.keyboard().press("Escape");
        assertThat(level).containsText("E2E Starmap System");
        page.keyboard().press("Escape");
        assertThat(row(page, SYSTEM)).isVisible();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap");
        throw failure;
      }
    }
  }

  /**
   * Requests three.js only once the member chooses 3D, and keeps the level in the new view. A
   * browser without WebGL 2 is not offered the view. The page's policy refuses nothing on the way.
   */
  @Test
  void theGlobeIsLoadedOnDemandAndKeepsTheLevel() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      page.addInitScript(RECORD_VIOLATIONS);
      List<String> library = new CopyOnWriteArrayList<>();
      page.onRequest(request -> {
        if (request.url().contains("/js/vendor/")) {
          library.add(request.url());
        }
      });
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap");
        row(page, SYSTEM).click();
        row(page, PLANET).click();
        assertThat(page.locator("#starmap-crumbs [aria-current]"))
            .containsText("E2E Starmap Planet");
        Assertions.assertEquals(List.of(), library);

        page.locator("#starmap-menu [aria-controls]").click();
        assertThat(page.locator("[data-map-view='top']")).isVisible();
        Locator globe = page.locator("[data-map-view='globe']");
        if (!Boolean.TRUE.equals(page.evaluate(HAS_WEBGL2))) {
          assertThat(globe).hasCount(0);
          return;
        }
        globe.click();
        assertThat(globe).hasAttribute("aria-pressed", "true");
        assertThat(page.locator("#starmap-globe")).isVisible();
        assertThat(page.locator("#starmap-crumbs [aria-current]"))
            .containsText("E2E Starmap Planet");
        Assertions.assertTrue(
            library.stream().allMatch(url -> url.matches(".*/three(-core)?-[0-9a-f]{32}\\.js")),
            () -> "unhashed: " + library);
        Assertions.assertEquals(2, library.size());
        Assertions.assertEquals(List.of(), page.evaluate("() => window.refusedByPolicy"));
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-globe");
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

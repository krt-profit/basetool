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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The starmap page {@code /starmap} draws the seeded star system, goes into it and into its planet,
 * selects a place and comes back out by keyboard (REQ-MAP-013, REQ-MAP-025). Its filter takes a
 * commodity and lets it go again, and hands it on in the address (REQ-MAP-023, REQ-MAP-033).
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

  /** The seeded commodity, which only the outpost trades. */
  private static final String WARE = "E2E Starmap Ware";

  /** Five filters, whose chips are wider together than a phone. */
  private static final String EQUIPMENT = "REFINERY,HOSPITAL,REFUEL,REPAIR,FREIGHT_ELEVATOR";

  /** Marks a row whose right edge hides a part of it. */
  private static final Pattern CLIPPED_END = Pattern.compile("is-clipped-end");

  /** Tells whether nothing covers the whole width of a button at half its height. */
  private static final String TAKES_A_TAP =
      "button => { const box = button.getBoundingClientRect();"
          + " return [box.left + 1, (box.left + box.right) / 2, box.right - 1].every(x =>"
          + " button.contains(document.elementFromPoint(x, (box.top + box.bottom) / 2))); }";

  /** Asks the browser what the page asks before it offers the view 3D. */
  private static final String HAS_WEBGL2 =
      "() => document.createElement('canvas').getContext('webgl2') !== null";

  /** Keeps what the enforced Content-Security-Policy refuses, Trusted Types included. */
  private static final String RECORD_VIOLATIONS =
      "window.refusedByPolicy = [];"
          + "document.addEventListener('securitypolicyviolation', event =>"
          + " window.refusedByPolicy.push(event.effectiveDirective + ' ' + event.blockedURI));";

  /** Fills the tiles of the filter with their widest state and names those that do not hold it. */
  private static final String OVERFULL_TILES =
      "() => [...document.querySelectorAll('#starmap-filter-panel .count-tile')].filter(tile => {"
          + " tile.setAttribute('aria-pressed', 'true');"
          + " const count = tile.querySelector('.count-tile__count');"
          + " count.textContent = '888';"
          + " const inner = tile.getBoundingClientRect().right"
          + " - parseFloat(getComputedStyle(tile).paddingRight);"
          + " return tile.scrollWidth > tile.clientWidth"
          + " || count.getBoundingClientRect().right > inner + 0.5;"
          + "}).map(tile => tile.textContent)";

  /** Waits until the page knows the heights of its header and its footer. */
  private static final String CHROME_IS_MEASURED =
      "() => ['--krt-header-height', '--krt-footer-height'].every(name =>"
          + " getComputedStyle(document.documentElement).getPropertyValue(name).trim() !== '')";

  /**
   * Measures how much of the map lies below the window or under the footer or the tab bar,
   * whichever is fixed to the bottom.
   */
  private static final String COVERED =
      "() => {"
          + " const bar = ['.krt-footer', '.mobile-tabbar'].map(it => document.querySelector(it))"
          + " .find(it => it && getComputedStyle(it).display !== 'none'"
          + " && getComputedStyle(it).position === 'fixed');"
          + " return document.querySelector('.map-page').getBoundingClientRect().bottom"
          + " - (bar ? bar.getBoundingClientRect().top : window.innerHeight);"
          + "}";

  /** Scrolls to the end of the page. */
  private static final String TO_THE_END =
      "() => window.scrollTo(0, document.documentElement.scrollHeight)";

  /** Measures how far the page scrolls. */
  private static final String SCROLL_RANGE =
      "() => document.documentElement.scrollHeight - document.documentElement.clientHeight";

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
    seeder.showSeededMapObject(USERNAME, PASSWORD, OUTPOST);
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
   * Filters by a commodity in the panel and lets it go again by emptying the field and by its row
   * for none, passes the filter on in a link, and reads the best price and the folded shops in the
   * details.
   */
  @Test
  void aCommodityFiltersTheMapUntilItsFieldIsEmpty() {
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
        assertThat(row(page, SYSTEM)).isVisible();
        page.locator("#starmap-filter > [aria-controls]").click();
        Locator panel = page.locator("#starmap-filter-panel");
        Locator field = panel.locator(".krt-combobox__input");
        Locator chip = chip(page);

        field.fill(WARE);
        assertThat(option(panel)).isVisible();
        page.keyboard().press("Escape");
        assertThat(option(panel)).isHidden();
        assertThat(panel).isVisible();

        choose(panel);
        assertThat(chip).isVisible();
        assertThat(row(page, OUTPOST)).isVisible();
        String link = page.url();
        field.fill("");
        assertThat(chip).hasCount(0);

        choose(panel);
        assertThat(chip).isVisible();
        field.fill("nothing");
        assertThat(option(panel)).hasCount(0);
        field.click();
        field.click();
        panel.locator(".krt-combobox__option--clear").click();
        assertThat(chip).hasCount(0);
        assertThat(field).hasValue("");
        panel.locator("[data-map-filter-done]").click();
        assertThat(panel).isHidden();

        row(page, SYSTEM).click();
        row(page, SYSTEM).click();
        Locator goods = page.locator("#starmap-area-goods");
        Locator details = page.locator("#starmap-details-body");
        choose(goods);
        assertThat(details.locator("[data-map-id='" + OUTPOST + "']").first())
            .containsText(Pattern.compile("4[.,]321"));
        goods.locator(".krt-combobox__input").fill("");
        assertThat(details.locator("[data-map-id]")).hasCount(0);
        assertThat(chip).hasCount(0);

        row(page, PLANET).click();
        row(page, OUTPOST).click();
        page.locator("[data-details-tab='shops']").click();
        assertThat(details.locator(".place-list > li")).hasCount(1);
        assertThat(details).containsText("2\u00d7");

        E2eSupport.navigate(page, link);
        assertThat(chip).containsText(WARE);
        assertThat(row(page, OUTPOST)).isVisible();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-filter");
        throw failure;
      }
    }
  }

  /**
   * On a phone the filter chips are one row that scrolls sideways. At its end the last chip's
   * button and the reset can be tapped beside the buttons of the map (REQ-MAP-012).
   *
   * @param width the width of the phone in pixels, held upright or sideways
   * @param height its height in pixels
   */
  @ParameterizedTest
  @CsvSource({"375, 812", "812, 375"})
  void onAPhoneTheFilterChipsAreOneRowWhoseEndCanBeTapped(int width, int height) {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setViewportSize(width, height)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap?equipment=" + EQUIPMENT);
        Locator chips = page.locator("#starmap-chips");
        Locator removes = chips.locator(".filter-chip__remove");
        Locator reset = chips.locator(".filter-chips__reset");
        assertThat(removes).hasCount(5);
        assertThat(page.locator("#starmap-places")).hasAttribute("data-sheet", "half");
        Assertions.assertEquals(
            1, removes.all().stream().map(chip -> chip.boundingBox().y).distinct().count());
        assertThat(chips).hasClass(CLIPPED_END);

        chips.evaluate("row => row.scrollTo(row.scrollWidth, 0)");
        assertThat(chips).not().hasClass(CLIPPED_END);
        Assertions.assertEquals(true, reset.evaluate(TAKES_A_TAP), "the reset");
        Assertions.assertEquals(true, removes.last().evaluate(TAKES_A_TAP), "the last chip");

        page.mouse().click(middleX(removes.last()), middleY(removes.last()));
        assertThat(removes).hasCount(4);
        chips.evaluate("row => row.scrollTo(row.scrollWidth, 0)");
        page.mouse().click(middleX(reset), middleY(reset));
        assertThat(removes).hasCount(0);
        assertThat(chips).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-chips");
        throw failure;
      }
    }
  }

  /** A lone filter chip shows its whole text beside its button on a phone (REQ-MAP-012). */
  @Test
  void onAPhoneALoneFilterChipShowsItsWholeText() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setViewportSize(375, 812)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap?equipment=FREIGHT_ELEVATOR");
        Locator text = page.locator("#starmap-chips .filter-chip__text");
        assertThat(text).hasCount(1);
        Assertions.assertEquals(
            true, text.evaluate("text => text.scrollWidth <= text.clientWidth"), "uncut");
        Assertions.assertEquals(
            middleY(text), middleY(page.locator("#starmap-chips .filter-chip__remove")), 1);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-lone-chip");
        throw failure;
      }
    }
  }

  /** Every tile of the filter holds its name beside a number of three digits in both languages. */
  @ParameterizedTest
  @CsvSource({"de, 1280, 800", "de, 375, 812", "en, 1280, 800", "en, 375, 812"})
  void theTilesOfTheFilterHoldTheirNames(String language, int width, int height) {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setViewportSize(width, height)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap?lang=" + language);
        assertThat(page.locator("html")).hasAttribute("lang", language);
        assertThat(row(page, SYSTEM)).isAttached();
        page.locator("#starmap-filter > [aria-controls]").click();
        assertThat(page.locator("[data-map-kinds] .count-tile")).hasCount(9);
        Assertions.assertEquals(List.of(), page.evaluate(OVERFULL_TILES));
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-tiles");
        throw failure;
      }
    }
  }

  /**
   * The map ends above the pinned footer, the tab bar or the lower edge of the window. The page
   * scrolls only to the footer of a low window, or where the window is too low for the least height
   * of the map; there the end of the page shows the end of the map.
   */
  @ParameterizedTest
  @CsvSource({
    "375, 812, true, false",
    "1280, 800, true, false",
    "375, 360, true, false",
    "375, 300, false, true",
    "844, 390, true, true",
    "1280, 420, true, true"
  })
  void theMapFillsTheWindowAboveItsLowerBar(int width, int height, boolean fits, boolean scrolls) {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setViewportSize(width, height)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/starmap");
        assertThat(row(page, SYSTEM)).isAttached();
        page.waitForFunction(CHROME_IS_MEASURED);
        double atFirst = ((Number) page.evaluate(COVERED)).doubleValue();
        Assertions.assertEquals(
            fits, atFirst <= 1, () -> atFirst + "px of the map do not show on the first screen");
        page.evaluate(TO_THE_END);
        double covered = ((Number) page.evaluate(COVERED)).doubleValue();
        Assertions.assertTrue(covered <= 1, () -> "the bar covers " + covered + "px of the map");
        int range = ((Number) page.evaluate(SCROLL_RANGE)).intValue();
        Assertions.assertEquals(scrolls, range > 0, () -> "the page scrolls by " + range + "px");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "starmap-footer");
        throw failure;
      }
    }
  }

  /**
   * Searches the seeded commodity in a field and chooses it.
   *
   * @param part the part of the page with the field
   */
  private static void choose(Locator part) {
    part.locator(".krt-combobox__input").fill(WARE);
    option(part).click();
  }

  /**
   * Finds the option of the seeded commodity in the open list of a field.
   *
   * @param part the part of the page with the field
   * @return the option
   */
  private static Locator option(Locator part) {
    return part.locator(".krt-combobox__option", new Locator.LocatorOptions().setHasText(WARE));
  }

  /**
   * Finds the chip of the filter by a commodity.
   *
   * @param page the page
   * @return the chip
   */
  private static Locator chip(Page page) {
    return page.locator(
        "#starmap-chips .filter-chip",
        new Page.LocatorOptions().setHas(page.locator("[data-map-filter='good']")));
  }

  /**
   * Measures where a part of the page has its middle.
   *
   * @param part the part
   * @return the distance from the left in pixels
   */
  private static double middleX(Locator part) {
    BoundingBox box = part.boundingBox();
    return box.x + box.width / 2;
  }

  /**
   * Measures where a part of the page has its middle.
   *
   * @param part the part
   * @return the distance from the top in pixels
   */
  private static double middleY(Locator part) {
    BoundingBox box = part.boundingBox();
    return box.y + box.height / 2;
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

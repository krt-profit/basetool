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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A member opens the loadout page of a ship, takes the default loadout over, names, copies, marks
 * and deletes loadouts, each in place, and a second page follows (REQ-LOADOUT-027,
 * REQ-LOADOUT-048).
 */
@Tag("e2e")
@Tag("browser-sensitive")
@EnabledIf("seedsTheStack")
class ShipLoadoutsE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");
  private static final int PHONE_HEIGHT = 812;
  private static final int TWO_LINES = 72;
  private static final int LONGEST_NAME = 60;
  private static final int LOADOUTS_BEYOND_THE_SCREEN = 5;
  private static final Duration SETTLED = Duration.ofSeconds(5);

  /**
   * Tells why the current tab is not in view or a scroll cue of its strip is wrong, empty when all
   * is well. A tab wider than the strip only has to show its beginning.
   */
  private static final String TAB_STRIP_FAULT =
      """
      strip => {
        const tab = strip.querySelector('[aria-current="page"]').getBoundingClientRect();
        const box = strip.getBoundingClientRect();
        const max = strip.scrollWidth - strip.clientWidth;
        const wanted = [max > 1 && strip.scrollLeft > 1, max > 1 && strip.scrollLeft < max - 1];
        const shown = ['start', 'end'].map(it => strip.classList.contains('is-clipped-' + it));
        const ends = tab.width > box.width || tab.right <= box.right + 1;
        if (tab.left < box.left - 1 || tab.left > box.right || !ends) {
          return `tab ${tab.left} to ${tab.right} in ${box.left} to ${box.right}`;
        }
        return wanted.join() === shown.join() ? '' : `cues ${shown} instead of ${wanted}`;
      }\
      """;

  private static final int DESKTOP_WIDTH = 1280;
  private static final int DESKTOP_HEIGHT = 800;
  private static final Pattern CHOSEN = Pattern.compile(".*/loadouts\\?loadout=[0-9a-f-]{36}$");

  private static Playwright playwright;
  private static Browser browser;
  private static BackendSeeder seeder;

  /**
   * Tells whether the run may seed over JDBC.
   *
   * @return whether the test manages the stack
   */
  static boolean seedsTheStack() {
    return STACK.managesStack();
  }

  /** Launches the browser and makes the user a member. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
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

  @Test
  void loadoutsAreCreatedNamedCopiedMarkedAndDeletedInPlace_andASecondPageFollows() {
    String name = "E2E Loadout Ship " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        Page other = context.newPage();
        open(other, shipId);
        other.getByTestId("loadout-tab-default").click();
        assertThat(other.getByTestId("loadout-shown")).isFocused();
        open(page, shipId);
        page.evaluate("window.__krtNoReload = true;");
        assertThat(page.getByTestId("loadout-tab-default")).hasAttribute("aria-current", "page");
        assertThat(page.getByTestId("loadout-band").first()).containsText(name + " Repeater");
        assertThat(page.getByTestId("loadout-run")).containsText("1–3");

        page.getByTestId("loadout-create").click();
        saveName(page, "Eskorte");
        assertThat(tab(page, "Eskorte")).hasAttribute("aria-current", "page");
        assertThat(page).hasURL(CHOSEN);
        assertThat(tab(other, "Eskorte")).isVisible();

        openMore(page, "loadout-label-open");
        assertThat(page.getByTestId("loadout-name")).hasValue("Eskorte");
        page.getByTestId("loadout-erkul-url").fill("https://www.erkul.games/loadout/abc");
        saveName(page, "Geleitschutz");
        assertThat(tab(page, "Geleitschutz")).isVisible();
        assertThat(page.getByTestId("loadout-erkul-link")).isVisible();

        page.getByTestId("loadout-activate").click();
        assertThat(tab(page, "Geleitschutz")).containsText("Aktiv");
        assertThat(page.getByTestId("loadout-activate")).hasCount(0);

        openMore(page, "loadout-copy-open");
        assertThat(page.getByTestId("loadout-erkul-url")).isHidden();
        assertThat(page.getByTestId("loadout-name")).hasValue("");
        saveName(page, "Kopie");
        assertThat(tab(page, "Kopie")).hasAttribute("aria-current", "page");
        E2eSupport.capture(page, "ship-loadouts-desktop");

        tab(page, "Geleitschutz").click();
        assertThat(tab(page, "Geleitschutz")).hasAttribute("aria-current", "page");
        openMore(page, "loadout-delete-open");
        assertThat(page.getByTestId("loadout-delete-active")).isVisible();
        page.getByTestId("loadout-delete-submit").click();
        assertThat(tab(page, "Geleitschutz")).hasCount(0);
        assertThat(page.getByTestId("loadout-tab-default")).hasAttribute("aria-current", "page");
        assertThat(tab(other, "Geleitschutz")).hasCount(0);
        assertThat(tab(other, "Kopie")).isVisible();

        assertEquals(
            Boolean.TRUE,
            page.evaluate("window.__krtNoReload === true"),
            "the loadout page must not reload");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts");
        throw failure;
      }
    }
  }

  @Test
  void aNameThatAnotherPageChangedMeanwhile_isShown_andTheTypedOneCanStillBeSaved() {
    String name = "E2E Loadout Stale " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        page.getByTestId("loadout-create").click();
        saveName(page, "Eskorte");
        assertThat(tab(page, "Eskorte")).hasAttribute("aria-current", "page");
        Page other = context.newPage();
        E2eSupport.navigate(other, page.url());
        openMore(page, "loadout-label-open");
        openMore(other, "loadout-label-open");
        saveName(other, "Geleitschutz");

        page.getByTestId("loadout-name").fill("Rennen");
        page.getByTestId("loadout-label-submit").click();
        assertThat(page.getByTestId("loadout-stored-label")).containsText("Geleitschutz");
        assertThat(page.getByTestId("loadout-name")).hasValue("Rennen");
        assertThat(tab(page, "Geleitschutz")).isVisible();
        assertThat(page.locator("#krt-livesync-pill")).hasCount(0);

        page.getByTestId("loadout-label-submit").click();
        assertThat(page.getByTestId("loadout-label-form")).isHidden();
        assertThat(tab(page, "Rennen")).isVisible();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-stale-name");
        throw failure;
      }
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {360, 375})
  void onAPhone_aRunOpensByKeyboard_andNothingIsWiderThanTheScreen(int width) {
    String name = "E2E Loadout Phone " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(width, PHONE_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        assertTrue(
            page.getByTestId("loadout-tab-default").boundingBox().height <= TWO_LINES,
            "the name in the switcher is not broken letter by letter");
        assertTrue(
            page.getByTestId("loadout-create").boundingBox().y
                >= page.getByTestId("loadout-tabs").boundingBox().y
                    + page.getByTestId("loadout-tabs").boundingBox().height,
            "the action does not cover the switcher");
        for (int number = 1; number <= LOADOUTS_BEYOND_THE_SCREEN; number++) {
          create(page, "Eskorte " + number);
          assertCurrentTabInView(page);
        }
        assertTrue(
            tab(page, "Eskorte " + LOADOUTS_BEYOND_THE_SCREEN)
                .evaluate("tab => tab.offsetLeft > tab.parentElement.clientWidth")
                .equals(Boolean.TRUE),
            "the last tab lies outside an unscrolled strip");
        create(page, "W".repeat(LONGEST_NAME));
        assertCurrentTabInView(page);
        Locator run = page.getByTestId("loadout-run");
        run.locator("summary").focus();
        page.keyboard().press("Enter");
        assertThat(run.getByTestId("loadout-row").last()).isVisible();
        assertEquals(
            Boolean.TRUE,
            page.evaluate(
                "document.documentElement.scrollWidth <= document.documentElement.clientWidth"),
            "the page does not scroll sideways");
        E2eSupport.capture(page, "ship-loadouts-phone-" + width);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-phone");
        throw failure;
      }
    }
  }

  private static BrowserContext context(int width, int height) {
    Path storageState =
        E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
    return browser.newContext(
        new Browser.NewContextOptions()
            .setIgnoreHTTPSErrors(true)
            .setViewportSize(width, height)
            .setStorageStatePath(storageState));
  }

  private static void open(Page page, String shipId) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/hangar/ships/" + shipId + "/loadouts");
    assertThat(page.getByTestId("loadout-tabs")).isVisible();
  }

  private static Locator tab(Page page, String name) {
    return page.getByTestId("loadout-tab").filter(new Locator.FilterOptions().setHasText(name));
  }

  private static void create(Page page, String name) {
    page.getByTestId("loadout-tab-default").click();
    page.getByTestId("loadout-create").click();
    saveName(page, name);
    assertThat(tab(page, name)).hasAttribute("aria-current", "page");
  }

  private static void assertCurrentTabInView(Page page) {
    await()
        .atMost(SETTLED)
        .untilAsserted(
            () -> assertEquals("", page.getByTestId("loadout-tabs").evaluate(TAB_STRIP_FAULT)));
  }

  private static void openMore(Page page, String item) {
    page.getByTestId("loadout-editor").getByTestId("overflow-menu-toggle").click();
    page.getByTestId(item).click();
  }

  private static void saveName(Page page, String name) {
    page.getByTestId("loadout-name").fill(name);
    page.getByTestId("loadout-label-submit").click();
    assertThat(page.getByTestId("loadout-label-form")).isHidden();
  }
}

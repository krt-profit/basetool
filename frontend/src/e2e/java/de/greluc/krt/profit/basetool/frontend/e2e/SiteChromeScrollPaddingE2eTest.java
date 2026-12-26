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

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ReducedMotion;
import java.nio.file.Path;
import java.util.UUID;
import org.assertj.core.data.Offset;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Verifies that what an ordinary page brings into view lands clear of the site header, of the
 * pinned footer or the phone's tab bar and of a sticky save bar (REQ-UI-041): a control scrolled
 * into view or focused, and the section an in-page link jumps to.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class SiteChromeScrollPaddingE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  /**
   * The profile control the checks bring into view: a checkbox, which every engine reveals on focus
   * by its border box. WebKit reveals a focused text field by its inner text box instead.
   */
  private static final String PROFILE_CONTROL = "#shareBlueprintsGlobally";

  /** The profile field whose edit shows the save bar. */
  private static final String PROFILE_DESCRIPTION = "#description";

  /** The test id of the profile's sticky save bar, shown while a section has unsaved edits. */
  private static final String PROFILE_SAVE_BAR = "profile-save-bar";

  /**
   * How far a jump target's top lies from where it should land: the header's lower edge plus the
   * target's own scroll margin. Positive means below that line.
   */
  private static final String LANDING_OFFSET =
      """
      target => target.getBoundingClientRect().top
          - document.querySelector('body > header').getBoundingClientRect().bottom
          - parseFloat(getComputedStyle(target).scrollMarginTop)
      """;

  /** The rounding the published header height and a fractional scroll position allow, in px. */
  private static final Offset<Double> LANDING_TOLERANCE = Offset.offset(2.0);

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the browser and, for the ephemeral stack, ensures the test user's row exists. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    if (STACK.managesStack()) {
      new BackendSeeder().ensureIridiumMembership(USERNAME, PASSWORD);
    }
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
   * Scrolls a profile control into view with each alignment and focuses it from both ends of the
   * page; each time both of its edges must be its own, not the header's, the footer's or the tab
   * bar's.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param touch whether the context reports a touch screen
   */
  @ParameterizedTest(name = "{0}x{1}")
  @CsvSource({"1280, 720, false", "375, 812, true", "844, 390, true"})
  void aControlBroughtIntoViewIsClearOfTheSiteChrome(int width, int height, boolean touch) {
    try (BrowserContext context = newContext(width, height, touch)) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/profile");
        page.waitForLoadState();
        assertThat(ScrollClearance.coveredAfterEachMove(page, page.locator(PROFILE_CONTROL)))
            .as("covered at %dx%d", width, height)
            .isEmpty();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "site-chrome-control-" + width + "x" + height);
        throw failure;
      }
    }
  }

  /**
   * Edits the profile so its sticky save bar shows, then brings the same control into view as
   * above; neither of its edges may belong to the save bar either.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param touch whether the context reports a touch screen
   */
  @ParameterizedTest(name = "{0}x{1}")
  @CsvSource({"1280, 720, false", "375, 812, true", "844, 390, true"})
  void aControlBroughtIntoViewIsClearOfTheStickySaveBar(int width, int height, boolean touch) {
    try (BrowserContext context = newContext(width, height, touch)) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/profile");
        page.waitForLoadState();
        page.locator(PROFILE_DESCRIPTION).fill("Scroll padding " + UUID.randomUUID());
        page.getByTestId(PROFILE_SAVE_BAR).waitFor();
        assertThat(ScrollClearance.coveredAfterEachMove(page, page.locator(PROFILE_CONTROL)))
            .as("covered at %dx%d with the save bar showing", width, height)
            .isEmpty();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "site-chrome-save-bar-" + width + "x" + height);
        throw failure;
      }
    }
  }

  /**
   * Follows an in-page link on the profile and on the privacy page; the target must land right
   * below the header, at its own scroll margin, and not that far again below it.
   *
   * @param path the page's path
   * @param anchor the id of the section the link jumps to
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param touch whether the context reports a touch screen
   */
  @ParameterizedTest(name = "{0}#{1} at {2}x{3}")
  @CsvSource({
    "/profile, profile-section-payout, 1280, 720, false",
    "/profile, profile-section-payout, 375, 812, true",
    "/privacy, privacy-10, 1280, 720, false",
    "/privacy, privacy-10, 375, 812, true"
  })
  void anInPageLinkLandsItsTargetRightBelowTheHeader(
      String path, String anchor, int width, int height, boolean touch) {
    try (BrowserContext context = newContext(width, height, touch)) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + path);
        page.waitForLoadState();
        page.locator("main a[href='#" + anchor + "']").click();
        page.waitForURL("**#" + anchor);
        ScrollClearance.awaitRendering(page);
        double offset =
            ((Number) page.locator("#" + anchor).evaluate(LANDING_OFFSET)).doubleValue();
        assertThat(offset)
            .as("landing offset of #%s at %dx%d", anchor, width, height)
            .isCloseTo(0.0, LANDING_TOLERANCE);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "site-chrome-link-" + anchor + "-" + width + "x" + height);
        throw failure;
      }
    }
  }

  /**
   * Opens a signed-in context with the given viewport and reduced motion, so every scroll is
   * instant.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param touch whether the context reports a touch screen
   * @return the new context; the caller closes it
   */
  private static @NotNull BrowserContext newContext(int width, int height, boolean touch) {
    Path auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
    return browser.newContext(
        new Browser.NewContextOptions()
            .setIgnoreHTTPSErrors(true)
            .setStorageStatePath(auth)
            .setViewportSize(width, height)
            .setHasTouch(touch)
            .setReducedMotion(ReducedMotion.REDUCE));
  }
}

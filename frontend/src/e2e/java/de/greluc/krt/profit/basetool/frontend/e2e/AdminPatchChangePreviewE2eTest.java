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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The admin patch-change form previews in place (REQ-PATCH-016): the tiles and the wipe groups'
 * counts load with the page and refresh when the kind changes. The test never triggers, because a
 * trigger would wipe the shared stack.
 */
@Tag("e2e")
class AdminPatchChangePreviewE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  /** How long the preview may take to answer, in milliseconds. */
  private static final double PREVIEW_TIMEOUT_MS = 15_000;

  /** The text of a count cell once the preview has counted it: a formatted whole number. */
  private static final Pattern COUNTED = Pattern.compile("^\\d[\\d.,\\s]*$");

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the browser and makes sure the admin's backend account exists. */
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
   * Opens the form, waits for the first preview, switches the kind and waits for the refreshed one,
   * without a reload and without an error.
   */
  @Test
  void theFormPreviewsInPlaceAndRefreshesWhenTheKindChanges() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/admin/settings/patch-change");
        page.waitForLoadState();
        page.evaluate("() => { window.__krtNoReload = true; }");

        Locator tiles = page.locator("#pc-preview-counts");
        Locator firstGroupRows = page.locator("[data-pc-group] [data-pc-group-rows]").first();
        assertPreviewShown(page, tiles, firstGroupRows);

        String otherValue =
            page.locator("[data-testid='pc-kind'] input[name='kind']:not(:checked)")
                .first()
                .getAttribute("value");
        Locator otherKind =
            page.locator("[data-testid='pc-kind'] input[name='kind'][value='" + otherValue + "']");
        page.waitForResponse(
            response ->
                response.url().endsWith("/admin/settings/patch-change/preview")
                    && "POST".equals(response.request().method()),
            () -> E2eSupport.chooseSegment(otherKind));

        assertPreviewShown(page, tiles, firstGroupRows);
        assertThat(page.locator("[data-testid='pc-kind'] input[name='kind']:checked")).hasCount(1);
        assertThat(page.locator("#pc-trigger")).isDisabled();
        assertEquals(
            Boolean.TRUE,
            page.evaluate("() => window.__krtNoReload === true"),
            "the preview must refresh in place — no page reload");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "admin-patch-change-preview");
        throw failure;
      }
    }
  }

  /**
   * Asserts that the preview answered: its tiles are no longer busy, no refusal shows and the first
   * wipe group's count is a number.
   *
   * @param page the patch-change page
   * @param tiles the preview's tile container
   * @param firstGroupRows the row count cell of the first wipe group
   */
  private static void assertPreviewShown(Page page, Locator tiles, Locator firstGroupRows) {
    assertThat(tiles)
        .not()
        .hasAttribute(
            "aria-busy",
            "true",
            new LocatorAssertions.HasAttributeOptions().setTimeout(PREVIEW_TIMEOUT_MS));
    assertThat(page.locator("#pc-preview-error")).isHidden();
    assertThat(firstGroupRows)
        .hasText(COUNTED, new LocatorAssertions.HasTextOptions().setTimeout(PREVIEW_TIMEOUT_MS));
  }
}

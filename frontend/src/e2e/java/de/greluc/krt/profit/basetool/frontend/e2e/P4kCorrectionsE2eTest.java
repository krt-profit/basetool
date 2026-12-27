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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Response;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The P4K corrections page on the isolated stack (REQ-P4K-108): a curator's correction opened from
 * a record link is created, changed and lifted, and the list follows each write in place.
 */
@Tag("e2e")
class P4kCorrectionsE2eTest {

  /** Provisions the isolated stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static Playwright playwright;
  private static Browser browser;
  private static Path adminSession;

  /** Signs the admin in. */
  @BeforeAll
  static void setUp() {
    assumeTrue(STACK.managesStack(), "The corrections page requires the isolated E2E stack");
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, true);
    new BackendSeeder().ensureIridiumMembership(USERNAME, PASSWORD);
    adminSession =
        E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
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

  /** Creates, changes and lifts a correction without a reload. */
  @Test
  void aCorrectionIsCreatedChangedAndLiftedInPlace() {
    String record = UUID.randomUUID().toString();
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setLocale("en-GB")
                .setStorageStatePath(adminSession))) {
      Page page = context.newPage();
      try {
        navigate(page, "?kind=MANUFACTURER&guid=" + record + "&create=true&lang=en");
        page.evaluate("() => { window.__krtNoReload = true; }");

        Locator form = page.getByTestId("p4k-correction-form");
        assertThat(form).isVisible();
        assertThat(page.locator("#krt-p4k-correction-kind")).hasValue("MANUFACTURER");
        assertThat(page.locator("#krt-p4k-correction-guid")).hasValue(record);
        page.locator("#krt-p4k-correction-path").fill("code");
        page.locator("#krt-p4k-correction-value").fill("\"E2EA\"");
        page.locator("#krt-p4k-correction-reason-de").fill("E2E-Korrektur");
        page.locator("#krt-p4k-correction-reason-en").fill("E2E correction");
        page.getByTestId("p4k-correction-save").click();

        Locator rows = page.getByTestId("p4k-correction-row");
        assertThat(form).isHidden();
        assertThat(rows).hasCount(1);
        assertThat(rows.first()).containsText("\"E2EA\"");
        assertThat(rows.first()).containsText("From the next APPLY");

        rows.first().getByTestId("p4k-correction-edit").click();
        assertThat(page.locator("#krt-p4k-correction-guid")).isDisabled();
        page.locator("#krt-p4k-correction-value").fill("\"E2EB\"");
        page.getByTestId("p4k-correction-save").click();
        assertThat(form).isHidden();
        assertThat(rows.first()).containsText("\"E2EB\"");

        rows.first().getByTestId("p4k-correction-lift").click();
        assertThat(page.locator("#krt-p4k-correction-lift-cancel")).isFocused();
        page.getByTestId("p4k-correction-lift-confirm").click();
        assertThat(rows).hasCount(0);
        page.locator("#krt-p4k-corrections-lifted").selectOption("true");
        assertThat(rows).hasCount(1);
        assertThat(rows.first()).containsText("Lifted");

        assertEquals(Boolean.TRUE, page.evaluate("() => window.__krtNoReload === true"));
      } finally {
        page.close();
      }
    }
  }

  private static void navigate(Page page, String query) {
    Response response =
        page.waitForResponse(
            candidate ->
                candidate.request().method().equals("GET")
                    && candidate.url().contains("/admin/p4k-corrections/corrections?"),
            () -> E2eSupport.navigate(page, STACK.baseUrl() + "/admin/p4k-corrections" + query));
    assertEquals(200, response.status());
  }
}

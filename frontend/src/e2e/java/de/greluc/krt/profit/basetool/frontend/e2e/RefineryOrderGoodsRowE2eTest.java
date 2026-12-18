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
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A goods row of the refinery-order detail form keeps what it shows through an in-place save
 * (REQ-REFINERY-030): the SCU amount stays the output units divided by 100 in the page's number
 * format, and a stored input material hidden since stays the row's choice, marked as hidden, and is
 * kept by the save.
 */
@Tag("e2e")
class RefineryOrderGoodsRowE2eTest {

  /** Provisions the shared stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = "test-admin";
  private static final String PASSWORD = "test-admin-pw";

  /** The catalog-seeded refinery-hosting location the orders run at. */
  private static final String REFINERY_HUB = "E2E Refinery Hub";

  /** Output units whose SCU amount has a fraction: 0.29 SCU. */
  private static final int OUTPUT_UNITS = 29;

  /** Marks the SCU field the page held before a save, so the wait sees the swapped-in one. */
  private static final String MARK_SCU_FIELD =
      "() => { document.getElementById('outputQuantityScu_0').dataset.e2eBeforeSave = 'true'; }";

  /** True once the order section was swapped in after the save. */
  private static final String SCU_FIELD_SWAPPED =
      "() => { const f = document.getElementById('outputQuantityScu_0');"
          + " return !!f && f.dataset.e2eBeforeSave === undefined; }";

  /**
   * Reads the canonical value of the SCU field in the page's own world, where the number input's
   * {@code value} accessor applies; Playwright's {@code inputValue()} runs in an isolated world and
   * sees the shown text.
   */
  private static final String CANONICAL_SCU =
      "() => document.getElementById('outputQuantityScu_0').value";

  /** Reads the text a number field shows, past the canonical value its `value` reports. */
  private static final String SHOWN_SCU =
      "() => Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')"
          + ".get.call(document.getElementById('outputQuantityScu_0'))";

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the browser. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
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

  /** The SCU field shows 0,29 on load and still 0,29, never 290, after an in-place save. */
  @Test
  void theScuAmountKeepsItsValueThroughAnInPlaceSave() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    String material = seedMaterial("E2E SCU material ");
    String orderUrl = orderUrl(seedOrder(material));
    try (BrowserContext context = newContext()) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, orderUrl);
        page.waitForLoadState();
        assertScu(page);

        page.locator("#oreSales").fill("1234");
        saveAndWaitForTheSwap(page);

        assertScu(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "refinery-goods-row-scu");
        throw failure;
      }
    }
  }

  /**
   * A hidden stored input shows as the row's choice with the hidden hint, a game-data save keeps
   * it, and picking another material drops the hint.
   */
  @Test
  void aHiddenStoredInputStaysTheChoiceAndIsKeptBySave() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    String name = "E2E hidden input " + UUID.randomUUID();
    String material = new BackendSeeder().createRefineryMaterial(USERNAME, PASSWORD, name);
    String orderId = seedOrder(material);
    new BackendSeeder().hideMaterial(USERNAME, PASSWORD, material);
    long gameDataBefore =
        new BackendSeeder().getRefineryOrderGameDataVersion(USERNAME, PASSWORD, orderId);
    try (BrowserContext context = newContext()) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, orderUrl(orderId));
        page.waitForLoadState();
        Locator picker = page.locator(".krt-combobox:has(#inputMaterialId_0) .krt-combobox__input");
        Locator hint = page.getByTestId("refinery-input-hidden");
        assertThat(picker).hasValue(name);
        assertThat(hint).isVisible();
        assertThat(picker).hasAttribute("aria-describedby", hint.getAttribute("id"));

        page.locator("#quality_0").fill("760");
        saveAndWaitForTheSwap(page);

        assertEquals(
            gameDataBefore + 1,
            new BackendSeeder().getRefineryOrderGameDataVersion(USERNAME, PASSWORD, orderId));
        assertThat(picker).hasValue(name);
        assertThat(hint).isVisible();

        E2eSupport.selectComboboxFirstOption(picker);
        assertThat(hint).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "refinery-goods-row-hidden-input");
        throw failure;
      }
    }
  }

  /**
   * Asserts the SCU field of the first row: canonical {@code 0.29}, shown {@code 0,29} on the
   * German page.
   *
   * @param page the detail page
   */
  private static void assertScu(Page page) {
    assertEquals("0.29", page.evaluate(CANONICAL_SCU));
    assertEquals("0,29", page.evaluate(SHOWN_SCU));
  }

  /**
   * Saves the order form in place and waits until the re-rendered order section replaced the form.
   *
   * @param page the detail page
   */
  private static void saveAndWaitForTheSwap(Page page) {
    page.evaluate(MARK_SCU_FIELD);
    page.waitForResponse(
        response ->
            response.url().contains("/refinery-orders/")
                && "POST".equals(response.request().method())
                && response.status() == 200,
        () -> page.locator("button[form='refineryOrderMainForm']").click());
    page.waitForFunction(SCU_FIELD_SWAPPED);
  }

  /**
   * The German detail page of an order.
   *
   * @param orderId the order id
   * @return the page URL
   */
  private static String orderUrl(String orderId) {
    return STACK.baseUrl() + "/refinery-orders/" + orderId + "?lang=de";
  }

  /**
   * Creates a visible manual raw material.
   *
   * @param prefix the name prefix
   * @return the material id
   */
  private static String seedMaterial(String prefix) {
    return new BackendSeeder()
        .createRefineryMaterial(USERNAME, PASSWORD, prefix + UUID.randomUUID());
  }

  /**
   * Seeds an OPEN refinery order of the test member with {@link #OUTPUT_UNITS} output units.
   *
   * @param material the input material id
   * @return the order id
   */
  private static String seedOrder(String material) {
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    String hub = seeder.findLocationIdByName(USERNAME, PASSWORD, REFINERY_HUB);
    return seeder.createRefineryOrder(USERNAME, PASSWORD, hub, material, null, null, OUTPUT_UNITS);
  }

  /**
   * Opens a signed-in browser context.
   *
   * @return the context
   */
  private static BrowserContext newContext() {
    Path auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
    return browser.newContext(
        new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth));
  }
}

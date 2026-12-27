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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Functional coverage for the audited "Mein Inventar" area at {@code /personal-inventory}, distinct
 * from the Lager's personal view at {@code /inventory?storage=my}.
 *
 * <p>Drives the in-place create and delete (REQ-AUDIT-001, REQ-FE-001) and the question of a stale
 * save (REQ-UI-013) as {@code test-admin}; the create uses the UEX-location typeahead with the
 * seeded {@code "E2E Personal Inventory City"}.
 */
@Tag("e2e")
class PersonalInventoryCrudE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  /**
   * Name of the UEX city seeded with a numeric {@code id_city} (see {@code uex-catalog-seed.sql}).
   */
  private static final String SEEDED_CITY = "E2E Personal Inventory City";

  /** Distinctive display name of the personal-inventory item this test creates then deletes. */
  private static final String ITEM_NAME = "E2E Mein Inventar Widget";

  /** Display name of the entry two pages edit at the same time. */
  private static final String CONTESTED_NAME = "E2E Mein Inventar Konflikt";

  private static Playwright playwright;
  private static Browser browser;
  private static Path storageState;

  /** Launches the browser and captures one authenticated session reused across the test. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    storageState =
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

  /**
   * Creates a personal-inventory entry through the modal — selecting the seeded UEX city via the
   * location typeahead — and asserts it appears in the {@code #pi-results} list in place (no
   * reload, no error toast) and is persisted in the backend; then deletes it through the KRT
   * confirm modal and asserts the row is gone in place. Together these exercise the two audited
   * mutations of the area.
   */
  @Test
  void addsAndDeletesAPersonalInventoryEntryInPlace() {
    String baseUrl = STACK.baseUrl();
    try (BrowserContext context = authedContext()) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/personal-inventory");
        page.waitForLoadState();

        page.evaluate("() => { window.__krtNoReload = true; }");

        addEntry(page, ITEM_NAME);
        assertThat(page.locator(".notification-toast.error-toast")).hasCount(0);
        assertEquals(
            Boolean.TRUE,
            page.evaluate("() => window.__krtNoReload === true"),
            "the create must update in place — no page reload cleared the marker");
        assertTrue(persistedItemExists(), "the created entry must be persisted in the backend");

        deleteEntry(page, ITEM_NAME);
        assertEquals(
            Boolean.TRUE,
            page.evaluate("() => window.__krtNoReload === true"),
            "the delete must update in place — no page reload cleared the marker");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "personal-inventory-crud");
        throw failure;
      }
    }
  }

  /**
   * Saves an entry that another page changed meanwhile and answers the question about it with
   * Escape: only the question goes, while the dialog keeps the typed text and the save button gets
   * the focus back. The next Escape closes the dialog.
   */
  @Test
  @Tag("browser-sensitive")
  void escapeOnTheQuestionOfAStaleSaveKeepsTheDialogAndItsText() {
    try (BrowserContext context = authedContext()) {
      Page page = context.newPage();
      Page other = context.newPage();
      try {
        E2eSupport.navigate(page, STACK.baseUrl() + "/personal-inventory");
        addEntry(page, CONTESTED_NAME);
        openEdit(page, CONTESTED_NAME);

        E2eSupport.navigate(other, STACK.baseUrl() + "/personal-inventory");
        openEdit(other, CONTESTED_NAME);
        other.locator("#krt-pi-quantity").fill("7");
        saveButton(other).click();
        assertThat(other.locator("#krt-pi-modal")).isHidden();

        Locator note = page.locator("#krt-pi-note");
        note.fill("Nicht verlieren");
        saveButton(page).press("Enter");
        assertThat(page.locator(".krt-confirm-cancel")).isFocused();
        page.keyboard().press("Escape");

        assertThat(page.locator(".krt-confirm-overlay")).hasCount(0);
        assertThat(page.locator("#krt-pi-modal")).isVisible();
        assertThat(note).hasValue("Nicht verlieren");
        assertThat(saveButton(page)).isFocused();

        page.keyboard().press("Escape");
        assertThat(page.locator("#krt-pi-modal")).isHidden();
        deleteEntry(other, CONTESTED_NAME);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "personal-inventory-stale-save");
        throw failure;
      }
    }
  }

  /**
   * Adds an entry in the seeded city through the dialog and waits for its row.
   *
   * @param page the page showing the personal-inventory list
   * @param itemName the entry's name
   */
  private static void addEntry(Page page, String itemName) {
    page.locator("button[data-trigger='pi-open-create']").click();
    Locator name = page.locator("#krt-pi-name");
    assertThat(name).isVisible();
    name.fill(itemName);
    page.locator("#krt-pi-quantity").fill("5");
    page.locator("#krt-pi-location-search").fill(SEEDED_CITY);
    Locator firstResult = page.locator("#krt-pi-location-results .krt-pi-typeahead-item").first();
    assertThat(firstResult).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10_000));
    firstResult.click();
    page.waitForResponse(
        response ->
            response.url().endsWith("/personal-inventory/add")
                && "POST".equals(response.request().method()),
        () -> saveButton(page).click());
    assertThat(itemRow(page, itemName)).isVisible();
  }

  /**
   * Deletes an entry through the confirmation dialog and waits until its row is gone.
   *
   * @param page the page showing the personal-inventory list
   * @param itemName the entry's name
   */
  private static void deleteEntry(Page page, String itemName) {
    itemRow(page, itemName).locator("[data-trigger='pi-open-delete']").click();
    assertThat(page.locator("#krt-pi-delete-modal")).isVisible();
    page.waitForResponse(
        response ->
            response.url().contains("/personal-inventory/")
                && response.url().endsWith("/delete")
                && "POST".equals(response.request().method()),
        () -> page.locator("#krt-pi-delete-form button[type='submit']").click());
    assertThat(itemRow(page, itemName)).hasCount(0);
  }

  /**
   * Opens the edit dialog of an entry.
   *
   * @param page the page showing the personal-inventory list
   * @param itemName the entry's name
   */
  private static void openEdit(Page page, String itemName) {
    itemRow(page, itemName).locator("[data-trigger='pi-open-edit']").click();
    assertThat(page.locator("#krt-pi-modal")).isVisible();
  }

  /**
   * Locates the save button of the entry dialog.
   *
   * @param page the page showing the personal-inventory list
   * @return the submit button of the add and edit form
   */
  private static Locator saveButton(Page page) {
    return page.locator("#krt-pi-form button[type='submit']");
  }

  /**
   * Opens a new authenticated browser context with HTTPS errors ignored (the stack uses a
   * self-signed certificate) and the reused storage state.
   *
   * @return a fresh, authenticated browser context
   */
  private static BrowserContext authedContext() {
    return browser.newContext(
        new Browser.NewContextOptions()
            .setIgnoreHTTPSErrors(true)
            .setStorageStatePath(storageState));
  }

  /**
   * Locates the results-table row carrying an item name.
   *
   * @param page the page showing the personal-inventory list
   * @param itemName the entry's name
   * @return a locator for the item's {@code <tr>} (count 0 once it is deleted)
   */
  private static Locator itemRow(Page page, String itemName) {
    return page.locator(
        "#pi-results tr[data-item-id]", new Page.LocatorOptions().setHasText(itemName));
  }

  /**
   * Reads the caller's personal inventory filtered by this test's item name straight from the
   * backend ({@code GET /api/v1/personal-inventory?q=...}) and reports whether a matching entry
   * exists, so the create assertion does not rely on the DOM alone.
   *
   * @return {@code true} if the backend list contains an entry named {@link #ITEM_NAME}
   */
  private static boolean persistedItemExists() {
    String encoded = java.net.URLEncoder.encode(ITEM_NAME, java.nio.charset.StandardCharsets.UTF_8);
    String body =
        new BackendSeeder()
            .getBody(USERNAME, PASSWORD, "/api/v1/personal-inventory?size=50&q=" + encoded);
    for (var element : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("content")) {
      var item = element.getAsJsonObject();
      if (item.has("name") && ITEM_NAME.equals(item.get("name").getAsString())) {
        return true;
      }
    }
    return false;
  }
}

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
import com.microsoft.playwright.options.FilePayload;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Imports a CCU Game Fleetview export of a concept ship and the loaner the applied loaner matrix
 * revision pairs it with: the result dialog sets the loaner aside as a possible loaner preset to
 * skip, and the member imports it as an own ship in place on a later run (REQ-HANGAR-015,
 * REQ-HANGAR-019).
 */
@Tag("e2e")
class HangarImportLoanerChoiceE2eTest {

  /** Provisions the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  /** A member whose hangar no other test fills with ships of the two seeded types. */
  private static final String USERNAME = "test-order-reader";

  /** The member's throwaway password. */
  private static final String PASSWORD = "test-order-reader-pw";

  /** The concept ship type, seeded by {@code hangar-import-loaner-seed.sql}. */
  private static final String CONCEPT = "E2E Matrix Carrier";

  /** The flight-ready type the seeded matrix revision lends with {@link #CONCEPT}. */
  private static final String LOANER = "E2E Matrix Runabout";

  /** A CCU Game Fleetview export with one entry of each seeded type. */
  private static final String FLEETVIEW =
      "[{\"name\":\""
          + CONCEPT
          + "\",\"shipname\":\"\",\"type\":\"ship\"},{\"name\":\""
          + LOANER
          + "\",\"shipname\":\"\",\"type\":\"ship\"}]";

  /** The radio of a possible loaner's choice that leaves it out, the preset. */
  private static final String SKIP = "input[value='skip']";

  /** The radio of a possible loaner's choice that imports it as an own ship. */
  private static final String OWN = "input[value='own']";

  private static Playwright playwright;
  private static Browser browser;

  /** Seeds the two ship types and the applied matrix revision and launches the browser. */
  @BeforeAll
  static void setUp() {
    assumeTrue(STACK.managesStack(), "The loaner matrix fixture needs the isolated E2E stack");
    new BackendSeeder().seedSql("/hangar-import-loaner-seed.sql");
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, true);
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
   * Leaves the possible loaner out under the preset skip while the concept ship is imported and its
   * loaner granted, proposes it again on the next run of the same file, and imports it as an own
   * ship once chosen; that run finds the concept ship the first one created, and the list shows
   * every ship after the dialog closes without a page reload (REQ-FE-001).
   */
  @Test
  void aPossibleLoanerIsSkippedByDefaultAndImportedAsAnOwnShipOnceChosen() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        E2eSupport.navigate(page, baseUrl + "/hangar");
        page.evaluate("window.__krtNoReload = true;");
        Locator apply = page.getByTestId("hangar-import-apply");
        Locator possibleLoaner = page.getByTestId("hangar-import-possible-loaner");

        upload(page);
        assertThat(page.locator("#import-res-imported")).hasText("1");
        assertThat(page.locator("#import-res-possible-loaners")).hasText("1");
        assertThat(page.getByTestId("hangar-import-possible-loaners")).isVisible();
        assertThat(page.getByTestId("hangar-import-loaners-added")).containsText(LOANER);
        assertThat(possibleLoaner).hasCount(1);
        assertThat(possibleLoaner).containsText(LOANER);
        assertThat(possibleLoaner).containsText(CONCEPT);
        assertThat(possibleLoaner.locator(SKIP)).isChecked();
        assertThat(apply).isVisible();
        assertThat(apply).isDisabled();

        page.locator("#import-result-close").click();
        assertThat(ownShipTitles(page, CONCEPT)).hasCount(1);
        assertThat(loanerTitles(page, LOANER)).hasCount(1);
        assertThat(ownShipTitles(page, LOANER)).hasCount(0);

        upload(page);
        assertThat(page.locator("#import-res-imported")).hasText("0");
        assertThat(page.locator("#import-res-duplicates")).hasText("1");
        assertThat(page.locator("#import-res-possible-loaners")).hasText("1");
        assertThat(page.getByTestId("hangar-import-loaners-added")).isHidden();
        assertThat(possibleLoaner).hasCount(1);
        assertThat(possibleLoaner.locator(SKIP)).isChecked();

        possibleLoaner
            .locator("label.krt-segmented__item")
            .filter(new Locator.FilterOptions().setHas(page.locator(OWN)))
            .click();
        assertThat(possibleLoaner.locator(OWN)).isChecked();
        assertThat(apply).isEnabled();
        page.waitForResponse(HangarImportLoanerChoiceE2eTest::isImport, apply::click);

        assertThat(page.locator("#import-res-imported")).hasText("1");
        assertThat(page.locator("#import-res-duplicates")).hasText("1");
        assertThat(page.getByTestId("hangar-import-possible-loaners")).isHidden();
        assertThat(page.locator("#import-res-possible-loaners-row")).isHidden();
        assertThat(apply).isHidden();

        page.locator("#import-result-close").click();
        assertThat(ownShipTitles(page, LOANER)).hasCount(1);
        assertThat(ownShipTitles(page, CONCEPT)).hasCount(1);
        assertThat(loanerTitles(page, LOANER)).hasCount(1);
        assertEquals(
            Boolean.TRUE,
            page.evaluate("window.__krtNoReload === true"),
            "importing a possible loaner must not reload the page");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "hangar-import-loaner-choice");
        throw failure;
      }
    }
  }

  /**
   * Uploads the Fleetview export through the page's file input and waits for the import's answer.
   *
   * @param page the hangar page
   */
  private static void upload(@NotNull Page page) {
    page.waitForResponse(
        HangarImportLoanerChoiceE2eTest::isImport,
        () ->
            page.getByTestId("hangar-import-file")
                .setInputFiles(
                    new FilePayload(
                        "fleetview.json",
                        "application/json",
                        FLEETVIEW.getBytes(StandardCharsets.UTF_8))));
  }

  /**
   * Whether a response answers a hangar import, the first upload or a repeated run.
   *
   * @param response a response the page received
   * @return {@code true} for the {@code POST} of {@code /hangar/import/ships}
   */
  private static boolean isImport(@NotNull Response response) {
    return response.url().contains("/hangar/import/ships")
        && "POST".equals(response.request().method());
  }

  /**
   * Locates the titles of the member's own ships of a type in the list; a ship of these types
   * carries no name of its own, so its title is the manufacturer and the type.
   *
   * @param page the hangar page
   * @param shipType the type's name
   * @return one title per own ship of the type
   */
  private static @NotNull Locator ownShipTitles(@NotNull Page page, @NotNull String shipType) {
    return page.locator("[data-testid='hangar-ship-row']:not([data-loaner]) .cell-title")
        .filter(new Locator.FilterOptions().setHasText(shipType));
  }

  /**
   * Locates the titles of the member's loaners of a type in the list.
   *
   * @param page the hangar page
   * @param shipType the type's name
   * @return one title per loaner of the type
   */
  private static @NotNull Locator loanerTitles(@NotNull Page page, @NotNull String shipType) {
    return page.locator("[data-testid='hangar-ship-row'][data-loaner] .cell-title")
        .filter(new Locator.FilterOptions().setHasText(shipType));
  }
}

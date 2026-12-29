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
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The steps the browser tests of the route tool share, on two seeded terminals and one ship. */
@RequiredArgsConstructor
final class RoutePlannerSteps {

  /** The seeded ship type that carries the cargo. */
  static final String HAULER = "0e2e0000-0000-4000-8000-000000009250";

  /** The seeded terminal that sells the commodity. */
  static final String MINE = "0e2e0000-0000-4000-8000-000000009201";

  /** The most characters the name of a route may have. */
  private static final int LONGEST_NAME = 80;

  private static final String SYSTEM = "0e2e0000-0000-4000-8000-000000009200";

  private final Browser browser;
  private final String baseUrl;
  private final String username;
  private final String password;

  /** Seeds two terminals with a price each and switches the tool on. */
  void prepare() {
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(username, password);
    seeder.seedSql("/trade-routes-e2e-seed.sql");
    seeder.showSeededMapObject(username, password, MINE);
    RouteTool.switchOn(browser, baseUrl, username, password);
  }

  /**
   * Writes a new name as long as a route's may be and without a place to break a line, so a page
   * that measures well with it does so with every name.
   *
   * @param prefix what the name starts with, in letters only
   * @return the name
   */
  @NotNull
  static String unbrokenName(@NotNull String prefix) {
    String unique = prefix + UUID.randomUUID().toString().replace("-", "");
    return unique + "W".repeat(LONGEST_NAME - unique.length());
  }

  /**
   * Opens a browser context of the signed-in member.
   *
   * @param options what else the context has
   * @return the context
   */
  @NotNull
  BrowserContext signedIn(@NotNull Browser.NewContextOptions options) {
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, username, password);
    return browser.newContext(options.setIgnoreHTTPSErrors(true).setStorageStatePath(storageState));
  }

  /**
   * Opens the planner and searches a route.
   *
   * @param page the page, which then shows the found route
   */
  void findRoute(@NotNull Page page) {
    E2eSupport.navigate(page, baseUrl + "/trade-routes");
    search(page);
  }

  /**
   * Creates a mission of an operation with one unit that flies the seeded ship.
   *
   * @param name the name of the mission
   * @param operationId the operation
   * @return the address of the mission's tab with the routes
   */
  @NotNull
  String createMission(@NotNull String name, @NotNull String operationId) {
    BackendSeeder seeder = new BackendSeeder();
    String mission = seeder.createMissionInOperation(username, password, name, false, operationId);
    seeder.postBody(
        username,
        password,
        "/api/v1/missions/" + mission + "/units",
        "{\"name\":\"Bravo Frachtsicherung\",\"shipTypeId\":\"" + HAULER + "\"}");
    return baseUrl + "/missions/" + mission + "?tab=routes";
  }

  /**
   * Names the live-sync room of the mission whose tab with the routes a page shows.
   *
   * @param page the page with the tab
   * @return the room
   */
  @NotNull
  static String missionRoom(@NotNull Page page) {
    return "mission:" + page.locator("#mission-routes-tab").getAttribute("data-mission-id");
  }

  /**
   * Searches the seeded system for the most profit with the seeded ship.
   *
   * @param page the planner
   */
  private static void search(@NotNull Page page) {
    E2eSupport.selectComboboxByValue(
        page.locator(".krt-combobox:has(#route-add-type) .krt-combobox__input"), HAULER);
    page.locator("[data-route-set='objective'][data-value='MAX_PROFIT']").click();
    page.locator("[data-route-group='places'] > summary").click();
    page.locator("[data-route-toggle='places.starSystemIds'][data-value='" + SYSTEM + "']").click();
    page.locator("#route-search").click();
    assertThat(page.locator("[data-testid='route-status']"))
        .hasClass(Pattern.compile("alert-success"));
    assertThat(page.locator("[data-route-stop-tile]")).hasCount(2);
    assertThat(page.locator("[data-figure='profit']")).containsText(Pattern.compile("1[.,]500"));
  }

  /**
   * Saves the shown route as the member's own.
   *
   * @param page the planner with a route
   * @param name the name of the saved route
   */
  static void save(@NotNull Page page, @NotNull String name) {
    page.locator("[data-route-action='save']").click();
    page.locator("#route-save-name").fill(name);
    page.locator("[data-testid='route-save-modal-submit']").click();
    assertThat(page.locator("#route-save-modal")).isHidden();
  }

  /**
   * Opens the dialog that adds a route to a mission and chooses a saved one.
   *
   * @param page the routes of the mission
   * @param name the name of the saved route
   */
  static void chooseForMission(@NotNull Page page, @NotNull String name) {
    page.locator("#mission-routes-add").click();
    Locator saved = page.locator("#mission-route-add-route");
    saved.selectOption(saved.locator("option").filter(named(name)).getAttribute("value"));
  }

  /**
   * Finds what carries a name.
   *
   * @param name the name
   * @return the filter
   */
  @NotNull
  static Locator.FilterOptions named(@NotNull String name) {
    return new Locator.FilterOptions().setHasText(name);
  }
}

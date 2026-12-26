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
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.assertNoSidewaysScroll;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.assertUncovered;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.chooseByLetter;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.create;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.openSlot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.press;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.slot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.tab;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * An answer that arrives while the member types or presses on the loadout page takes neither the
 * caret, the focus nor the press, and the open list of values leaves the save bar reachable
 * (REQ-LOADOUT-028, REQ-LOADOUT-032).
 */
@Tag("e2e")
@Tag("browser-sensitive")
@EnabledIf("seedsTheStack")
class ShipLoadoutTypingE2eTest {

  /** Provisions the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");
  private static final int DESKTOP_WIDTH = 1280;
  private static final int DESKTOP_HEIGHT = 800;
  private static final String IS_CONNECTED = "control => control.isConnected";
  private static final String LOADOUT = "Eskorte";

  /** Makes the bar of values several lines and the list below it longer than any phone. */
  private static final String LENGTHEN_VALUES =
      """
      bar => {
        bar.querySelectorAll('.lo-phonebar__value')
          .forEach(value => value.append(' 1.234.567 (geschätzt)'));
        const filler = document.createElement('div');
        filler.style.height = '200vh';
        document.getElementById('loadout-values-all').append(filler);
      }
      """;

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
  void aQualityTypedAcrossTheAnswerToAnEarlierChange_isTheOneThatIsStored() {
    String shipId = seedCraftableShip("Typing");
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        openCrafted(page, shipId);
        final List<Route> held = hold(page, "/draft");
        openSlot(page, 1).getByTestId("loadout-slot-empty").click();
        page.waitForCondition(() -> !held.isEmpty());

        Locator quality = slot(page, 0).getByTestId("loadout-quality");
        quality.click();
        page.keyboard().type("7");
        answerAndAwaitReplacement(page, held, quality);
        page.keyboard().type("50");

        assertThat(quality).isFocused();
        assertThat(quality).hasValue("750");
        assertThat(slot(page, 1)).containsText("Leer");
        press(page, page.getByTestId("loadout-draft-save"));
        assertThat(page.getByTestId("loadout-draft")).isHidden();
        page.reload();
        assertThat(quality).hasValue("750");
        assertThat(slot(page, 1)).containsText("Leer");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadout-typing");
        throw failure;
      }
    }
  }

  @Test
  void aPressOnSaveAcrossTheAnswerToAChange_saves() {
    String shipId = seedCraftableShip("Press");
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        openCrafted(page, shipId);
        final List<Route> held = hold(page, "/draft");
        openSlot(page, 1).getByTestId("loadout-slot-empty").click();
        page.waitForCondition(() -> !held.isEmpty());

        page.getByTestId("loadout-draft-save").hover();
        page.mouse().down();
        page.waitForResponse(
                response -> response.url().endsWith("/draft"), () -> held.forEach(Route::resume))
            .finished();
        page.unrouteAll();
        E2eSupport.settle(page);
        page.mouse().up();

        assertThat(page.getByTestId("loadout-draft")).isHidden();
        page.reload();
        assertThat(slot(page, 1)).containsText("Leer");
        assertThat(slot(page, 0).getByTestId("loadout-acquisition")).hasValue("CRAFTED");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadout-press");
        throw failure;
      }
    }
  }

  @Test
  void theAnswerToMarkingTheLoadoutActive_leavesTheFocusInTheFieldBeingTyped() {
    String shipId = seedCraftableShip("Focus");
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        openCrafted(page, shipId);
        final List<Route> held = hold(page, "/active");
        page.getByTestId("loadout-activate").click();
        page.waitForCondition(() -> !held.isEmpty());

        Locator quality = slot(page, 0).getByTestId("loadout-quality");
        quality.click();
        page.keyboard().type("7");
        answerAndAwaitReplacement(page, held, quality);
        assertThat(tab(page, LOADOUT)).containsText("Aktiv");
        page.keyboard().type("50");

        assertThat(quality).isFocused();
        assertThat(quality).hasValue("750");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadout-focus");
        throw failure;
      }
    }
  }

  @ParameterizedTest
  @CsvSource({"360, 640", "375, 667", "740, 360", "412, 915"})
  void onAPhone_theOpenListOfValuesLeavesTheSaveBarReachable(int width, int height) {
    String name = shipName("Dock");
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(width, height)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, LOADOUT);
        press(page, openSlot(page, 0).getByTestId("loadout-slot-empty"));
        Locator save = page.getByTestId("loadout-draft-save");
        assertThat(save).isVisible();
        Locator bar = page.getByTestId("loadout-values-toggle");
        bar.evaluate(LENGTHEN_VALUES);
        press(page, bar);
        assertThat(bar).hasAttribute("aria-expanded", "true");
        save.scrollIntoViewIfNeeded();

        assertUncovered(save);
        assertUncovered(page.getByTestId("loadout-draft-drop"));
        assertUncovered(bar);
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "ship-loadouts-dock-" + width);
        save.click();
        assertThat(page.getByTestId("loadout-draft")).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-dock");
        throw failure;
      }
    }
  }

  private static String shipName(String kind) {
    return "E2E Loadout " + kind + " " + UUID.randomUUID().toString().substring(0, 8);
  }

  private static String seedCraftableShip(String kind) {
    String name = shipName(kind);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    seeder.seedPartBlueprint(name + " Repeater", "Alpha recipe");
    return shipId;
  }

  /** Opens a new loadout whose first part is crafted, so that it has a quality to type. */
  private static void openCrafted(@NotNull Page page, String shipId) {
    open(page, shipId);
    create(page, LOADOUT);
    Locator gun = openSlot(page, 0);
    chooseByLetter(page, gun.getByTestId("loadout-acquisition"), "H");
    assertThat(gun.getByTestId("loadout-acquisition")).hasValue("CRAFTED");
    chooseByLetter(page, gun.getByTestId("loadout-blueprint"), "A");
    assertThat(gun.getByTestId("loadout-quality")).isVisible();
    assertThat(page.getByTestId("loadout-draft")).isVisible();
  }

  /**
   * Holds the requests whose path ends as given.
   *
   * @param page the loadout page
   * @param ending the end of the path
   * @return the requests held so far
   */
  private static List<Route> hold(@NotNull Page page, String ending) {
    List<Route> held = new ArrayList<>();
    page.route(url -> url.endsWith(ending), held::add);
    return held;
  }

  /**
   * Lets the held requests go and waits until their answer has replaced the field.
   *
   * @param page the loadout page
   * @param held the held requests
   * @param field the field in the editor
   */
  private static void answerAndAwaitReplacement(
      @NotNull Page page, @NotNull List<Route> held, @NotNull Locator field) {
    ElementHandle shown = field.elementHandle();
    page.unrouteAll();
    held.forEach(Route::resume);
    page.waitForCondition(() -> Boolean.FALSE.equals(shown.evaluate(IS_CONNECTED)));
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

  private static void open(@NotNull Page page, String shipId) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/hangar/ships/" + shipId + "/loadouts");
    assertThat(page.getByTestId("loadout-tabs")).isVisible();
  }
}

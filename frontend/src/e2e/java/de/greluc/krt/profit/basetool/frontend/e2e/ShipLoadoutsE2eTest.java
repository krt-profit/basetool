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
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.openMore;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.openSlot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.pickPart;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.press;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.saveName;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.slot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.tab;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.unfold;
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
import java.util.Locale;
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
  private static final int PHONE_WIDTH = 360;
  private static final int PHONE_HEIGHT = 812;
  private static final int MISSILES = 3;
  private static final String QUALITY = "640";
  private static final int TWO_LINES = 72;
  private static final int ONE_LINE_BAR = 60;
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
        E2eSupport.awaitRoomOf(other.getByTestId("loadout-editor"));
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
        tab(other, "Eskorte").click();
        assertThat(other.getByTestId("loadout-shown")).hasText("Eskorte");
        other.getByTestId("loadout-tab-default").click();
        assertThat(other.getByTestId("loadout-tab-default")).hasAttribute("aria-current", "page");
        assertThat(other.getByTestId("loadout-shown")).isFocused();

        openMore(page, "loadout-label-open");
        assertThat(page.getByTestId("loadout-name")).hasValue("Eskorte");
        page.getByTestId("loadout-erkul-url").fill("https://www.erkul.games/loadout/abc");
        saveName(page, "Geleitschutz");
        assertThat(tab(page, "Geleitschutz")).isVisible();
        assertThat(tab(other, "Geleitschutz")).isVisible();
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
        run.locator("summary").first().focus();
        page.keyboard().press("Enter");
        assertThat(run.getByTestId("loadout-row").last()).isVisible();
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "ship-loadouts-phone-" + width);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-phone");
        throw failure;
      }
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {360, DESKTOP_WIDTH})
  void aPartIsChosenByKeyboard_andSavedWithTheOtherChanges(int width) {
    String name = "E2E Loadout Part " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(width, PHONE_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, "Eskorte");
        assertThat(page.getByTestId("loadout-draft")).isHidden();

        press(page, openSlot(page, 0).getByTestId("loadout-slot-empty"));
        assertThat(page.getByTestId("loadout-draft")).isVisible();
        assertThat(slot(page, 0)).containsText("Leer");

        press(page, openSlot(page, 0).getByTestId("loadout-part-open"));
        assertThat(page.getByTestId("loadout-part-search")).isFocused();
        page.getByTestId("loadout-part-search").fill("no such part");
        assertThat(page.getByTestId("loadout-part-no-match")).isVisible();
        page.getByTestId("loadout-part-search").fill(name.toUpperCase(Locale.ROOT));
        assertThat(page.getByTestId("loadout-part-no-match")).isHidden();
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "ship-loadouts-parts-" + width);
        pickPart(page, name, name + " Repeater");
        assertThat(slot(page, 0)).containsText(name + " Repeater");

        press(page, page.getByTestId("loadout-draft-save"));
        assertThat(page.getByTestId("loadout-draft")).isHidden();
        page.reload();
        assertThat(slot(page, 0)).containsText(name + " Repeater");
        assertThat(openSlot(page, 0).getByTestId("loadout-slot-reset")).isEnabled();
        assertNoSidewaysScroll(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-part");
        throw failure;
      }
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {375, 412})
  void onAPhone_aValuesBarOfSeveralLinesLeavesTheSaveBarFree(int width) {
    String name = "E2E Loadout Bars " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(width, PHONE_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, "Eskorte");
        press(page, openSlot(page, 1).getByTestId("loadout-slot-empty"));
        Locator save = page.getByTestId("loadout-draft-save");
        assertThat(save).isVisible();
        Locator bar = page.getByTestId("loadout-values-toggle");
        bar.evaluate(
            "it => it.querySelectorAll('.lo-phonebar__value')"
                + ".forEach(value => value.append(' 1.234.567 (geschätzt)'))");
        assertTrue(bar.boundingBox().height > ONE_LINE_BAR, "the values take several lines");
        assertUncovered(save);
        assertUncovered(page.getByTestId("loadout-draft-drop"));
        assertUncovered(bar);
        E2eSupport.capture(page, "ship-loadouts-bars-" + width);

        press(page, bar);
        assertThat(bar).hasAttribute("aria-expanded", "true");
        assertUncovered(save);
        assertUncovered(bar);
        E2eSupport.capture(page, "ship-loadouts-bars-open-" + width);
        assertNoSidewaysScroll(page);
        save.click();
        assertThat(page.getByTestId("loadout-draft")).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-bars");
        throw failure;
      }
    }
  }

  @Test
  void onAPhone_theOriginOfAPartAndWhoFiresIt_areSetByKeyboard() {
    String name = "E2E Loadout Origin " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    seeder.seedPartBlueprint(name + " Repeater", "Alpha recipe");
    seeder.seedPartBlueprint(name + " Repeater", "Beta recipe");
    try (BrowserContext context = context(PHONE_WIDTH, PHONE_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, "Eskorte");
        Locator gun = unfold(page, slot(page, 0));
        press(page, gun.getByTestId("loadout-part-open"));
        pickPart(page, name, name + " Repeater");

        chooseByLetter(page, gun.getByTestId("loadout-acquisition"), "H");
        assertThat(gun.getByTestId("loadout-blueprint-missing")).isVisible();
        assertThat(gun.getByTestId("loadout-acquisition")).hasValue("CRAFTED");
        assertThat(gun.getByTestId("loadout-blueprint-hint")).isVisible();
        chooseByLetter(page, gun.getByTestId("loadout-blueprint"), "A");
        assertThat(gun.getByTestId("loadout-blueprint-missing")).hasCount(0);
        gun.getByTestId("loadout-quality").focus();
        page.keyboard().type(QUALITY);
        page.keyboard().press("Tab");
        assertThat(page.getByTestId("loadout-draft")).isVisible();
        assertThat(gun.getByTestId("loadout-quality")).hasValue(QUALITY);
        press(page, gun.getByTestId("loadout-assign").and(gun.getByText("Eigene Gruppe")));
        assertThat(firedByOwnGroup(gun)).isVisible();
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "ship-loadouts-origin-phone");

        press(page, page.getByTestId("loadout-draft-save"));
        assertThat(page.getByTestId("loadout-draft")).isHidden();
        page.reload();
        unfold(page, gun);
        assertThat(gun.getByTestId("loadout-acquisition")).hasValue("CRAFTED");
        assertThat(gun.getByTestId("loadout-blueprint").locator("option:checked"))
            .containsText("Alpha recipe");
        assertThat(gun.getByTestId("loadout-quality")).hasValue(QUALITY);
        assertThat(firedByOwnGroup(gun)).isVisible();

        press(page, gun.getByTestId("loadout-slot-reset"));
        assertThat(gun.getByTestId("loadout-slot-reset")).isDisabled();
        press(page, page.getByTestId("loadout-draft-save"));
        assertThat(page.getByTestId("loadout-draft")).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-origin");
        throw failure;
      }
    }
  }

  @Test
  void onAPhone_aRunIsChangedAsOne_andAnEntryMovesWithItsNote_byKeyboard() {
    String name = "E2E Loadout Run " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(PHONE_WIDTH, PHONE_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, "Eskorte");
        Locator run = unfold(page, page.getByTestId("loadout-run"));
        Locator all = run.getByTestId("loadout-run-edit");
        press(page, all.getByTestId("loadout-slot-empty"));
        for (int missile = 1; missile <= MISSILES; missile++) {
          assertThat(slot(page, missile)).containsText("Leer");
        }
        press(page, all.getByTestId("loadout-slot-reset"));
        for (int missile = 1; missile <= MISSILES; missile++) {
          assertThat(slot(page, missile)).not().containsText("Leer");
        }

        press(page, unfold(page, slot(page, 1)).getByTestId("loadout-slot-empty"));
        assertThat(slot(page, 1)).containsText("Leer");
        press(page, page.getByTestId("loadout-draft-save"));
        assertThat(page.getByTestId("loadout-draft")).isHidden();
        Locator emptied = unfold(page, slot(page, 1));
        emptied.getByTestId("loadout-note").focus();
        page.keyboard().type("Erst Schilde");
        press(page, emptied.getByTestId("loadout-note-save"));
        assertThat(slot(page, 1).getByTestId("loadout-noted")).isVisible();

        press(page, emptied.getByTestId("loadout-entry-move"));
        assertThat(page.getByTestId("loadout-move-target")).isFocused();
        chooseByLetter(page, page.getByTestId("loadout-move-target"), "R");
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "ship-loadouts-move-phone");
        press(page, page.getByTestId("loadout-move-submit"));
        assertThat(page.getByTestId("loadout-move-form")).isHidden();
        assertThat(slot(page, 1)).not().containsText("Leer");
        assertThat(slot(page, 2)).containsText("Leer");
        assertThat(slot(page, 2).getByTestId("loadout-noted")).hasCount(1);
        assertNoSidewaysScroll(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-run");
        throw failure;
      }
    }
  }

  @Test
  void afterAConflict_theOwnChangesJoinThoseOfTheOtherPage_orAreDropped() {
    String name = "E2E Loadout Conflict " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(USERNAME, PASSWORD, name);
    try (BrowserContext context = context(DESKTOP_WIDTH, DESKTOP_HEIGHT)) {
      Page page = context.newPage();
      try {
        open(page, shipId);
        create(page, "Eskorte");
        Page other = context.newPage();
        E2eSupport.navigate(other, page.url());

        openSlot(page, 0).getByTestId("loadout-slot-empty").click();
        assertThat(slot(page, 0)).containsText("Leer");
        emptyFirstMissileAndSave(other);

        page.getByTestId("loadout-draft-save").click();
        assertThat(page.getByTestId("loadout-conflict")).containsText("Rakete");
        assertThat(slot(page, 0)).containsText("Leer");

        page.getByTestId("loadout-draft-rebase").click();
        assertThat(page.getByTestId("loadout-conflict")).hasCount(0);
        assertThat(slot(page, 0)).containsText("Leer");
        assertThat(slot(page, 1)).containsText("Leer");
        page.getByTestId("loadout-draft-save").click();
        assertThat(page.getByTestId("loadout-draft")).isHidden();

        E2eSupport.navigate(other, page.url());
        assertThat(slot(other, 0)).containsText("Leer");
        assertThat(slot(other, 1)).containsText("Leer");

        openSlot(page, 0).getByTestId("loadout-slot-reset").click();
        assertThat(slot(page, 0)).containsText("Repeater");
        openSlot(other, 1).getByTestId("loadout-slot-reset").click();
        assertThat(slot(other, 1)).not().containsText("Leer");
        other.getByTestId("loadout-draft-save").click();
        assertThat(other.getByTestId("loadout-draft")).isHidden();
        page.getByTestId("loadout-draft-save").click();
        page.getByTestId("loadout-conflict-drop").click();
        assertThat(page.getByTestId("loadout-draft")).isHidden();
        assertThat(slot(page, 0)).containsText("Leer");
        assertThat(slot(page, 1)).not().containsText("Leer");
        page.reload();
        assertThat(slot(page, 0)).containsText("Leer");
        assertThat(slot(page, 1)).not().containsText("Leer");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "ship-loadouts-conflict");
        throw failure;
      }
    }
  }

  private static void emptyFirstMissileAndSave(Page page) {
    openSlot(page, 1).getByTestId("loadout-slot-empty").click();
    assertThat(slot(page, 1)).containsText("Leer");
    page.getByTestId("loadout-draft-save").click();
    assertThat(page.getByTestId("loadout-draft")).isHidden();
  }

  private static Locator firedByOwnGroup(Locator slot) {
    return slot.locator("[data-assignment='OWN_GROUP'][aria-pressed='true']");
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

  private static void assertCurrentTabInView(Page page) {
    await()
        .atMost(SETTLED)
        .untilAsserted(
            () -> assertEquals("", page.getByTestId("loadout-tabs").evaluate(TAB_STRIP_FAULT)));
  }
}

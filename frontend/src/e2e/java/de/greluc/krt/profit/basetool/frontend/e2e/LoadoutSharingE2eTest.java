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
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.assertChipsInside;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.assertNoSidewaysScroll;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.confirm;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.create;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.openMore;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.openSlot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.press;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.saveName;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.slot;
import static de.greluc.krt.profit.basetool.frontend.e2e.LoadoutPageActions.unfold;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;
import java.nio.file.Path;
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
 * What others see of a member's loadout: a share by code, which an administrator can end
 * (REQ-LOADOUT-037 to REQ-LOADOUT-041), and the loadout chosen for a mission (REQ-MISSION-039,
 * REQ-MISSION-040). A private note stays with its owner (REQ-LOADOUT-033).
 */
@Tag("e2e")
@Tag("browser-sensitive")
@EnabledIf("seedsTheStack")
class LoadoutSharingE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String ADMIN = System.getProperty("e2e.username", "test-admin");
  private static final String ADMIN_PASSWORD = System.getProperty("e2e.password", "test-admin-pw");
  private static final String MEMBER = "test-member";
  private static final String MEMBER_PASSWORD = "test-member-pw";
  private static final String PARTICIPANT = "test-order-reader";
  private static final String PARTICIPANT_PASSWORD = "test-order-reader-pw";
  private static final int DESKTOP_WIDTH = 1280;
  private static final int PHONE_WIDTH = 360;
  private static final int HEIGHT = 812;
  private static final String NOSE_GUN = "hardpoint_weapon_nose";
  private static final String TURRET = "hardpoint_turret";
  private static final String TURRET_GUN = "hardpoint_turret/hardpoint_gun";
  private static final String EMPTY = "loadout-slot-empty";
  private static final Pattern TAKEN_OVER =
      Pattern.compile(".*/hangar/ships/[0-9a-f-]{36}/loadouts\\?loadout=[0-9a-f-]{36}$");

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

  /** Launches the browser and makes the three users members of one squadron. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(ADMIN, ADMIN_PASSWORD);
    for (String member : new String[] {memberId(), participantId()}) {
      seeder.assignStaffelMembership(
          ADMIN, ADMIN_PASSWORD, member, BackendSeeder.IRIDIUM_SQUADRON_ID, false, false);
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

  @Test
  void aSharedLoadout_isTakenOverComparedAndFollowed_untilAnAdministratorEndsIt() {
    String name = "E2E Share " + UUID.randomUUID().toString().substring(0, 8);
    String shipTypeId = seeder.seedShipTypeWithSlots(name);
    String shipId = seeder.seedShip(MEMBER, MEMBER_PASSWORD, name, shipTypeId, "LTI");
    seeder.seedShip(ADMIN, ADMIN_PASSWORD, name + " Copy", shipTypeId, "LTI");
    try (BrowserContext owner = context(MEMBER, MEMBER_PASSWORD, DESKTOP_WIDTH);
        BrowserContext reader = context(ADMIN, ADMIN_PASSWORD, DESKTOP_WIDTH)) {
      Page editor = owner.newPage();
      Page shared = reader.newPage();
      try {
        openLoadouts(editor, shipId);
        create(editor, "Eskorte");
        openSlot(editor, 0).getByTestId("loadout-slot-empty").click();
        editor.getByTestId("loadout-draft-save").click();
        assertThat(editor.getByTestId("loadout-draft")).isHidden();
        openMore(editor, "loadout-share-open");
        confirm(editor);
        String link =
            STACK.baseUrl() + editor.getByTestId("loadout-share-link").getAttribute("href");

        E2eSupport.navigate(shared, link);
        shared.evaluate("window.__krtNoReload = true;");
        assertThat(shared.getByTestId("shared-loadout-name")).hasText("Eskorte");
        assertThat(shared.getByTestId("shared-loadout-quality")).isVisible();
        assertThat(shared.getByTestId("loadout-basis")).hasValue("DEFAULT");
        shared.getByTestId("loadout-basis").selectOption("");
        assertThat(shared.getByTestId("loadout-basis-unavailable")).hasCount(0);
        assertThat(shared.getByTestId("loadout-basis")).isFocused();

        takeOver(shared, "Kopie");
        assertThat(slot(shared, 0)).containsText("Leer");
        E2eSupport.navigate(shared, link);
        shared.evaluate("window.__krtNoReload = true;");
        String own =
            shared
                .getByTestId("loadout-basis")
                .locator("option")
                .filter(new Locator.FilterOptions().setHasText("Kopie (" + name + " Copy)"))
                .getAttribute("value");
        shared.getByTestId("loadout-basis").selectOption(own);
        assertThat(shared.getByTestId("loadout-basis-assignment")).isVisible();
        // A change waits behind a button while the reader's focus is inside the share.
        assertThat(shared.getByTestId("loadout-basis")).isFocused();
        shared.getByTestId("loadout-basis").blur();
        E2eSupport.awaitRoomOf(shared.getByTestId("shared-loadout"));

        openMore(editor, "loadout-label-open");
        saveName(editor, "Geleitschutz");
        assertThat(shared.getByTestId("shared-loadout-name")).hasText("Geleitschutz");
        assertThat(shared.getByTestId("loadout-basis")).hasValue(own);
        E2eSupport.capture(shared, "loadout-share");

        editor.evaluate("window.__krtNoReload = true;");
        E2eSupport.awaitRoomOf(editor.getByTestId("loadout-editor"));
        endShareInMemberHangar(reader.newPage(), name);
        assertThat(shared.getByTestId("shared-loadout-lost")).isVisible();
        // The closed dialog gave the focus back to the editor, so the change waits behind a button.
        editor.locator("#krt-livesync-pill").click();
        assertThat(editor.getByTestId("loadout-shared")).hasCount(0);
        assertEquals(
            Boolean.TRUE,
            editor.evaluate("window.__krtNoReload === true"),
            "the owner's page must not reload");
        assertEquals(
            Boolean.TRUE,
            shared.evaluate("window.__krtNoReload === true"),
            "the shared page must not reload");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(editor, "loadout-share-owner");
        E2eSupport.dump(shared, "loadout-share");
        throw failure;
      }
    }
  }

  @Test
  void onAPhone_aSharedLoadoutFitsTheScreen_withItsValuesOpen() {
    String name = "E2E Share Phone " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(ADMIN, ADMIN_PASSWORD, name);
    try (BrowserContext context = context(ADMIN, ADMIN_PASSWORD, PHONE_WIDTH)) {
      Page page = context.newPage();
      try {
        openLoadouts(page, shipId);
        create(page, "Eskorte");
        openMore(page, "loadout-share-open");
        confirm(page);
        page.getByTestId("loadout-share-link").click();
        assertThat(page.getByTestId("shared-loadout-name")).hasText("Eskorte");
        // The values bar only listens once the modules of the opened page have run.
        page.waitForLoadState();
        assertNoSidewaysScroll(page);

        page.getByTestId("loadout-values-toggle").click();
        page.getByTestId("loadout-basis").selectOption("");
        assertThat(page.getByTestId("loadout-basis")).isFocused();
        assertThat(page.getByTestId("loadout-values-toggle")).hasAttribute("aria-expanded", "true");
        assertNoSidewaysScroll(page);
        E2eSupport.capture(page, "loadout-share-phone");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "loadout-share-phone");
        throw failure;
      }
    }
  }

  @Test
  void onAPhone_theOwnerEndsTheShareByKeyboard_andTheOpenPageLosesIt() {
    String name = "E2E Share End " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(MEMBER, MEMBER_PASSWORD, name);
    try (BrowserContext owner = context(MEMBER, MEMBER_PASSWORD, PHONE_WIDTH);
        BrowserContext reader = context(ADMIN, ADMIN_PASSWORD, PHONE_WIDTH)) {
      Page editor = owner.newPage();
      Page shared = reader.newPage();
      try {
        openLoadouts(editor, shipId);
        create(editor, "Eskorte");
        press(editor, editor.getByTestId("loadout-editor").getByTestId("overflow-menu-toggle"));
        press(editor, editor.getByTestId("loadout-share-open"));
        press(editor, editor.locator(".krt-confirm-overlay .krt-confirm-ok"));
        String link =
            STACK.baseUrl() + editor.getByTestId("loadout-share-link").getAttribute("href");
        E2eSupport.navigate(shared, link);
        shared.evaluate("window.__krtNoReload = true;");
        assertThat(shared.getByTestId("shared-loadout-name")).hasText("Eskorte");
        E2eSupport.awaitRoomOf(shared.getByTestId("shared-loadout"));

        press(editor, editor.getByTestId("loadout-share-end"));
        press(editor, editor.locator(".krt-confirm-overlay .krt-confirm-ok"));
        assertThat(editor.getByTestId("loadout-shared")).hasCount(0);
        assertThat(shared.getByTestId("shared-loadout-lost")).isVisible();
        assertThat(shared.getByTestId("shared-loadout-name")).hasCount(0);
        assertEquals(
            Boolean.TRUE,
            shared.evaluate("window.__krtNoReload === true"),
            "the shared page must not reload");
        assertNoSidewaysScroll(shared);
        E2eSupport.capture(shared, "loadout-share-lost-phone");
        E2eSupport.navigate(shared, link);
        assertThat(shared.getByTestId("shared-loadout-lost")).isVisible();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(editor, "loadout-share-end-owner");
        E2eSupport.dump(shared, "loadout-share-end");
        throw failure;
      }
    }
  }

  @Test
  void onAPhone_theWindowListsOnlyWhatDeviates_byKeyboard() {
    String name = "E2E Window " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seedShipWithATurret(name);
    String loadout =
        JsonParser.parseString(
                seeder.postBody(
                    MEMBER,
                    MEMBER_PASSWORD,
                    "/api/v1/loadouts/ships/" + shipId,
                    "{\"name\":\"Eskorte\"}"))
            .getAsJsonObject()
            .get("id")
            .getAsString();
    try (BrowserContext owner = context(MEMBER, MEMBER_PASSWORD, DESKTOP_WIDTH);
        BrowserContext reader = context(ADMIN, ADMIN_PASSWORD, PHONE_WIDTH)) {
      Page editor = owner.newPage();
      Page window = reader.newPage();
      try {
        E2eSupport.navigate(
            editor, STACK.baseUrl() + "/hangar/ships/" + shipId + "/loadouts?loadout=" + loadout);
        press(editor, unfold(editor, editorSlot(editor, TURRET_GUN)).getByTestId(EMPTY));
        assertThat(editorSlot(editor, TURRET_GUN)).containsText("Leer");
        press(editor, editor.getByTestId("loadout-draft-save"));
        assertThat(editor.getByTestId("loadout-draft")).isHidden();

        E2eSupport.navigate(window, STACK.baseUrl() + "/admin/members/" + memberId() + "/hangar");
        press(
            window,
            window
                .locator("tr")
                .filter(new Locator.FilterOptions().setHasText(name))
                .getByTestId("member-loadouts-open"));
        assertThat(windowRow(window, TURRET)).isVisible();
        assertThat(windowRow(window, TURRET_GUN)).containsText("Leer");
        assertThat(windowRow(window, NOSE_GUN)).isVisible();
        Locator onlyDeviations = window.getByTestId("loadout-only-deviations");
        assertThat(onlyDeviations).not().isChecked();

        onlyDeviations.focus();
        window.keyboard().press("Space");
        assertThat(onlyDeviations).isChecked();
        assertThat(windowRow(window, TURRET_GUN)).isVisible();
        assertThat(windowRow(window, TURRET)).isVisible();
        assertThat(windowRow(window, NOSE_GUN)).isHidden();
        assertNoSidewaysScroll(window);
        E2eSupport.capture(window, "loadout-window-deviations-phone");

        window.keyboard().press("Space");
        assertThat(windowRow(window, NOSE_GUN)).isVisible();
        window.keyboard().press("Escape");
        assertThat(window.getByTestId("loadout-window-facts")).isHidden();
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(editor, "loadout-window-owner");
        E2eSupport.dump(window, "loadout-window-deviations");
        throw failure;
      }
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {PHONE_WIDTH, DESKTOP_WIDTH})
  void aPrivateNote_isSavedByItself_andSurvivesAReload(int width) {
    String name = "E2E Note " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(ADMIN, ADMIN_PASSWORD, name);
    try (BrowserContext context = context(ADMIN, ADMIN_PASSWORD, width)) {
      Page page = context.newPage();
      try {
        openLoadouts(page, shipId);
        create(page, "Eskorte");
        openSlot(page, 0).getByTestId("loadout-note").fill("Erst Schilde");
        openSlot(page, 0).getByTestId("loadout-note-save").click();
        assertThat(slot(page, 0).getByTestId("loadout-noted")).isVisible();
        assertThat(page.getByTestId("loadout-draft")).isHidden();

        page.reload();
        assertThat(openSlot(page, 0).getByTestId("loadout-note")).hasValue("Erst Schilde");
        assertNoSidewaysScroll(page);

        press(page, openSlot(page, 0).getByTestId("loadout-note-delete"));
        press(page, page.locator(".krt-confirm-overlay .krt-confirm-ok"));
        assertThat(slot(page, 0).getByTestId("loadout-noted")).hasCount(0);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "loadout-note");
        throw failure;
      }
    }
  }

  @Test
  void theOwnerChoosesTheLoadoutForAMission_andAParticipantSeesItsPartsOnly() {
    String name = "E2E Mission Loadout " + UUID.randomUUID().toString().substring(0, 8);
    String shipId = seeder.seedShipWithSlots(MEMBER, MEMBER_PASSWORD, name);
    String missionId = seeder.createMission(ADMIN, ADMIN_PASSWORD, name, false);
    for (String participant : new String[] {memberId(), participantId()}) {
      seeder.addRegisteredParticipant(ADMIN, ADMIN_PASSWORD, missionId, participant);
    }
    seeder.postBody(
        ADMIN,
        ADMIN_PASSWORD,
        "/api/v1/missions/" + missionId + "/units",
        "{\"name\":\"Falke\",\"shipId\":\"" + shipId + "\"}");
    try (BrowserContext owner = context(MEMBER, MEMBER_PASSWORD, DESKTOP_WIDTH);
        BrowserContext reader = context(PARTICIPANT, PARTICIPANT_PASSWORD, DESKTOP_WIDTH)) {
      Page mission = owner.newPage();
      Page other = reader.newPage();
      try {
        openLoadouts(mission, shipId);
        create(mission, "Eskorte");
        openMissionLoadouts(other, missionId);
        assertThat(other.getByTestId("mission-loadout-row")).containsText("Kein aktives Loadout");
        assertThat(other.getByTestId("mission-loadout-choice")).hasCount(0);
        E2eSupport.awaitRooms(other, "mission-loadouts:" + missionId);

        openMissionLoadouts(mission, missionId);
        mission.locator("#tab-crew").click();
        Locator choice = mission.getByTestId("mission-loadout-choice");
        choice.selectOption(new SelectOption().setLabel("Eskorte"));
        assertThat(other.getByTestId("mission-loadout-row"))
            .not()
            .containsText("Kein aktives Loadout");
        assertThat(choice.locator("option:checked")).hasText("Eskorte");

        other.setViewportSize(PHONE_WIDTH, HEIGHT);
        assertThat(other.getByTestId("mission-loadout-row")).containsText("Unvollständig");
        assertChipsInside(other.getByTestId("mission-loadout-row"));
        E2eSupport.capture(other, "mission-loadout-phone");
        other.setViewportSize(DESKTOP_WIDTH, HEIGHT);

        other.getByTestId("mission-loadout-row").getByRole(AriaRole.BUTTON).click();
        assertThat(other.getByTestId("loadout-window")).containsText(name + " Repeater");
        assertThat(other.getByTestId("loadout-window")).not().containsText("Eskorte");
        E2eSupport.capture(other, "mission-loadout-window");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(mission, "mission-loadout-owner");
        E2eSupport.dump(other, "mission-loadout");
        throw failure;
      }
    }
  }

  private static String seedShipWithATurret(String name) {
    String shipTypeId = seeder.seedListedShipType(name + " Type");
    String gun = seeder.seedLoadoutPart(name + " Repeater", "WeaponGun", "Gun");
    seeder.seedLoadoutPort(shipTypeId, 0, NOSE_GUN, "WeaponGun", gun);
    String turret =
        seeder.seedLoadoutPort(
            shipTypeId,
            1,
            TURRET,
            "Turret",
            seeder.seedLoadoutPart(name + " Turret", "Turret", "GunTurret"));
    seeder.seedLoadoutPortBelow(turret, "hardpoint_gun", "WeaponGun", gun);
    return seeder.seedShip(MEMBER, MEMBER_PASSWORD, name, shipTypeId, "LTI");
  }

  private static Locator editorSlot(Page page, String path) {
    return page.locator("details[data-testid='loadout-slot'][data-slot='" + path + "']");
  }

  private static Locator windowRow(Page page, String path) {
    return page.getByTestId("loadout-window")
        .locator("[data-testid='loadout-row'][data-slot='" + path + "']");
  }

  private static String memberId() {
    return seeder.getUserId(MEMBER, MEMBER_PASSWORD);
  }

  private static String participantId() {
    return seeder.getUserId(PARTICIPANT, PARTICIPANT_PASSWORD);
  }

  private static void takeOver(Page shared, String name) {
    shared.getByTestId("loadout-take-over-open").click();
    assertThat(shared.getByTestId("loadout-take-over-name")).hasValue("Eskorte");
    shared.getByTestId("loadout-take-over-name").fill(name);
    shared.getByTestId("loadout-take-over-submit").click();
    assertThat(shared).hasURL(TAKEN_OVER);
  }

  private static void endShareInMemberHangar(Page page, String shipName) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/admin/members/" + memberId() + "/hangar");
    page.locator("tr")
        .filter(new Locator.FilterOptions().setHasText(shipName))
        .getByTestId("member-loadouts-open")
        .click();
    assertThat(page.getByTestId("loadout-window-shared")).isVisible();
    page.getByTestId("member-share-end").click();
    confirm(page);
    assertThat(page.getByTestId("loadout-window-shared")).hasCount(0);
    assertThat(page.getByTestId("loadout-window-facts")).isVisible();
  }

  private static void openLoadouts(Page page, String shipId) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/hangar/ships/" + shipId + "/loadouts");
    assertThat(page.getByTestId("loadout-tabs")).isVisible();
  }

  private static void openMissionLoadouts(Page page, String missionId) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/missions/" + missionId);
    page.locator("#tab-loadouts").click();
    assertThat(page.getByTestId("mission-loadout-row")).isVisible();
  }

  private static BrowserContext context(String username, String password, int width) {
    Path storageState =
        E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), username, password);
    return browser.newContext(
        new Browser.NewContextOptions()
            .setIgnoreHTTPSErrors(true)
            .setViewportSize(width, HEIGHT)
            .setStorageStatePath(storageState));
  }
}

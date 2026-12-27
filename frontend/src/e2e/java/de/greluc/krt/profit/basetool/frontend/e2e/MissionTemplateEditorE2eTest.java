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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.SelectOption;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** Exercises template authoring, shared updates and application in the browser. */
@Tag("e2e")
@Tag("browser-sensitive")
class MissionTemplateEditorE2eTest {

  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = "test-admin";
  private static final String PASSWORD = "test-admin-pw";

  /**
   * Creates a template and observes the shared list refresh while another editor stays open; the
   * keyboard then cancels the deletion on the question's cancel button before a click confirms it.
   */
  @Test
  void createRefreshesThePeerListWithoutReplacingItsOpenEditor() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    new BackendSeeder().ensureIridiumMembership(USERNAME, PASSWORD);
    String name = "E2E template " + UUID.randomUUID();
    String draft = "Unsaved template";
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext writerContext = browser.newContext(options);
          BrowserContext peerContext = browser.newContext(options)) {
        Page writer = writerContext.newPage();
        Page peer = peerContext.newPage();
        try {
          E2eSupport.navigate(writer, STACK.baseUrl() + "/missions");
          writer.getByTestId("page-tabs").locator("a[href='/mission-templates']").click();
          E2eSupport.navigate(peer, STACK.baseUrl() + "/mission-templates");
          String topic =
              "mission-templates:" + peer.locator("#mission-template-scope").inputValue();
          peer.waitForFunction(
              "topic => window.krtLiveSync?.subscribedTopics().includes(topic)", topic);

          peer.getByTestId("mission-template-create").click();
          peer.locator("#mission-template-name").fill(draft);
          peer.evaluate("window.__krtNoReload = true");

          assertThat(writer.getByTestId("mission-template-create")).isVisible();
          writer.waitForLoadState();
          writer.getByTestId("mission-template-create").click();
          writer.locator("#mission-template-name").fill(name);
          writer.getByTestId("mission-template-save").click();

          Locator results = peer.locator("#mission-template-list");
          assertThat(results.getByText(name)).hasCount(1);
          assertThat(peer.locator("#mission-template-name")).hasValue(draft);
          assertEquals(Boolean.TRUE, peer.evaluate("window.__krtNoReload === true"));
          assertThat(writer.locator("#mission-template-editor")).isHidden();

          writer.getByTestId("mission-template-create").click();
          writer.locator("#mission-template-name").fill(name);
          writer.getByTestId("mission-template-save").click();
          assertThat(writer.locator("#mission-template-name-error")).isVisible();
          assertThat(writer.locator("#mission-template-name")).hasValue(name);
          writer.locator("[data-template-cancel]").click();
          writer.locator(".krt-confirm-ok").click();

          writer
              .getByRole(AriaRole.ROW)
              .filter(new Locator.FilterOptions().setHasText(name))
              .locator("[data-template-edit]")
              .click();
          Locator objectives = writer.locator("[data-template-rows='objectives']");
          Locator titles = objectives.locator("input[name='title']");
          Locator objectiveCount = writer.locator("[data-template-count='objectives']");
          assertThat(writer.locator("[data-template-parts-empty]")).isVisible();
          assertThat(writer.locator("[data-template-part='objectives']")).isHidden();
          writer.locator("[data-template-part-add='objectives']").click();
          assertThat(writer.locator("[data-template-part-add='objectives']")).isHidden();
          assertThat(writer.locator("[data-template-parts-empty]")).isHidden();
          titles.first().fill("Rally at the jump point");
          assertThat(objectiveCount).hasText("1");
          writer.locator("[data-template-add='objectives']").click();
          assertThat(objectiveCount).hasText("2");
          Locator scout = objectives.locator("[data-planning-row]").last();
          Locator scoutTitle = scout.locator("input[name='title']");
          scoutTitle.fill("Scout ahead");
          assertThat(scout.getByTestId("reorder-up"))
              .hasAttribute("aria-label", java.util.regex.Pattern.compile(".*Scout ahead.*"));
          scoutTitle.press("Alt+ArrowUp");
          assertThat(titles.first()).hasValue("Scout ahead");
          assertThat(titles.first()).isFocused();
          assertThat(objectives.getByTestId("reorder-up").first())
              .hasAttribute("aria-disabled", "true");
          assertThat(writer.locator("#mission-template-form").getByTestId("reorder-live"))
              .containsText("Scout ahead");
          writer.locator("[data-template-part-add='steps']").click();
          writer.locator("[data-template-rows='steps'] input[name='title']").fill("Hold");
          writer.locator("[data-template-part-add='units']").click();
          writer.locator("[data-template-rows='units'] input[name='name']").fill("Scout");
          assertResponsiveLayout(writer, objectives.locator("[data-planning-row]").first());
          writer.getByTestId("mission-template-save").click();
          assertThat(writer.locator("#mission-template-editor")).isHidden();
          writer
              .getByRole(AriaRole.ROW)
              .filter(new Locator.FilterOptions().setHasText(name))
              .locator("[data-template-edit]")
              .click();
          // A closed editor keeps its rows, so only an open one shows the loaded template.
          assertThat(writer.locator("#mission-template-editor")).isVisible();
          assertThat(titles.first()).hasValue("Scout ahead");
          assertThat(titles.last()).hasValue("Rally at the jump point");

          Locator delete = writer.locator("[data-template-delete]");
          delete.press("Enter");
          assertThat(writer.locator(".krt-confirm-cancel")).isFocused();
          writer.keyboard().press("Enter");
          assertThat(writer.locator(".krt-confirm-overlay")).hasCount(0);
          assertThat(delete).isFocused();
          assertThat(results.getByText(name)).hasCount(1);

          delete.press("Enter");
          assertThat(writer.locator(".krt-confirm-cancel")).isFocused();
          writer.keyboard().press("Tab");
          assertThat(writer.locator(".krt-confirm-ok")).isFocused();
          writer.keyboard().press("Enter");
          assertThat(results.getByText(name)).hasCount(0);
          assertThat(peer.locator("#mission-template-name")).hasValue(draft);
        } catch (RuntimeException | AssertionError failure) {
          E2eSupport.dump(writer, "mission-template-writer");
          E2eSupport.dump(peer, "mission-template-peer");
          throw failure;
        }
      }
    }
  }

  /** Brings a half-built new template back after a reload, with its parts and rows (REQ-FE-041). */
  @Test
  void reloadOffersTheTemplateDraftBackWithItsPartsAndRows() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    new BackendSeeder().ensureIridiumMembership(USERNAME, PASSWORD);
    String name = "E2E template draft " + UUID.randomUUID();
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext context = browser.newContext(options)) {
        Page page = context.newPage();
        page.onDialog(dialog -> dialog.accept());
        Locator editor = page.locator("#mission-template-editor");
        Locator offer = editor.getByTestId("draft-offer");
        Locator objectiveTitles =
            editor.locator("[data-template-rows='objectives'] [name='title']");
        Locator unit = editor.locator("[data-template-rows='units'] [data-planning-row]");
        try {
          E2eSupport.navigate(page, STACK.baseUrl() + "/mission-templates");
          page.getByTestId("mission-template-create").click();
          assertThat(offer).isHidden();
          editor.locator("#mission-template-name").fill(name);
          editor.locator("[data-template-part-add='description']").click();
          editor.locator("textarea[name='description']").fill("Drafted briefing");
          editor.locator("[data-template-part-add='schedule']").click();
          editor.locator("input[name='plannedStartTime']").fill("20:00");
          editor.locator("[data-template-part-add='objectives']").click();
          objectiveTitles.first().fill("Rally");
          editor.locator("[data-template-add='objectives']").click();
          objectiveTitles.last().fill("Scout ahead");
          editor.locator("[data-template-part-add='units']").click();
          unit.locator("[name='name']").fill("Scout");
          unit.locator("[name='note']").fill("Check landing zone");
          unit.locator("[name='highValueUnit']").check();
          page.waitForFunction(
              "() => Object.keys(sessionStorage).some((k) => k.startsWith('krt-draft:')"
                  + " && k.includes('mission-template-create')"
                  + " && sessionStorage.getItem(k).includes('Scout ahead')"
                  + " && sessionStorage.getItem(k).includes('\"highValueUnit\":true'))");

          page.reload();
          page.waitForLoadState();
          assertThat(editor).isVisible();
          assertThat(offer).isVisible();
          assertThat(editor.locator("#mission-template-name")).hasValue("");
          assertThat(editor.locator("[data-template-part='objectives']")).isHidden();
          editor.getByTestId("draft-restore").click();

          assertThat(offer).isHidden();
          assertThat(editor.locator("#mission-template-name")).hasValue(name);
          assertThat(editor.locator("[data-template-part='description']")).isVisible();
          assertThat(editor.locator("textarea[name='description']")).hasValue("Drafted briefing");
          assertThat(editor.locator("input[name='plannedStartTime']")).hasValue("20:00");
          assertThat(editor.locator("[data-template-part='meetingPoint']")).isHidden();
          assertThat(editor.locator("[data-template-part-add='objectives']")).isHidden();
          assertThat(objectiveTitles).hasCount(2);
          assertThat(objectiveTitles.first()).hasValue("Rally");
          assertThat(objectiveTitles.last()).hasValue("Scout ahead");
          assertThat(editor.locator("[data-template-count='objectives']")).hasText("2");
          assertThat(unit.locator("[name='name']")).hasValue("Scout");
          assertThat(unit.locator("[name='note']")).hasValue("Check landing zone");
          assertThat(unit.locator("[name='highValueUnit']")).isChecked();

          editor.getByTestId("mission-template-save").click();
          assertThat(editor).isHidden();
          Object left =
              page.evaluate(
                  "() => Object.keys(sessionStorage).filter((k) =>"
                      + " k.startsWith('krt-draft:')).length");
          assertEquals(0, ((Number) left).intValue());

          page.getByRole(AriaRole.ROW)
              .filter(new Locator.FilterOptions().setHasText(name))
              .locator("[data-template-edit]")
              .click();
          assertThat(objectiveTitles.first()).hasValue("Rally");
          assertThat(offer).isHidden();
          editor.locator("[data-template-delete]").click();
          page.locator(".krt-confirm-ok").click();
          assertThat(page.locator("#mission-template-list").getByText(name)).hasCount(0);
        } catch (RuntimeException | AssertionError failure) {
          E2eSupport.dump(page, "mission-template-draft");
          throw failure;
        }
      }
    }
  }

  /** Applies, reapplies and detaches a revision while keeping the planner's open draft. */
  @Test
  void applyingATemplateKeepsTheOpenCreateDraft() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    var seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    String iridium = "00000000-0000-0000-0000-000000000001";
    String adminUserId = seeder.getUserId(USERNAME, PASSWORD);
    String suffix = UUID.randomUUID().toString();
    String template = "E2E application " + suffix;
    String mission = "E2E planned " + suffix;
    String operation = seeder.createOperation(USERNAME, PASSWORD, "E2E operation " + suffix);
    String secondOwner =
        seeder.createSquadron(USERNAME, PASSWORD, "E2E template " + suffix, suffix.substring(0, 6));
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext editorContext = browser.newContext(options);
          BrowserContext plannerContext = browser.newContext(options)) {
        Page editor = editorContext.newPage();
        Page planner = plannerContext.newPage();
        E2eSupport.navigate(editor, STACK.baseUrl() + "/mission-templates");
        editor.locator("#mission-template-scope").selectOption(iridium);
        editor.getByTestId("mission-template-create").click();
        editor.locator("#mission-template-name").fill(template);
        editor.locator("[data-template-part-add='schedule']").click();
        editor.locator("input[name='plannedStartTime']").fill("20:00");
        editor.locator("input[name='plannedEndTime']").fill("01:00");
        editor.locator("[data-template-part-add='meetingPoint']").click();
        editor.locator("input[name='meetingPoint']").fill("Port Olisar");
        editor.locator("[data-template-part-add='objectives']").click();
        editor.locator("[data-template-rows='objectives'] input").fill("Rally");
        editor.locator("[data-template-part-add='steps']").click();
        editor.locator("[data-template-rows='steps'] input[name='title']").fill("Hold");
        editor.locator("[data-template-part-add='units']").click();
        editor.locator("[data-template-rows='units'] input[name='name']").fill("Scout");
        editor.getByTestId("mission-template-save").click();
        assertThat(editor.locator("#mission-template-editor")).isHidden();

        seeder.assignTwoStaffelMemberships(USERNAME, PASSWORD, adminUserId, iridium, secondOwner);
        E2eSupport.navigate(planner, STACK.baseUrl() + "/missions/new?operationId=" + operation);
        Locator owner = planner.locator("#owningOrgUnitId");
        owner.selectOption(iridium);
        assertThat(planner.locator("#mission-operation")).hasValue(operation);
        planner.getByTestId("mission-name-input").fill(mission);
        planner
            .getByTestId("mission-start-date")
            .fill(java.time.LocalDate.now().plusDays(7).toString());
        planner.getByTestId("mission-start-time").fill("12:00");
        Locator addGoal = planner.locator("#mission-create-objective-add");
        Locator goals = planner.locator("#mission-create-objective-list");
        addGoal.click();
        Locator goal = goals.locator(".ae-title").first();
        goal.fill("Manual");
        addGoal.click();
        goals.locator(".ae-title").last().fill("Manual first");
        goals.getByTestId("reorder-up").last().click();
        assertThat(goal).hasValue("Manual first");
        Locator select = planner.locator("#mission-create-template-select");
        assertThat(
                select.locator("option").filter(new Locator.FilterOptions().setHasText(template)))
            .hasCount(1);
        Locator dialog = planner.locator("#mission-template-apply-modal");
        Locator applySubmit = planner.getByTestId("mission-template-apply-submit");
        select.selectOption(new SelectOption().setLabel(template));
        assertThat(dialog.locator("[data-apply-part='objectives'] [data-apply-replaces]"))
            .isVisible();
        assertThat(dialog.locator("[data-apply-part='description']")).isHidden();
        dialog.locator("[data-modal-dismiss]").click();
        assertThat(goal).hasValue("Manual first");
        assertThat(select).hasValue("");

        select.selectOption(new SelectOption().setLabel(template));
        dialog.locator("[data-apply-part='units'] input").uncheck();
        applySubmit.click();
        assertThat(goal).hasValue("Rally");
        assertThat(planner.locator("#mission-create-step-list .ae-title")).hasValue("Hold");
        assertThat(planner.locator("#mission-create-unit-list [data-planning-row]")).hasCount(0);
        assertThat(planner.locator("#mission-meeting-point")).hasValue("Port Olisar");
        assertThat(planner.getByTestId("mission-start-time")).hasValue("20:00");
        Locator end = planner.locator("#plannedEndTime").locator("xpath=..");
        assertThat(end.locator(".date-part"))
            .hasValue(java.time.LocalDate.now().plusDays(8).toString());
        assertThat(end.locator(".time-part")).hasValue("01:00");

        select.selectOption("");
        select.selectOption(new SelectOption().setLabel(template));
        assertThat(dialog.locator("[data-apply-part='units'] [data-apply-replaces]")).isHidden();
        for (String part : new String[] {"schedule", "meetingPoint", "objectives", "steps"}) {
          dialog.locator("[data-apply-part='" + part + "'] input").uncheck();
        }
        applySubmit.click();
        Locator unit = planner.locator("#mission-create-unit-list [data-plan-field='name']");
        assertThat(unit).hasValue("Scout");
        assertThat(goal).hasValue("Rally");
        unit.fill("Pathfinder");

        Locator calendarLink = planner.locator("#mission-calendar-link");
        calendarLink.fill("http://example.invalid");
        assertEquals(422, E2eSupport.submitMissionDraft(planner));
        assertThat(planner.locator("[data-error-for='calendarLink']")).isVisible();
        assertThat(calendarLink).hasValue("http://example.invalid");
        assertThat(goal).hasValue("Rally");
        assertThat(unit).hasValue("Pathfinder");
        calendarLink.fill("");

        owner.selectOption(secondOwner);
        assertThat(
                select.locator("option").filter(new Locator.FilterOptions().setHasText(template)))
            .hasCount(0);
        assertThat(select).hasValue("");
        assertThat(goal).hasValue("Rally");
        assertThat(unit).hasValue("Pathfinder");
        assertThat(planner.getByTestId("mission-name-input")).hasValue(mission);
        owner.selectOption(iridium);
        select.selectOption(new SelectOption().setLabel(template));
        applySubmit.click();
        assertThat(unit).hasValue("Scout");
        unit.fill("Pathfinder");

        editor
            .getByRole(AriaRole.ROW)
            .filter(new Locator.FilterOptions().setHasText(template))
            .locator("[data-template-edit]")
            .click();
        editor.locator("[data-template-rows='objectives'] input").fill("Rally again");
        editor.getByTestId("mission-template-save").click();
        assertThat(editor.locator("#mission-template-editor")).isHidden();

        assertEquals(409, E2eSupport.submitMissionDraft(planner));
        Locator detach = planner.locator("#mission-create-template-detach");
        assertThat(detach).isVisible();
        assertThat(goal).hasValue("Rally");
        assertThat(unit).hasValue("Pathfinder");
        assertThat(planner.getByTestId("mission-name-input")).hasValue(mission);

        planner.locator("#mission-create-template-reapply").click();
        applySubmit.click();
        assertThat(goal).hasValue("Rally again");
        assertThat(unit).hasValue("Scout");
        unit.fill("Pathfinder");

        editor
            .getByRole(AriaRole.ROW)
            .filter(new Locator.FilterOptions().setHasText(template))
            .locator("[data-template-edit]")
            .click();
        editor.locator("[data-template-delete]").click();
        editor.locator(".krt-confirm-ok").click();
        assertThat(editor.getByText(template)).hasCount(0);

        assertEquals(409, E2eSupport.submitMissionDraft(planner));
        assertThat(detach).isVisible();
        detach.click();
        assertEquals(201, E2eSupport.submitMissionDraft(planner));
        planner.waitForURL(url -> url.contains("?tab=verw"));
        assertThat(planner.locator("#mission-objective-list .ae-title")).hasValue("Rally again");
        assertThat(planner.locator(".mission-unit-box .uname")).containsText("Pathfinder");
        assertThat(planner.locator("#mission-operation")).hasValue(operation);
        assertThat(planner.getByTestId("mission-name-input")).hasValue(mission);
      } finally {
        seeder.assignStaffelMembership(USERNAME, PASSWORD, adminUserId, iridium, false, false);
      }
    }
  }

  /**
   * Names a unit's type that left the game files with its chip in the editor, keeps it on save, and
   * creates a mission that takes the unit without the type and keeps its hint when a reload
   * restores the create draft (REQ-MISSION-035, REQ-MISSION-037, REQ-FE-041).
   */
  @Test
  void aUnitOfATypeMissionsRefuseKeepsItsTypeInTheTemplateAndEntersAMissionWithoutIt() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    var seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    String iridium = "00000000-0000-0000-0000-000000000001";
    String suffix = UUID.randomUUID().toString();
    String template = "E2E refused type " + suffix;
    String mission = "E2E without type " + suffix;
    String typeName = "E2E withdrawn ship " + suffix;
    String offered = seeder.findShipTypeIdByName(USERNAME, PASSWORD, "E2E Ship Type");
    assertNotNull(offered);
    String refused = seeder.seedListedShipType(typeName);
    seeder.seedEntity(
        USERNAME,
        PASSWORD,
        "/api/v1/mission-templates",
        """
        {"owningOrgUnitId":"%s","name":"%s","objectives":[],"steps":[],
         "units":[{"name":"Escort","shipTypeId":"%s"},
                  {"name":"Hauler","shipTypeId":"%s","note":"Cargo","highValueUnit":true,
                   "frequency":131.5}]}
        """
            .formatted(iridium, template, offered, refused));
    seeder.dropShipTypeFromGameFiles(refused);

    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext context = browser.newContext(options)) {
        Page page = context.newPage();
        page.onDialog(dialog -> dialog.accept());
        try {
          E2eSupport.navigate(page, STACK.baseUrl() + "/mission-templates");
          page.locator("#mission-template-scope").selectOption(iridium);
          page.getByRole(AriaRole.ROW)
              .filter(new Locator.FilterOptions().setHasText(template))
              .locator("[data-template-edit]")
              .click();
          Locator editor = page.locator("#mission-template-editor");
          Locator units = editor.locator("[data-template-rows='units'] li");
          Locator escortChip = units.nth(0).getByTestId("template-unit-ship-type-chip");
          Locator hauler = units.nth(1);
          Locator haulerType = hauler.locator("[name='shipTypeId']");
          Locator haulerChip = hauler.getByTestId("template-unit-ship-type-chip");
          String notInGame = editor.getAttribute("data-chip-not-in-game");
          assertThat(escortChip).isHidden();
          assertThat(haulerType).hasValue(refused);
          assertThat(haulerType.locator("option:checked")).hasText(typeName);
          assertThat(haulerChip).isVisible();
          assertThat(haulerChip).hasText(notInGame);
          haulerType.selectOption(offered);
          assertThat(haulerChip).isHidden();
          haulerType.selectOption(refused);
          assertThat(haulerChip).hasText(notInGame);
          editor.getByTestId("mission-template-save").click();
          assertThat(editor).isHidden();

          E2eSupport.navigate(page, STACK.baseUrl() + "/missions/new");
          page.getByTestId("mission-name-input").fill(mission);
          page.getByTestId("mission-start-date")
              .fill(java.time.LocalDate.now().plusDays(7).toString());
          page.getByTestId("mission-start-time").fill("12:00");
          Locator select = page.locator("#mission-create-template-select");
          select.selectOption(new SelectOption().setLabel(template));
          page.getByTestId("mission-template-apply-submit").click();
          Locator rows = page.locator("#mission-create-unit-list [data-planning-row]");
          Locator draft = rows.nth(1);
          String hint = select.getAttribute("data-unit-type-refused").replace("{0}", typeName);
          assertThat(rows).hasCount(2);
          assertThat(rows.nth(0).locator("[data-plan-field='shipTypeId']")).hasValue(offered);
          assertThat(rows.nth(0).getByTestId("mission-create-unit-type-refused")).isHidden();
          assertThat(draft.locator("[data-plan-field='name']")).hasValue("Hauler");
          assertThat(draft.locator("[data-plan-field='shipTypeId']")).hasValue("");
          assertThat(draft.locator("[data-plan-field='note']")).hasValue("Cargo");
          assertThat(draft.locator("[data-plan-field='highValueUnit']")).isChecked();
          assertThat(draft.getByTestId("mission-create-unit-type-refused")).hasText(hint);
          page.waitForFunction(
              "names => Object.keys(sessionStorage).some((k) => k.startsWith('krt-draft:')"
                  + " && k.includes('mission-create')"
                  + " && names.every((n) => sessionStorage.getItem(k).includes(n)))",
              List.of(mission, typeName));
          page.reload();
          page.waitForLoadState();
          page.getByTestId("draft-restore").click();
          assertThat(rows).hasCount(2);
          assertThat(rows.nth(0).getByTestId("mission-create-unit-type-refused")).isHidden();
          assertThat(draft.locator("[data-plan-field='shipTypeId']")).hasValue("");
          assertThat(draft.getByTestId("mission-create-unit-type-refused")).hasText(hint);
          assertEquals(201, E2eSupport.submitMissionDraft(page));
          page.waitForURL(url -> url.contains("?tab=verw"));
          assertThat(
                  page.locator(".mission-unit-box .uname")
                      .filter(new Locator.FilterOptions().setHasText("Hauler")))
              .not()
              .containsText(typeName);
        } catch (RuntimeException | AssertionError failure) {
          E2eSupport.dump(page, "mission-template-refused-type");
          throw failure;
        }
      }
    }
  }

  /** Starts with the plan of an operation-linked mission and saves it under a different owner. */
  @Test
  void saveAsTemplateCopiesPlanningFieldsToAnEditableIndependentDraft() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String sourceName = "Source mission " + suffix;
    String templateName = "Reusable plan " + suffix;
    String destination =
        seeder.createSquadron(USERNAME, PASSWORD, "Template destination " + suffix, "T" + suffix);
    String shipType = seeder.findShipTypeIdByName(USERNAME, PASSWORD, "E2E Ship Type");
    assertNotNull(shipType);
    String missionId = seedSourcePlan(seeder, suffix, sourceName, shipType);
    var source =
        JsonParser.parseString(seeder.getBody(USERNAME, PASSWORD, "/api/v1/missions/" + missionId))
            .getAsJsonObject();
    assertNotEquals(destination, source.getAsJsonObject("owningSquadron").get("id").getAsString());
    String missionUrl = STACK.baseUrl() + "/missions/" + missionId;

    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext context = browser.newContext(options)) {
        Page page = context.newPage();
        try {
          E2eSupport.navigate(page, missionUrl);
          page.getByTestId("mission-save-as-template").click();
          Locator editor = page.locator("#mission-template-editor");
          Locator name = editor.locator("#mission-template-name");
          assertThat(name).hasValue(sourceName);
          assertThat(editor.locator("[data-template-delete]")).isHidden();
          editor.locator("[data-template-cancel]").click();
          assertThat(editor).isHidden();
          assertEquals(0, readTemplates(seeder, destination).size());

          E2eSupport.navigate(page, missionUrl);
          page.getByTestId("mission-save-as-template").click();
          assertThat(name).hasValue(sourceName);
          assertThat(editor.locator("[data-template-part='visibility']")).isVisible();
          assertThat(editor.locator("#mission-template-internal")).not().isChecked();
          assertThat(editor.locator("input[name='plannedStartTime']"))
              .hasValue(Pattern.compile("^\\d{2}:\\d{2}$"));
          assertThat(editor.locator("[data-template-part='description']")).isHidden();
          assertThat(editor.locator("[data-template-rows='objectives'] input").nth(0))
              .hasValue("Survey wreck");
          assertThat(editor.locator("[data-template-rows='objectives'] select").nth(0))
              .hasValue("SECONDARY");
          assertThat(editor.locator("[data-template-rows='objectives'] input").nth(1))
              .hasValue("Recover cargo");
          assertThat(editor.locator("[data-template-rows='steps'] [name='meta']").nth(0))
              .hasValue("At 18:00");
          Locator unit = editor.locator("[data-template-rows='units'] li");
          assertThat(unit.locator("[name='shipTypeId']")).hasValue(shipType);
          assertThat(unit.locator("[name='highValueUnit']")).isChecked();
          assertThat(unit.locator("[name='frequency']")).hasValue(Pattern.compile("^127[.,]46$"));

          editor.locator("#mission-template-owner").selectOption(destination);
          name.fill(templateName);
          unit.locator("[name='note']").fill("Check alternate landing zone");
          page.evaluate("window.__krtNoReload = true");
          editor.getByTestId("mission-template-save").click();
          assertThat(editor).isHidden();
          assertThat(page.locator("#mission-template-list").getByText(templateName)).isVisible();
          assertEquals(Boolean.TRUE, page.evaluate("window.__krtNoReload === true"));

          JsonObject saved = readSavedTemplate(seeder, destination);
          assertEquals(templateName, saved.get("name").getAsString());
          assertEquals(destination, saved.get("owningOrgUnitId").getAsString());
          var objectives = saved.getAsJsonArray("objectives");
          assertEquals(
              "Survey wreck", objectives.get(0).getAsJsonObject().get("title").getAsString());
          assertEquals("PRIMARY", objectives.get(1).getAsJsonObject().get("kind").getAsString());
          var step = saved.getAsJsonArray("steps").get(0).getAsJsonObject();
          assertEquals(Set.of("title", "meta"), step.keySet());
          assertEquals("At 18:00", step.get("meta").getAsString());
          var slot = saved.getAsJsonArray("units").get(0).getAsJsonObject();
          assertEquals(
              Set.of("name", "shipTypeId", "note", "highValueUnit", "frequency"), slot.keySet());
          assertEquals("Check alternate landing zone", slot.get("note").getAsString());
          assertEquals(shipType, slot.get("shipTypeId").getAsString());
          assertTrue(slot.get("highValueUnit").getAsBoolean());
          assertEquals(127.46, slot.get("frequency").getAsDouble());
        } catch (RuntimeException | AssertionError failure) {
          E2eSupport.dump(page, "mission-template-from-mission");
          throw failure;
        }
      }
    }
  }

  /**
   * Starts a template from a mission whose units name a hidden type and a concept ship: both units
   * enter the editor without a type, each with the hint naming it, keep the hints when a reload
   * restores the draft, and the save creates the template (REQ-MISSION-036, REQ-FE-041).
   */
  @Test
  void saveAsTemplateTakesAUnitOfATypeMissionsRefuseWithoutTheType() {
    assumeTrue(STACK.managesStack(), "Requires the isolated test stack");
    var seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    String iridium = "00000000-0000-0000-0000-000000000001";
    String suffix = UUID.randomUUID().toString();
    String templateName = "E2E refused source " + suffix;
    String hiddenName = "E2E hidden ship " + suffix;
    String conceptName = "E2E concept ship " + suffix;
    String hidden = seeder.seedListedShipType(hiddenName);
    String concept = seeder.seedListedShipType(conceptName);
    String missionId =
        seeder.seedEntity(
            USERNAME,
            PASSWORD,
            "/api/v1/missions",
            """
            {"name":"E2E refused source mission %s","status":"PLANNED","isInternal":false,
             "owningOrgUnitId":"%s","plannedStartTime":"%s",
             "units":[{"name":"Hauler","shipTypeId":"%s","note":"Cargo","highValueUnit":true,
                       "frequency":131.5},
                      {"name":"Outpost","shipTypeId":"%s"}]}
            """
                .formatted(
                    suffix, iridium, Instant.now().plus(Duration.ofDays(7)), hidden, concept));
    seeder.hideShipType(hidden);
    seeder.forceConceptShip(concept);

    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, STACK.managesStack())) {
      var auth = E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      var options =
          new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(auth);
      try (BrowserContext context = browser.newContext(options)) {
        Page page = context.newPage();
        page.onDialog(dialog -> dialog.accept());
        try {
          E2eSupport.navigate(page, STACK.baseUrl() + "/missions/" + missionId);
          page.getByTestId("mission-save-as-template").click();
          Locator editor = page.locator("#mission-template-editor");
          Locator units = editor.locator("[data-template-rows='units'] li");
          String hint = editor.getAttribute("data-unit-type-refused");
          assertThat(units).hasCount(2);
          int haulerIndex =
              "Hauler".equals(units.nth(0).locator("[name='name']").inputValue()) ? 0 : 1;
          Locator hauler = units.nth(haulerIndex);
          Locator outpost = units.nth(1 - haulerIndex);
          assertThat(outpost.locator("[name='name']")).hasValue("Outpost");
          assertThat(hauler.locator("[name='shipTypeId']")).hasValue("");
          assertThat(hauler.getByTestId("mission-template-unit-type-refused"))
              .hasText(hint.replace("{0}", hiddenName));
          assertThat(hauler.locator("[name='note']")).hasValue("Cargo");
          assertThat(hauler.locator("[name='highValueUnit']")).isChecked();
          assertThat(hauler.locator("[name='frequency']")).hasValue(Pattern.compile("^131[.,]5"));
          assertThat(outpost.locator("[name='shipTypeId']")).hasValue("");
          assertThat(outpost.getByTestId("mission-template-unit-type-refused"))
              .hasText(hint.replace("{0}", conceptName));
          assertThat(editor.getByTestId("template-unit-ship-type-chip")).hasCount(2);
          assertThat(editor.getByTestId("template-unit-ship-type-chip").nth(0)).isHidden();
          assertThat(editor.getByTestId("template-unit-ship-type-chip").nth(1)).isHidden();

          editor.locator("#mission-template-owner").selectOption(iridium);
          editor.locator("#mission-template-name").fill(templateName);
          page.waitForFunction(
              "names => Object.keys(sessionStorage).some((k) => k.startsWith('krt-draft:')"
                  + " && k.includes('mission-template-create')"
                  + " && names.every((n) => sessionStorage.getItem(k).includes(n)))",
              List.of(templateName, hiddenName, conceptName));
          page.reload();
          page.waitForLoadState();
          editor.getByTestId("draft-restore").click();
          assertThat(editor.locator("#mission-template-name")).hasValue(templateName);
          assertThat(hauler.locator("[name='shipTypeId']")).hasValue("");
          assertThat(hauler.getByTestId("mission-template-unit-type-refused"))
              .hasText(hint.replace("{0}", hiddenName));
          assertThat(outpost.getByTestId("mission-template-unit-type-refused"))
              .hasText(hint.replace("{0}", conceptName));
          editor.getByTestId("mission-template-save").click();
          assertThat(editor).isHidden();

          JsonObject saved = readTemplateNamed(seeder, iridium, templateName);
          Set<String> names = new HashSet<>();
          for (var slot : saved.getAsJsonArray("units")) {
            var type = slot.getAsJsonObject().get("shipTypeId");
            assertTrue(type == null || type.isJsonNull(), () -> "typeless unit, got " + slot);
            names.add(slot.getAsJsonObject().get("name").getAsString());
          }
          assertEquals(Set.of("Hauler", "Outpost"), names);
          assertEquals(0, saved.getAsJsonArray("refusedShipTypes").size());
        } catch (RuntimeException | AssertionError failure) {
          E2eSupport.dump(page, "mission-template-from-mission-refused-types");
          throw failure;
        }
      }
    }
  }

  /**
   * Checks section placement and the desktop objective row with the current draft still open.
   *
   * @param page the template editor page
   * @param objective a populated objective row
   */
  private static void assertResponsiveLayout(Page page, Locator objective) {
    var original = page.viewportSize();
    assertNotNull(original);
    Locator objectives = page.locator("[aria-labelledby='mission-template-objectives-title']");
    Locator steps = page.locator("[aria-labelledby='mission-template-steps-title']");
    Locator units = page.locator("[aria-labelledby='mission-template-units-title']");
    try {
      page.setViewportSize(1440, 900);
      BoundingBox goalsBox = boxOf(objectives);
      BoundingBox stepsBox = boxOf(steps);
      BoundingBox unitsBox = boxOf(units);
      assertTrue(goalsBox.x + goalsBox.width <= stepsBox.x, "Goals sit left of the steps");
      assertEquals(goalsBox.y, stepsBox.y, 1, "Goals and steps start on the same line");
      assertEquals(stepsBox.x, unitsBox.x, 1, "Steps and units share the right column");
      assertTrue(stepsBox.y + stepsBox.height <= unitsBox.y, "Units sit below the steps");

      BoundingBox title = boxOf(objective.locator("input[name='title']"));
      BoundingBox kind = boxOf(objective.locator("select[name='kind']"));
      BoundingBox remove = boxOf(objective.locator("[data-template-row-action='remove']"));
      assertTrue(title.x + title.width <= kind.x, "Classification sits next to the objective text");
      assertTrue(kind.x + kind.width <= remove.x, "Row actions sit after the classification");
      assertEquals(title.y, kind.y, 1, "Objective text and classification share a row");
      assertEquals(title.y, remove.y, 1, "Row actions align with the objective text");

      page.setViewportSize(390, 844);
      goalsBox = boxOf(objectives);
      stepsBox = boxOf(steps);
      unitsBox = boxOf(units);
      assertEquals(goalsBox.x, stepsBox.x, 1, "Goals and steps share the phone column");
      assertEquals(goalsBox.x, unitsBox.x, 1, "Goals and units share the phone column");
      assertTrue(goalsBox.y + goalsBox.height <= stepsBox.y, "Steps sit below goals on phones");
      assertTrue(stepsBox.y + stepsBox.height <= unitsBox.y, "Units sit below steps on phones");
    } finally {
      page.setViewportSize(original.width, original.height);
    }
  }

  /**
   * Returns the visible element's bounding box.
   *
   * @param locator the measured element
   * @return the visible bounding box
   */
  private static BoundingBox boxOf(Locator locator) {
    BoundingBox box = locator.boundingBox();
    assertNotNull(box, () -> locator + " must have a visible bounding box");
    return box;
  }

  private static String seedSourcePlan(
      BackendSeeder seeder, String suffix, String sourceName, String shipType) {
    String operationId = seeder.createOperation(USERNAME, PASSWORD, "Source operation " + suffix);
    String missionId =
        seeder.seedEntity(
            USERNAME,
            PASSWORD,
            "/api/v1/missions",
            """
            {
              "name":"%s","status":"PLANNED","isInternal":false,
              "plannedStartTime":"%s","operationId":"%s",
              "objectives":[{"title":"Survey wreck","kind":"SECONDARY"},{"title":"Recover cargo","kind":"PRIMARY"}],
              "steps":[{"title":"Launch","meta":"At 18:00"},{"title":"Extract"}]
            }
            """
                .formatted(sourceName, Instant.now().plus(Duration.ofDays(7)), operationId));
    String path = "/api/v1/missions/" + missionId;
    String responsibleUserId = seeder.getUserId(USERNAME, PASSWORD);
    seeder.addRegisteredParticipant(USERNAME, PASSWORD, missionId, responsibleUserId);
    String ship = seeder.seedShip(USERNAME, PASSWORD, "Scout hull " + suffix, shipType, "LTI");
    seeder.postBody(
        USERNAME,
        PASSWORD,
        path + "/units",
        """
        {"name":"Scout","note":"Check landing zone","highValueUnit":true,"frequency":127.46,
         "shipTypeId":"%s","shipId":"%s","responsibleUserId":"%s"}
        """
            .formatted(shipType, ship, responsibleUserId));
    var source = JsonParser.parseString(seeder.getBody(USERNAME, PASSWORD, path)).getAsJsonObject();
    String stepId = source.getAsJsonArray("steps").get(0).getAsJsonObject().get("id").getAsString();
    assertEquals(
        200,
        seeder.patchForStatus(
            USERNAME,
            PASSWORD,
            path + "/steps/" + stepId + "/done",
            """
            {"done":true,"stepsVersion":%s}
            """
                .formatted(source.get("stepsVersion").getAsLong())));
    return missionId;
  }

  private static JsonArray readTemplates(BackendSeeder seeder, String destination) {
    return JsonParser.parseString(
            seeder.getBody(
                USERNAME, PASSWORD, "/api/v1/mission-templates?owningOrgUnitId=" + destination))
        .getAsJsonObject()
        .getAsJsonArray("content");
  }

  private static JsonObject readSavedTemplate(BackendSeeder seeder, String destination) {
    var list = readTemplates(seeder, destination);
    assertEquals(1, list.size());
    return readTemplate(seeder, list.get(0).getAsJsonObject().get("id").getAsString());
  }

  private static JsonObject readTemplateNamed(BackendSeeder seeder, String owner, String name) {
    for (var summary : readTemplates(seeder, owner)) {
      if (name.equals(summary.getAsJsonObject().get("name").getAsString())) {
        return readTemplate(seeder, summary.getAsJsonObject().get("id").getAsString());
      }
    }
    throw new AssertionError("No template " + name + " in " + owner);
  }

  private static JsonObject readTemplate(BackendSeeder seeder, String id) {
    return JsonParser.parseString(
            seeder.getBody(USERNAME, PASSWORD, "/api/v1/mission-templates/" + id))
        .getAsJsonObject();
  }
}

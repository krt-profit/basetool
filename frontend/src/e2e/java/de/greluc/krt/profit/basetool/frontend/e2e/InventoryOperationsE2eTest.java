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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.SelectOption;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Functional flows for the inventory operations on {@code /inventory?storage=my}: einbuchen,
 * ausbuchen, umbuchen, verkaufen, job-order and mission allocation, the Herkunft picker
 * (REQ-INV-027), and edge cases (over-booking, no-op transfer, personal entry with allocations).
 *
 * <p>Mutations are driven through the UI and verified via the grouped backend endpoint, or via the
 * rendered chip for allocations. Each scenario uses its own material for isolation. Cached
 * dropdowns are handled by selecting whatever they offer.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class InventoryOperationsE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");
  private static final String IRIDIUM_ID = "00000000-0000-0000-0000-000000000001";

  /** Tolerance for SCU-amount equality assertions (the backend rounds to three decimals). */
  private static final double AMOUNT_DELTA = 0.001;

  /** Quality stamped on every seeded row; clears the job order's {@code minQuality} of 650. */
  private static final int SEED_QUALITY = 750;

  private static Playwright playwright;
  private static Browser browser;
  private static BackendSeeder seeder;

  /**
   * Authenticated storage state shared by all tests in this class; each test opens its own {@link
   * BrowserContext} from it.
   */
  private static Path storageState;

  private static String opsHubLocId;
  private static String refineryHubLocId;
  private static String assignOrderId;
  private static String missionId;

  private static String discardMatId;
  private static String discardItemId;
  private static String discardAllMatId;
  private static String discardAllItemId;
  private static String transferMatId;
  private static String transferItemId;
  private static String sellMatId;
  private static String sellItemId;
  private static String assignOrderMatId;
  private static String assignOrderItemId;

  /**
   * Own fixture for {@link #rePickingAnAllocatedOrderEditsItsSliceInsteadOfPosting()}: that test
   * allocates and then re-allocates on the same entry, so it must not share the {@code
   * assignOrder*} row whose amount another test asserts.
   */
  private static String rePickMatId;

  /** The 100-SCU entry {@link #rePickMatId} is booked in on. */
  private static String rePickItemId;

  /** The job order that entry is earmarked to, twice. */
  private static String rePickOrderId;

  /**
   * Own fixture for {@link #allocationPopoverOpensClearOfTheFooter()}: its order must still be
   * offered on a freshly loaded page, so no other test may allocate it on the entry first.
   */
  private static String footerPopMatId;

  /** The 100-SCU entry {@link #footerPopMatId} is booked in on. */
  private static String footerPopItemId;

  /** The job order the popover of that entry offers. */
  private static String footerPopOrderId;

  private static String assignMissionMatId;
  private static String assignMissionItemId;
  private static String herkunftMatId;
  private static String herkunftItemId;
  private static String herkunftOrderId;
  private static String prefillMatId;
  private static String prefillItemId;
  private static String overbookMatId;
  private static String overbookItemId;
  private static String sameLocMatId;
  private static String sameLocItemId;
  private static String orgUnitMatId;
  private static String orgUnitItemId;
  private static String viewStateMatId;
  private static String viewStateItemId;

  /** Own material of {@link #markingPartOfARowAsStolenSplitsItIntoItsOwnStackInPlace()}. */
  private static String stolenMatId;

  /** The 40-SCU legitimate row a part of which is marked „gestohlen". */
  private static String stolenItemId;

  private static String needMatId;
  private static String needOrderId;

  /** Own SCU material of {@link #einbuchenOffersTheMergeOptInOnlyWhenAMatchingRowExists()}. */
  private static String mergeProbeMatId;

  /** First material of {@link #einbuchenBooksSeveralEntriesInOneGo()}. */
  private static String multiFirstMatId;

  /** Second material of {@link #einbuchenBooksSeveralEntriesInOneGo()}. */
  private static String multiSecondMatId;

  /** The member the on-behalf owner-picker flow books for: one Staffel and one SK of its own. */
  private static String ownerTargetUserId;

  /** The Staffel {@link #ownerTargetUserId} belongs to. */
  private static String ownerTargetStaffelId;

  /** The SK {@link #ownerTargetUserId} belongs to. */
  private static String ownerTargetSkId;

  /**
   * Launches the browser, performs the single shared login, and (ephemeral stack only) seeds the
   * IRIDIUM membership plus one isolated material+row per scenario: a shared source location, the
   * bootstrap refinery hub for the same-location edge, a mission, a job order requesting the
   * assignment material, and a sell terminal for the SELL flow.
   */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    if (!STACK.managesStack()) {
      return;
    }
    seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    storageState =
        E2eSupport.authenticatedStorageState(browser, STACK.baseUrl(), USERNAME, PASSWORD);

    opsHubLocId = seeder.createLocation(USERNAME, PASSWORD, "E2E Inv Ops Hub");
    refineryHubLocId = seeder.findLocationIdByName(USERNAME, PASSWORD, "E2E Refinery Hub");
    missionId = seeder.createMission(USERNAME, PASSWORD, "E2E Inv Mission", true);

    discardMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Discard Partial Mat");
    discardItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, discardMatId, opsHubLocId, SEED_QUALITY, 100);

    discardAllMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Discard All Mat");
    discardAllItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, discardAllMatId, opsHubLocId, SEED_QUALITY, 50);

    transferMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Transfer Mat");
    transferItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, transferMatId, opsHubLocId, SEED_QUALITY, 100);

    sellMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Sell Mat");
    sellItemId =
        seeder.createInventoryItem(USERNAME, PASSWORD, sellMatId, opsHubLocId, SEED_QUALITY, 80);
    seeder.seedSellableTerminal(sellMatId);

    assignOrderMatId =
        seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Inv Assign Order Mat");
    assignOrderItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, assignOrderMatId, opsHubLocId, SEED_QUALITY, 100);
    assignOrderId =
        seeder.createJobOrder(
            USERNAME, PASSWORD, IRIDIUM_ID, "E2E Inv Assign Order", assignOrderMatId, 650, 100);

    rePickMatId = seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Inv Re-Pick Mat");
    rePickItemId =
        seeder.createInventoryItem(USERNAME, PASSWORD, rePickMatId, opsHubLocId, SEED_QUALITY, 100);
    rePickOrderId =
        seeder.createJobOrder(
            USERNAME, PASSWORD, IRIDIUM_ID, "E2E Inv Re-Pick Order", rePickMatId, 650, 100);

    footerPopMatId = seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Inv Footer Pop Mat");
    footerPopItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, footerPopMatId, opsHubLocId, SEED_QUALITY, 100);
    footerPopOrderId =
        seeder.createJobOrder(
            USERNAME, PASSWORD, IRIDIUM_ID, "E2E Inv Footer Pop Order", footerPopMatId, 650, 100);

    needMatId = seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Inv Need Mat");
    needOrderId =
        seeder.createJobOrder(
            USERNAME, PASSWORD, IRIDIUM_ID, "E2E Inv Need Order", needMatId, 650, 400);

    assignMissionMatId =
        seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Assign Mission Mat");
    assignMissionItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, assignMissionMatId, opsHubLocId, SEED_QUALITY, 100);

    herkunftMatId = seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Inv Herkunft Mat");
    herkunftItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, herkunftMatId, opsHubLocId, SEED_QUALITY, 100);
    herkunftOrderId =
        seeder.createJobOrder(
            USERNAME, PASSWORD, IRIDIUM_ID, "E2E Inv Herkunft Order", herkunftMatId, 650, 100);

    prefillMatId =
        seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Herkunft Prefill Mat");
    prefillItemId =
        seeder.createInventoryItem(USERNAME, PASSWORD, prefillMatId, opsHubLocId, SEED_QUALITY, 60);

    overbookMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Overbook Mat");
    overbookItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, overbookMatId, opsHubLocId, SEED_QUALITY, 50);

    sameLocMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Same Loc Mat");
    sameLocItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, sameLocMatId, refineryHubLocId, SEED_QUALITY, 50);

    orgUnitMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Org Unit Mat");
    orgUnitItemId =
        seeder.createPersonalInventoryItem(
            USERNAME, PASSWORD, orgUnitMatId, opsHubLocId, SEED_QUALITY, 40);

    viewStateMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv View State Mat");
    viewStateItemId =
        seeder.createInventoryItem(
            USERNAME, PASSWORD, viewStateMatId, opsHubLocId, SEED_QUALITY, 100);

    stolenMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Stolen Mat");
    stolenItemId =
        seeder.createInventoryItem(USERNAME, PASSWORD, stolenMatId, opsHubLocId, SEED_QUALITY, 40);

    mergeProbeMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Merge Probe Mat");
    seeder.createInventoryItem(USERNAME, PASSWORD, mergeProbeMatId, opsHubLocId, SEED_QUALITY, 30);

    multiFirstMatId = seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Multi First Mat");
    multiSecondMatId =
        seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Inv Multi Second Mat");

    seeder.createMission(USERNAME, PASSWORD, "E2E Inv Mission B", true);

    ownerTargetUserId = seeder.getUserId("test-both", "test-both-pw");
    ownerTargetStaffelId =
        seeder.createSquadron(USERNAME, PASSWORD, "E2E Inv Owner Staffel", "EIOS");
    ownerTargetSkId = seeder.createSpecialCommand(USERNAME, PASSWORD, "E2E Inv Owner SK", "EIOK");
    seeder.assignStaffelMembership(
        USERNAME, PASSWORD, ownerTargetUserId, ownerTargetStaffelId, false, false);
    seeder.addSpecialCommandMember(USERNAME, PASSWORD, ownerTargetSkId, ownerTargetUserId);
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
   * <em>Einbuchen.</em> Fills the create form ({@code /inventory/input?source=my}) with a
   * dropdown-offered material + location, a quality and an amount, submits, and asserts the owned
   * total for that material grew by exactly the entered amount. The amount is checked as a delta
   * (before vs. after) because the cached dropdown may offer a material that already holds stock.
   */
  @Test
  void einbuchenCreatesStockForThePickedMaterial() {
    runFlow(
        "inventory-einbuchen",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();

          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"));
          String pickedMaterialId = page.locator("#materialId").inputValue();
          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"));
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount").fill("42");

          double before = totalAmount(stacksForMaterial(pickedMaterialId));
          page.waitForResponse(
              r -> r.url().contains("/inventory/input") && "POST".equals(r.request().method()),
              () -> page.locator("form[action$='/inventory/input'] button[type='submit']").click());
          double after = totalAmount(stacksForMaterial(pickedMaterialId));

          assertEquals(
              42.0, after - before, AMOUNT_DELTA, "created amount should add to the total");
        });
  }

  /**
   * <em>Einbuchen, draft (REQ-FE-041).</em> Reloads a half-filled booking with two mission
   * allocations, restores the offered draft and books it: the fields and both allocation rows come
   * back exactly, and the booking removes the draft.
   */
  @Test
  void einbuchenDraftComesBackAfterAReloadAndTheBookingClearsIt() {
    runFlow(
        "inventory-einbuchen-draft",
        page -> {
          page.onDialog(dialog -> dialog.accept());
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();
          assertThat(page.getByTestId("draft-offer")).isHidden();

          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"));
          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"));
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount").fill("20");
          page.locator("[data-trigger='inv-input-add-mission']").click();
          page.locator("[data-trigger='inv-input-add-mission']").click();
          Locator rows = page.locator("#missionAllocRows [data-alloc-row]");
          rows.nth(0).locator("[data-alloc-target]").selectOption(new SelectOption().setIndex(1));
          rows.nth(0).locator("[data-alloc-amount]").fill("5");
          rows.nth(1).locator("[data-alloc-target]").selectOption(new SelectOption().setIndex(2));
          rows.nth(1).locator("[data-alloc-amount]").fill("7");
          page.locator("#quality").click();

          java.util.Map<String, String> typed = new java.util.LinkedHashMap<>();
          for (String field :
              java.util.List.of(
                  "#materialId",
                  "#locationId",
                  "#quality",
                  "#amount",
                  "[name='missionAllocations[0].targetId']",
                  "[name='missionAllocations[0].amount']",
                  "[name='missionAllocations[1].targetId']",
                  "[name='missionAllocations[1].amount']")) {
            typed.put(field, page.locator(field).inputValue());
          }
          page.waitForFunction(
              "() => Object.keys(sessionStorage).some((k) => k.includes('inventory-input-own')"
                  + " && sessionStorage.getItem(k).includes('missionAllocations[1].amount'))");

          page.reload();
          page.waitForLoadState();
          assertThat(page.getByTestId("draft-offer")).isVisible();
          assertThat(rows).hasCount(0);
          page.getByTestId("draft-restore").click();

          assertThat(page.getByTestId("draft-offer")).isHidden();
          assertThat(rows).hasCount(2);
          typed.forEach((field, value) -> assertThat(page.locator(field)).hasValue(value));

          page.waitForResponse(
              r -> r.url().contains("/inventory/input") && "POST".equals(r.request().method()),
              () -> page.locator("form[action$='/inventory/input'] button[type='submit']").click());
          page.waitForURL(url -> !url.contains("/inventory/input"));
          page.waitForLoadState();
          Object left =
              page.evaluate(
                  "() => Object.keys(sessionStorage).filter((k) =>"
                      + " k.startsWith('krt-draft:')).length");
          assertEquals(0, ((Number) left).intValue());
        });
  }

  /**
   * <em>Einbuchen, draft (REQ-FE-041, REQ-UI-037).</em> A mission allocation of 5,25 SCU comes back
   * from the draft on the German page as 5,25, never as 525.
   */
  @Test
  void einbuchenDraftRestoresAFractionalAllocationAmount() {
    runFlow(
        "inventory-einbuchen-draft-alloc-fraction",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my&lang=de");
          page.waitForLoadState();
          page.locator("#amount").fill("20");
          page.locator("[data-trigger='inv-input-add-mission']").click();
          Locator row = page.locator("#missionAllocRows [data-alloc-row]").first();
          row.locator("[data-alloc-target]").selectOption(new SelectOption().setIndex(1));
          row.locator("[data-alloc-amount]").fill("5,25");

          restoreDraftAfterReload(page, "missionAllocations[0].amount", "5.25");

          assertNumberField(page, "[name='missionAllocations[0].amount']", "5.25", "5,25");
        });
  }

  /**
   * <em>Einbuchen, draft (REQ-FE-041, REQ-UI-037).</em> The amount 7,5 of a second entry comes back
   * from the draft on the German page as 7,5, never as 75.
   */
  @Test
  void einbuchenDraftRestoresAFractionalAmountOfASecondEntry() {
    runFlow(
        "inventory-einbuchen-draft-entry-fraction",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my&lang=de");
          page.waitForLoadState();
          page.locator("#amount").fill("12");
          page.getByTestId("inventory-entry-add").click();
          page.locator("#amount-1").fill("7,5");

          restoreDraftAfterReload(page, "entries[1].amount", "7.5");

          assertThat(page.getByTestId("inventory-entry-row")).hasCount(2);
          assertNumberField(page, "#amount-1", "7.5", "7,5");
        });
  }

  /**
   * Waits until the booking form's draft holds a field's canonical value, reloads the page and
   * restores the offered draft.
   *
   * @param page the booking page
   * @param field the field's name in the draft
   * @param canonical the canonical value the draft must hold for it
   */
  private static void restoreDraftAfterReload(Page page, String field, String canonical) {
    page.waitForFunction(
        "pair => Object.keys(sessionStorage).some((k) => k.includes('inventory-input-own')"
            + " && sessionStorage.getItem(k).includes(pair))",
        "\"" + field + "\":\"" + canonical + "\"");
    page.onDialog(dialog -> dialog.accept());
    page.reload();
    page.waitForLoadState();
    page.getByTestId("draft-restore").click();
    assertThat(page.getByTestId("draft-offer")).isHidden();
  }

  /**
   * Asserts a number field's canonical value, read in the page's own world where the number input's
   * {@code value} accessor applies, and the text it shows.
   *
   * @param page the page
   * @param selector the field's selector
   * @param canonical the canonical value the field must report
   * @param shown the text the field must show
   */
  private static void assertNumberField(
      Page page, String selector, String canonical, String shown) {
    assertEquals(canonical, page.evaluate("s => document.querySelector(s).value", selector));
    assertThat(page.locator(selector)).hasValue(shown);
  }

  /**
   * <em>Einbuchen, merge opt-in (REQ-INV-026).</em> The „Zusammenführen" row appears for an SCU
   * material only while a row with the same owner, material, place, quality and unit exists, and
   * hiding it unticks the box.
   */
  @Test
  void einbuchenOffersTheMergeOptInOnlyWhenAMatchingRowExists() {
    runFlow(
        "inventory-einbuchen-merge-probe",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();
          Locator mergeRow = page.locator("#merge-stock-row");
          Locator mergeBox = page.locator("#mergeStock");

          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"),
              mergeProbeMatId,
              "E2E Inv Merge Probe Mat");
          assertThat(mergeRow).isHidden();

          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"),
              opsHubLocId,
              "E2E Inv Ops Hub");
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          assertThat(mergeRow).isVisible();
          mergeBox.check();

          page.locator("#quality").fill(String.valueOf(SEED_QUALITY + 1));
          assertThat(mergeRow).isHidden();
          assertThat(mergeBox).not().isChecked();

          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          assertThat(mergeRow).isVisible();
          assertThat(mergeBox).not().isChecked();
        });
  }

  /**
   * <em>Einbuchen, several entries (REQ-INV-073).</em> A second entry starts at the first entry's
   * location with its material focused, hides the allocations behind their hint, can be removed
   * again, and one submit books both materials.
   */
  @Test
  void einbuchenBooksSeveralEntriesInOneGo() {
    runFlow(
        "inventory-einbuchen-several",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();
          Locator entries = page.getByTestId("inventory-entry-row");
          Locator allocHint = page.getByTestId("alloc-single-entry-hint");
          assertThat(entries).hasCount(1);
          assertThat(allocHint).isHidden();

          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"),
              multiFirstMatId,
              "E2E Inv Multi First Mat");
          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"),
              opsHubLocId,
              "E2E Inv Ops Hub");
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount").fill("12");

          page.getByTestId("inventory-entry-add").click();
          assertThat(entries).hasCount(2);
          assertThat(page.locator("#locationId-1")).hasValue(opsHubLocId);
          assertThat(page.locator(".krt-combobox:has(#materialId-1) .krt-combobox__input"))
              .isFocused();
          assertThat(allocHint).isVisible();
          assertThat(page.locator("#jobOrderAllocGroup")).isHidden();
          assertThat(page.locator("#missionAllocGroup")).isHidden();

          page.getByTestId("inventory-entry-add-head").click();
          assertThat(entries).hasCount(3);
          entries.nth(2).getByTestId("inventory-entry-remove").click();
          assertThat(entries).hasCount(2);

          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#materialId-1) .krt-combobox__input"),
              multiSecondMatId,
              "E2E Inv Multi Second Mat");
          page.locator("#quality-1").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount-1").fill("7");

          page.waitForResponse(
              r -> r.url().contains("/inventory/input") && "POST".equals(r.request().method()),
              () -> page.locator("form[action$='/inventory/input'] button[type='submit']").click());
          page.waitForURL(url -> !url.contains("/inventory/input"));

          assertEquals(12.0, totalAmount(stacksForMaterial(multiFirstMatId)), AMOUNT_DELTA);
          assertEquals(7.0, totalAmount(stacksForMaterial(multiSecondMatId)), AMOUNT_DELTA);
        });
  }

  /**
   * <em>Einbuchen, split (REQ-INV-027).</em> With two missions named, a row without an amount is
   * marked and the form does not submit; typing the amount clears the mark.
   */
  @Test
  void einbuchenRefusesASecondAssignmentWithoutAnAmount() {
    runFlow(
        "inventory-alloc-amount-missing",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();
          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"));
          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"));
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount").fill("20");

          page.locator("[data-trigger='inv-input-add-mission']").click();
          page.locator("[data-trigger='inv-input-add-mission']").click();
          Locator rows = page.locator("#missionAllocRows [data-alloc-row]");
          rows.nth(0).locator("[data-alloc-target]").selectOption(new SelectOption().setIndex(1));
          rows.nth(0).locator("[data-alloc-amount]").fill("5");
          rows.nth(1).locator("[data-alloc-target]").selectOption(new SelectOption().setIndex(2));
          Locator blankAmount = rows.nth(1).locator("[data-alloc-amount]");
          Locator hint = page.locator("#inputAllocAmountMissing");
          assertThat(hint).isVisible();
          assertThat(blankAmount).hasAttribute("aria-invalid", "true");

          java.util.List<String> posts = new java.util.ArrayList<>();
          page.onRequest(request -> {
            if ("POST".equals(request.method()) && request.url().contains("/inventory/input")) {
              posts.add(request.url());
            }
          });
          page.locator("form[action$='/inventory/input'] button[type='submit']").click();
          assertThat(blankAmount).isFocused();
          E2eSupport.settle(page);
          assertTrue(posts.isEmpty(), "the form must not submit an ambiguous split");

          blankAmount.fill("3");
          assertThat(hint).isHidden();
          assertThat(blankAmount).not().hasAttribute("aria-invalid", "true");
        });
  }

  /**
   * <em>Einbuchen for another member.</em> Picking the member refills „Zuordnen zu" with that
   * member's own units and asks for one; going back to the own entry restores the caller's options.
   */
  @Test
  void onBehalfOwnerPickerFollowsTheChosenMember() {
    runFlow(
        "inventory-owner-picker-member",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=admin");
          page.waitForLoadState();
          Locator owner = page.locator("#owningOrgUnitId");
          Locator userCombo = page.locator(".krt-combobox:has(#userId) .krt-combobox__input");

          E2eSupport.selectComboboxByValue(userCombo, ownerTargetUserId, "test-both");
          assertThat(page.locator(".owner-picker")).isVisible();
          assertThat(owner.locator("option[value='" + ownerTargetStaffelId + "']")).hasCount(1);
          assertThat(owner.locator("option[value='" + ownerTargetSkId + "']")).hasCount(1);
          assertThat(owner).hasValue("");
          assertThat(owner).hasJSProperty("required", true);

          E2eSupport.clearCombobox(userCombo);
          assertThat(owner.locator("option[value='" + ownerTargetSkId + "']")).hasCount(0);
          assertThat(owner).hasJSProperty("required", false);
        });
  }

  /**
   * <em>Ausbuchen (Teilmenge).</em> Books out 40 of a 100-SCU row as a plain DISCARD and asserts
   * the owned total drops to 60.
   */
  @Test
  void ausbuchenDiscardPartialReducesStock() {
    runFlow(
        "inventory-ausbuchen-partial",
        page -> {
          openBookOutModal(page, discardMatId, discardItemId);
          page.locator("input[name='type'][value='DISCARD']").check();
          page.locator("#amount").fill("40");
          submitBookOutInPlace(page);

          assertEquals(
              60.0, totalAmount(stacksForMaterial(discardMatId)), AMOUNT_DELTA, "100 - 40 = 60");
        });
  }

  /**
   * <em>Ausbuchen (Vollmenge).</em> Books out the entire 50-SCU row as a DISCARD; the
   * post-decrement amount falls below the deletion epsilon, so the stack vanishes from the owned
   * Lager entirely.
   */
  @Test
  void ausbuchenDiscardAllRemovesTheStack() {
    runFlow(
        "inventory-ausbuchen-all",
        page -> {
          openBookOutModal(page, discardAllMatId, discardAllItemId);
          page.locator("input[name='type'][value='DISCARD']").check();
          page.locator("#amount").fill("50");
          submitBookOutInPlace(page);

          assertEquals(
              0,
              stackCount(stacksForMaterial(discardAllMatId)),
              "fully discarded stack is removed");
        });
  }

  /**
   * Umbuchen: transfers 30 of a 100-SCU row to another location, leaving 70 at the source and a new
   * 30-SCU stack at the destination with the eligible active unit preselected (REQ-INV-007).
   */
  @Test
  void umbuchenTransfersStockToAnotherLocation() {
    runFlow(
        "inventory-umbuchen",
        page -> {
          openUmbuchenModal(page, transferMatId, transferItemId);
          assertThat(page.locator("#umbuchenTargetOwningOrgUnitWrapper")).isVisible();
          assertThat(page.locator("#umbuchenTargetOwningOrgUnitId")).hasValue(IRIDIUM_ID);
          String destinationLocationId = selectDifferentUmbuchenLocation(page, opsHubLocId);
          page.locator("#umbuchenAmount").fill("30");
          submitUmbuchenInPlace(page);

          JsonArray stacks = stacksForMaterial(transferMatId);
          assertEquals(2, stackCount(stacks), "transfer splits the row into source + destination");
          assertEquals(
              70.0, amountAtLocation(stacks, opsHubLocId), AMOUNT_DELTA, "source keeps 70");
          assertEquals(
              30.0,
              amountAtLocation(stacks, destinationLocationId),
              AMOUNT_DELTA,
              "destination receives 30");
        });
  }

  /**
   * <em>Verkaufen.</em> Sells 30 of an 80-SCU row at the seeded terminal. The seeded {@code
   * material_price} enables the otherwise-disabled SELL radio; the row drops to 50 (no mission
   * link, so no finance entry is involved).
   */
  @Test
  void verkaufenSellsStockAndReducesIt() {
    runFlow(
        "inventory-verkaufen",
        page -> {
          openBookOutModal(page, sellMatId, sellItemId);
          Locator sellRadio = page.locator("input[name='type'][value='SELL']");
          assertThat(sellRadio)
              .isEnabled(new LocatorAssertions.IsEnabledOptions().setTimeout(15_000));
          sellRadio.check();
          page.locator("#terminal").selectOption(new SelectOption().setIndex(1));
          Locator sellAmount = page.locator("#sellAmount");
          sellAmount.fill("1500");
          BoundingBox box = sellAmount.boundingBox();
          page.mouse().move(box.x + box.width - 4, box.y + box.height / 2);
          page.mouse().down();
          page.mouse().move(2, 2);
          page.mouse().up();
          assertThat(page.locator("#bookOutModal")).isVisible();
          page.locator("#amount").fill("30");
          submitBookOutInPlace(page);

          assertEquals(
              50.0, totalAmount(stacksForMaterial(sellMatId)), AMOUNT_DELTA, "80 - 30 = 50");

          openBookOutModal(page, sellMatId, sellItemId);
          assertThat(page.locator("#sellAmount")).isEmpty();
        });
  }

  /**
   * <em>Zuweisen zu einem Auftrag.</em> Adds a job-order allocation chip on the entry (Variante C,
   * REQ-INV-027): opens the "+ Zuordnen" combobox, picks the order, enters the amount and saves (an
   * AJAX {@code POST /inventory/{id}/allocation}). The entry's Auftrag split then shows the order's
   * chip, re-rendered in place from the returned DTO without a reload.
   */
  @Test
  void zuweisenAssignsStockToAJobOrder() {
    runFlow(
        "inventory-zuweisen-auftrag",
        page -> {
          openMyInventoryToEntry(page, assignOrderMatId, assignOrderItemId);
          assignAllocationViaChip(page, assignOrderItemId, "JOB_ORDER", assignOrderId, "100");

          assertThat(
                  page.locator(
                      "div.assoc-split[data-entry-id='"
                          + assignOrderItemId
                          + "'][data-assoc-field='JOB_ORDER']"
                          + " [data-assoc-chip='jobOrder'][data-target-id='"
                          + assignOrderId
                          + "']"))
              .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10_000));
        });
  }

  /**
   * Picking an order already allocated on the entry opens its existing slice in edit mode and saves
   * with a {@code PATCH} instead of posting a duplicate (REQ-INV-027). Asserts the stale option is
   * still offered, as the test's precondition.
   */
  @Test
  void rePickingAnAllocatedOrderEditsItsSliceInsteadOfPosting() {
    runFlow(
        "inventory-zuweisen-erneut",
        page -> {
          openMyInventoryToEntry(page, rePickMatId, rePickItemId);
          assignAllocationViaChip(page, rePickItemId, "JOB_ORDER", rePickOrderId, "40");

          Locator split =
              page.locator(
                  "div.assoc-split[data-entry-id='"
                      + rePickItemId
                      + "'][data-assoc-field='JOB_ORDER']");
          assertThat(
                  split.locator(
                      "[data-assoc-chip='jobOrder'][data-target-id='" + rePickOrderId + "']"))
              .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10_000));

          split.locator("button[data-trigger='inv-my-assoc-add-open']").click();
          Locator pop = split.locator("[data-assoc-pop]");
          pop.locator(".krt-combobox__input").click();
          Locator option =
              pop.locator("li.krt-combobox__option[data-value='" + rePickOrderId + "']");
          assertThat(option).isVisible();

          option.click();
          assertEquals(
              "edit",
              pop.getAttribute("data-assoc-mode"),
              "a target already on the entry must open its slice, not arm a duplicate add");
          assertThat(pop.locator("[data-assoc-amount-input]")).hasValue("40");
          assertThat(pop.locator("button[data-trigger='inv-my-assoc-remove']")).isVisible();

          pop.locator("[data-assoc-amount-input]").fill("60");
          Response response =
              page.waitForResponse(
                  r -> r.url().contains("/allocation"),
                  () -> pop.locator("button[data-trigger='inv-my-assoc-save']").click());
          assertEquals("PATCH", response.request().method(), "editing a slice is a PATCH");
          assertEquals(200, response.status(), "and it is not the duplicate-target 400");
        });
  }

  /**
   * Opens the "+ Zuordnen" popover from a trigger right above the fixed footer: the popover and its
   * order list open inside the band the site chrome leaves free (REQ-UI-011, REQ-UI-041), so
   * neither the combobox nor an option lies under the footer.
   */
  @Test
  void allocationPopoverOpensClearOfTheFooter() {
    runFlow(
        "inventory-zuordnen-footer",
        page -> {
          openMyInventoryToEntry(page, footerPopMatId, footerPopItemId);
          Locator split =
              page.locator(
                  "div.assoc-split[data-entry-id='"
                      + footerPopItemId
                      + "'][data-assoc-field='JOB_ORDER']");
          Locator trigger = split.locator("button[data-trigger='inv-my-assoc-add-open']");
          Locator pop = split.locator("[data-assoc-pop]");
          trigger.evaluate("el => el.scrollIntoView({ block: 'end', behavior: 'instant' })");
          trigger.click();
          Locator combobox = pop.locator(".krt-combobox__input");
          combobox.waitFor();
          ScrollClearance.awaitRendering(page);
          assertEquals("", ScrollClearance.coveredEdges(combobox), "the popover's combobox");

          combobox.click();
          Locator option =
              pop.locator("li.krt-combobox__option[data-value='" + footerPopOrderId + "']");
          option.waitFor();
          ScrollClearance.awaitRendering(page);
          assertEquals("", ScrollClearance.coveredEdges(option), "an order option of its list");
        });
  }

  /**
   * <em>Zuweisen zu einem Einsatz.</em> Adds a mission allocation chip on the entry (Variante C,
   * REQ-INV-027) through the same "+ Zuordnen" combobox → {@code POST /inventory/{id}/allocation};
   * the entry's Einsatz split then shows the mission's chip.
   */
  @Test
  void zuweisenAssignsStockToAMission() {
    runFlow(
        "inventory-zuweisen-einsatz",
        page -> {
          openMyInventoryToEntry(page, assignMissionMatId, assignMissionItemId);
          assignAllocationViaChip(page, assignMissionItemId, "MISSION", missionId, "100");

          assertThat(
                  page.locator(
                      "div.assoc-split[data-entry-id='"
                          + assignMissionItemId
                          + "'][data-assoc-field='MISSION']"
                          + " [data-assoc-chip='mission'][data-target-id='"
                          + missionId
                          + "']"))
              .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10_000));
        });
  }

  /**
   * Herkunft picker (REQ-INV-027): with 70 of 100 SCU earmarked, booking out 50 is blocked until 40
   * is assigned to the order; afterwards the row holds 50 and the order chip shows 30.
   */
  @Test
  void herkunftPickerGatesTheRestAndDeductsFromTheChosenTag() {
    runFlow(
        "inventory-herkunft-picker",
        page -> {
          openMyInventoryToEntry(page, herkunftMatId, herkunftItemId);
          assignAllocationViaChip(page, herkunftItemId, "JOB_ORDER", herkunftOrderId, "70");

          openBookOutModal(page, herkunftMatId, herkunftItemId);
          page.locator("input[name='type'][value='DISCARD']").check();

          Locator submit = page.locator("#bookOutSubmitBtn");
          Locator orderInput =
              page.locator(
                  "#bookOutModal [data-herkunft-dim='JOB_ORDER']"
                      + " [data-herkunft-input][data-herkunft-target='"
                      + herkunftOrderId
                      + "']");
          Locator warn =
              page.locator("#bookOutModal [data-herkunft-dim='JOB_ORDER'] [data-herkunft-warn]");

          page.locator("#amount").fill("50");
          assertThat(submit).isDisabled();
          assertThat(warn).isVisible();

          orderInput.fill("40");
          assertThat(submit).isEnabled();

          submitBookOutInPlace(page);

          assertEquals(
              50.0, totalAmount(stacksForMaterial(herkunftMatId)), AMOUNT_DELTA, "100 - 50 = 50");
          Locator orderChip =
              page.locator(
                  "div.assoc-split[data-entry-id='"
                      + herkunftItemId
                      + "'][data-assoc-field='JOB_ORDER'] [data-assoc-chip='jobOrder']"
                      + "[data-target-id='"
                      + herkunftOrderId
                      + "']");
          assertThat(orderChip)
              .hasAttribute(
                  "data-amount",
                  Pattern.compile("^30(\\.0+)?$"),
                  new LocatorAssertions.HasAttributeOptions().setTimeout(20_000));
        });
  }

  /**
   * Herkunft prefill (REQ-INV-027): with the whole row earmarked to one mission, the Umbuchen
   * picker labels the in-place built chip's tag with the mission name and date, prefills and locks
   * the mission field and re-syncs it on an amount change; transferring 40 shrinks the mission chip
   * from 60 to 20.
   */
  @Test
  void herkunftPickerPrefillsAndLocksTheOnlyTagWhenThereIsNoRest() {
    runFlow(
        "inventory-herkunft-prefill",
        page -> {
          openMyInventoryToEntry(page, prefillMatId, prefillItemId);
          assignAllocationViaChip(page, prefillItemId, "MISSION", missionId, "60");

          openUmbuchenModal(page, prefillMatId, prefillItemId);
          String dimSelector = "#umbuchenModal [data-herkunft-dim='MISSION']";
          Locator missionInput =
              page.locator(
                  dimSelector + " [data-herkunft-input][data-herkunft-target='" + missionId + "']");

          assertThat(missionInput).hasValue("60");
          assertThat(missionInput).not().isEditable();
          Locator missionTagName = page.locator(dimSelector + " .herkunft-tag-name");
          assertThat(missionTagName)
              .hasText(Pattern.compile("^E2E Inv Mission - \\d{2}[./]\\d{2}[./]\\d{4}$"));
          assertThat(missionTagName).not().containsText(missionId);
          assertThat(page.locator(dimSelector + " [data-herkunft-auto-note]")).isVisible();
          assertThat(page.locator(dimSelector + " [data-herkunft-warn]")).isHidden();
          assertThat(page.locator("#umbuchenSubmitBtn")).isEnabled();

          String destinationLocationId = selectDifferentUmbuchenLocation(page, opsHubLocId);
          page.locator("#umbuchenAmount").fill("40");
          assertThat(missionInput).hasValue("40");
          assertThat(page.locator("#umbuchenSubmitBtn")).isEnabled();

          submitUmbuchenInPlace(page);

          JsonArray stacks = stacksForMaterial(prefillMatId);
          assertEquals(
              20.0, amountAtLocation(stacks, opsHubLocId), AMOUNT_DELTA, "source keeps 60 - 40");
          assertEquals(
              40.0,
              amountAtLocation(stacks, destinationLocationId),
              AMOUNT_DELTA,
              "destination receives the transferred 40");
          Locator missionChip =
              page.locator(
                  "div.assoc-split[data-entry-id='"
                      + prefillItemId
                      + "'][data-assoc-field='MISSION'] [data-assoc-chip='mission']"
                      + "[data-target-id='"
                      + missionId
                      + "']");
          assertThat(missionChip)
              .hasAttribute(
                  "data-amount",
                  Pattern.compile("^20(\\.0+)?$"),
                  new LocatorAssertions.HasAttributeOptions().setTimeout(20_000));
        });
  }

  /**
   * Edge case: booking out more than is held is rejected by the backend (the SCU input only guards
   * "&gt; 0", not the held maximum); the in-place book-out surfaces the error as a toast without
   * navigating, and the 50-SCU row is left untouched.
   */
  @Test
  void edgeCaseBookingOutMoreThanAvailableLeavesStockUnchanged() {
    runFlow(
        "inventory-overbook",
        page -> {
          openBookOutModal(page, overbookMatId, overbookItemId);
          page.locator("input[name='type'][value='DISCARD']").check();
          page.locator("#amount").fill("999");
          submitBookOutInPlace(page);

          assertEquals(
              50.0,
              totalAmount(stacksForMaterial(overbookMatId)),
              AMOUNT_DELTA,
              "an over-booking must not change the held amount");
        });
  }

  /**
   * Edge case: an Umbuchen LOCATION transfer that changes neither the owner nor the location (the
   * Umbuchen modal's preselected source defaults) is refused in the dialog with a toast, sends no
   * transfer, and leaves the single 50-SCU stack intact.
   */
  @Test
  void edgeCaseTransferToSameLocationLeavesStockUnchanged() {
    runFlow(
        "inventory-transfer-noop",
        page -> {
          openUmbuchenModal(page, sameLocMatId, sameLocItemId);
          page.locator("#umbuchenAmount").fill("10");
          java.util.List<String> posts = new java.util.ArrayList<>();
          page.onRequest(request -> {
            if ("POST".equals(request.method()) && request.url().contains("/transfer")) {
              posts.add(request.url());
            }
          });
          page.locator("#umbuchenSubmitBtn").click();
          assertThat(page.locator(".notification-toast.error-toast"))
              .containsText((String) page.evaluate("umbuchenI18n.unchanged"));
          assertThat(page.locator("#umbuchenModal")).isVisible();
          E2eSupport.settle(page);
          assertTrue(posts.isEmpty(), "an unchanged target must not reach the backend");

          JsonArray stacks = stacksForMaterial(sameLocMatId);
          assertEquals(1, stackCount(stacks), "a no-op transfer must not split the row");
          assertEquals(
              50.0,
              amountAtLocation(stacks, refineryHubLocId),
              AMOUNT_DELTA,
              "a rejected transfer must not change the held amount");
        });
  }

  /**
   * The check-in order option shows the order's outstanding need (REQ-INV-039), and additionally a
   * marker when the entered quality is below the order's floor.
   */
  @Test
  void checkInOrderOptionStatesTheOutstandingNeedAndTheQualityFloor() {
    runFlow(
        "inventory-order-need-label",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();

          page.locator("#quality").fill("700");
          E2eSupport.selectComboboxByValue(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"),
              needMatId,
              "E2E Inv Need Mat");
          page.locator("[data-trigger='inv-input-add-order']").click();

          Locator option =
              page.locator(
                  "#jobOrderAllocRows [data-alloc-target] option[value='" + needOrderId + "']");
          assertThat(option).hasCount(1);
          assertThat(option)
              .hasText(
                  Pattern.compile(".*·\\s*noch\\s*400.*"),
                  new LocatorAssertions.HasTextOptions().setTimeout(10_000));
          assertThat(option).not().hasText(Pattern.compile(".*benötigt.*"));

          page.locator("#quality").fill("100");
          assertThat(option)
              .hasText(
                  Pattern.compile(".*benötigt\s*650.*"),
                  new LocatorAssertions.HasTextOptions().setTimeout(10_000));
          assertThat(option).hasText(Pattern.compile(".*·\\s*noch\\s*400.*"));
        });
  }

  /**
   * Edge case: a personal entry cannot carry an assignment (REQ-INV, REQ-INV-027). Since Variante C
   * the create form splits at check-in via repeatable allocation rows; ticking "personal" hides and
   * clears those sections, so the invariant is enforced in the UI (the backend also rejects a
   * personal+assignment create with a 422, covered by the controller unit test).
   */
  @Test
  void edgeCasePersonalEntryCannotCarryAnAssignment() {
    runFlow(
        "inventory-personal-assignment",
        page -> {
          E2eSupport.navigate(page, STACK.baseUrl() + "/inventory/input?source=my");
          page.waitForLoadState();

          assertThat(page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"))
              .hasAttribute(
                  "placeholder", Pattern.compile(".*material.*", Pattern.CASE_INSENSITIVE));
          assertThat(page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"))
              .hasAttribute(
                  "placeholder", Pattern.compile(".*(ort|location).*", Pattern.CASE_INSENSITIVE));

          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#materialId) .krt-combobox__input"));
          E2eSupport.selectComboboxFirstOption(
              page.locator(".krt-combobox:has(#locationId) .krt-combobox__input"));
          page.locator("#quality").fill(String.valueOf(SEED_QUALITY));
          page.locator("#amount").fill("5");

          page.locator("[data-trigger='inv-input-add-mission']").click();
          page.locator("#missionAllocRows [data-alloc-target]")
              .first()
              .selectOption(new SelectOption().setIndex(1));
          assertThat(page.locator("#missionAllocRows [data-alloc-row]")).hasCount(1);

          page.locator("#personal").check();

          assertThat(page.locator("#missionAllocGroup")).isHidden();
          assertThat(page.locator("#jobOrderAllocGroup")).isHidden();
          assertThat(page.locator("#missionAllocRows [data-alloc-row]")).hasCount(0);
        });
  }

  /**
   * <em>Einheit ändern</em> (REQ-INV-052). Moves a personal row to „Keine Einheit" and back to the
   * member's Staffel through the row action, each in place, and checks the stack's owning unit
   * through the API after each step.
   */
  @Test
  void changingAPersonalRowsOrgUnitWorksBothWaysInPlace() {
    runFlow(
        "inventory-org-unit-change",
        page -> {
          openMyInventoryToEntry(page, orgUnitMatId, orgUnitItemId);
          submitOrgUnitChange(page, orgUnitItemId, "");
          assertTrue(
              owningUnitIdsOf(stacksForMaterial(orgUnitMatId)).contains("none"),
              "the row carries no unit");

          openMyInventoryToEntry(page, orgUnitMatId, orgUnitItemId);
          submitOrgUnitChange(page, orgUnitItemId, IRIDIUM_ID);
          assertTrue(
              owningUnitIdsOf(stacksForMaterial(orgUnitMatId)).contains(IRIDIUM_ID),
              "the row carries the Staffel again");
        });
  }

  /**
   * <em>Gestohlen</em> (REQ-INV-053). Marks 10 of a 40-SCU row as stolen through the row action, in
   * place; the part becomes a stack of its own carrying the danger chip, the filter „Nur
   * gestohlene" shows only that stack, and unmarking the whole split row merges the stock back to
   * one legitimate total.
   */
  @Test
  void markingPartOfARowAsStolenSplitsItIntoItsOwnStackInPlace() {
    runFlow(
        "inventory-stolen-marker",
        page -> {
          openMyInventoryToEntry(page, stolenMatId, stolenItemId);
          String stolenRowId = submitStolenMark(page, stolenItemId, "10", false);

          JsonArray stacks = stacksForMaterial(stolenMatId);
          assertEquals(10.0, amountByMarker(stacks, true), AMOUNT_DELTA, "the part is stolen");
          assertEquals(30.0, amountByMarker(stacks, false), AMOUNT_DELTA, "the rest is not");
          Locator stolenStack = stackHeader(stolenMatId, true, page);
          assertThat(stolenStack).hasCount(1);
          assertThat(stolenStack.locator("[data-testid='stolen-chip']")).hasCount(1);
          assertThat(stackHeader(stolenMatId, false, page)).hasCount(1);

          E2eSupport.openFilterPanel(page);
          page.waitForResponse(
              r -> r.url().contains("storage=my") && r.url().contains("stolenOnly=true"),
              () -> page.locator("#stolenFilter").selectOption("only"));
          page.locator("#stolenFilter").press("Escape");
          assertThat(page.locator("#myFilterPanel")).isHidden();
          assertThat(stackHeader(stolenMatId, true, page)).hasCount(1);
          assertThat(stackHeader(stolenMatId, false, page)).hasCount(0);

          openStackToEntry(page, stolenMatId, true, stolenRowId);
          submitStolenMark(page, stolenRowId, null, true);

          JsonArray after = stacksForMaterial(stolenMatId);
          assertEquals(0.0, amountByMarker(after, true), AMOUNT_DELTA, "nothing stays stolen");
          assertEquals(40.0, totalAmount(after), AMOUNT_DELTA, "the total is unchanged");
        });
  }

  /**
   * A partial in-place book-out keeps the expanded group and stack open, with the leaf row visible
   * again without manual re-expansion (REQ-INV-002).
   */
  @Test
  void inPlaceBookOutKeepsTheExpandedTreeState() {
    runFlow(
        "inventory-viewstate-persist",
        page -> {
          openBookOutModal(page, viewStateMatId, viewStateItemId);
          page.locator("input[name='type'][value='DISCARD']").check();
          page.locator("#amount").fill("10");

          page.evaluate("window.__krtNoReload = true;");
          page.waitForResponse(
              r -> r.url().contains("/stack/entries") && "GET".equals(r.request().method()),
              () -> page.locator("#bookOutSubmitBtn").click());

          assertEquals(
              Boolean.TRUE,
              page.evaluate("window.__krtNoReload === true"),
              "the in-place book-out must not reload the page");
          assertThat(page.locator("div.tree-row--leaf[data-item-id='" + viewStateItemId + "']"))
              .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
        });
  }

  /** A single UI flow body, run inside a fresh authenticated context with failure diagnostics. */
  @FunctionalInterface
  private interface Flow {
    /**
     * Runs the flow against the given page.
     *
     * @param page the page of a fresh, authenticated browser context
     */
    void run(Page page);
  }

  /**
   * Runs {@code flow} in a fresh authenticated context and page; on failure dumps a screenshot and
   * HTML under {@code build/e2e/<label>-failure.*} and rethrows.
   *
   * @param label artifact-filename prefix used when a flow fails
   * @param flow the UI flow body to execute
   */
  private void runFlow(String label, Flow flow) {
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      Page page = context.newPage();
      try {
        flow.run(page);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, label);
        throw failure;
      }
    }
  }

  /**
   * Navigates to {@code /inventory?storage=my} and expands the material group and its stack until
   * the entry leaf row appears.
   *
   * @param page the authenticated page
   * @param materialId the scenario-unique material whose group and stack to expand
   * @param itemId the seeded inventory item id whose leaf row signals the entries loaded
   */
  private static void openMyInventoryToEntry(Page page, String materialId, String itemId) {
    E2eSupport.navigate(page, STACK.baseUrl() + "/inventory?storage=my");
    page.waitForLoadState();
    Locator groupRow = page.locator("div.tree-row--group[data-material-id='" + materialId + "']");
    assertThat(groupRow).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
    if (E2eSupport.isLagerTreeCollapsed(
        page,
        "div.tree-row--group[data-material-id='" + materialId + "'] + div.tree-group-items")) {
      groupRow.click();
    }
    Locator stackHeader = page.locator("div.stack-header[data-material-id='" + materialId + "']");
    assertThat(stackHeader).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
    if (E2eSupport.isLagerTreeCollapsed(
        page, "div.stack-header[data-material-id='" + materialId + "'] + div.tree-stack-entries")) {
      stackHeader.click();
    }
    assertThat(page.locator("div.tree-row--leaf[data-item-id='" + itemId + "']"))
        .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
  }

  /**
   * Adds an allocation chip to a stack entry through the "+ Zuordnen" combobox (REQ-INV-027) and
   * waits for the in-place {@code POST /inventory/{id}/allocation}, asserting no page reload.
   *
   * @param page the authenticated page expanded to the entry (see {@link #openMyInventoryToEntry})
   * @param itemId the entry whose split to edit
   * @param field the allocation dimension, {@code JOB_ORDER} or {@code MISSION}
   * @param targetId the job-order / mission id to allocate (the combobox option value)
   * @param amount the amount to allocate (must not exceed the entry's amount)
   */
  private static void assignAllocationViaChip(
      Page page, String itemId, String field, String targetId, String amount) {
    Locator split =
        page.locator(
            "div.assoc-split[data-entry-id='" + itemId + "'][data-assoc-field='" + field + "']");
    page.evaluate("window.__krtNoReload = true;");
    split.locator("button[data-trigger='inv-my-assoc-add-open']").click();
    Locator pop = split.locator("[data-assoc-pop]");
    pop.locator(".krt-combobox__input").click();
    pop.locator("li.krt-combobox__option[data-value='" + targetId + "']").click();
    pop.locator("[data-assoc-amount-input]").fill(amount);
    page.waitForResponse(
        r -> r.url().contains("/allocation") && "POST".equals(r.request().method()),
        () -> pop.locator("button[data-trigger='inv-my-assoc-save']").click());
    assertEquals(
        Boolean.TRUE,
        page.evaluate("window.__krtNoReload === true"),
        "the in-place allocation write must not reload the page");
  }

  /**
   * Expands to the row (see {@link #openMyInventoryToEntry}) and clicks its book-out button, which
   * opens the shared book-out modal preloaded with that row's id, amount, version and location.
   *
   * @param page the authenticated page
   * @param materialId the scenario-unique material of the row
   * @param itemId the seeded inventory item id to book out
   */
  private static void openBookOutModal(Page page, String materialId, String itemId) {
    openMyInventoryToEntry(page, materialId, itemId);
    page.locator("button[data-trigger='inv-my-bookout'][data-id='" + itemId + "']").click();
    assertThat(page.locator("#bookOutModal")).isVisible();
  }

  /**
   * Expands to the row (see {@link #openMyInventoryToEntry}) and opens its Umbuchen modal in
   * LOCATION mode, preloaded with the row's data.
   *
   * @param page the authenticated page
   * @param materialId the scenario-unique material of the row
   * @param itemId the seeded inventory item id to rebook
   */
  private static void openUmbuchenModal(Page page, String materialId, String itemId) {
    openMyInventoryToEntry(page, materialId, itemId);
    page.locator("button[data-trigger='inv-my-umbuchen'][data-id='" + itemId + "']").click();
    assertThat(page.locator("#umbuchenModal")).isVisible();
  }

  /**
   * Submits the open book-out modal, waits for its {@code POST /inventory/{id}/transfer} to answer,
   * and asserts the page was not reloaded.
   *
   * @param page the authenticated page with the book-out modal open and filled
   */
  private static void submitBookOutInPlace(Page page) {
    page.evaluate("window.__krtNoReload = true;");
    page.waitForResponse(
        r -> r.url().contains("/transfer") && "POST".equals(r.request().method()),
        () -> page.locator("#bookOutSubmitBtn").click());
    assertEquals(
        Boolean.TRUE,
        page.evaluate("window.__krtNoReload === true"),
        "the in-place book-out must not reload the page");
  }

  /**
   * Submits the open Umbuchen modal in LOCATION mode, waits for its {@code POST
   * /inventory/{id}/transfer} to answer, and asserts the page was not reloaded.
   *
   * @param page the authenticated page with the Umbuchen modal open and filled
   */
  private static void submitUmbuchenInPlace(Page page) {
    page.evaluate("window.__krtNoReload = true;");
    page.waitForResponse(
        r -> r.url().contains("/transfer") && "POST".equals(r.request().method()),
        () -> page.locator("#umbuchenSubmitBtn").click());
    assertEquals(
        Boolean.TRUE,
        page.evaluate("window.__krtNoReload === true"),
        "the in-place Umbuchen must not reload the page");
  }

  /**
   * Selects the first Umbuchen target location that differs from the source and returns its id.
   *
   * @param page the authenticated page with the Umbuchen modal's LOCATION fields visible
   * @param sourceLocationId the row's current (source) location id to avoid
   * @return the chosen destination location id
   */
  private static String selectDifferentUmbuchenLocation(Page page, String sourceLocationId) {
    Locator combo = page.locator(".krt-combobox:has(#umbuchenTargetLocationId)");
    combo.locator(".krt-combobox__input").click();
    Locator options = combo.locator("li[role='option']");
    options.first().waitFor();
    int count = options.count();
    for (int i = 0; i < count; i++) {
      String value = options.nth(i).getAttribute("data-value");
      if (value != null && !value.isBlank() && !value.equals(sourceLocationId)) {
        options.nth(i).click();
        return value;
      }
    }
    throw new IllegalStateException(
        "No transfer-target location distinct from the source was offered in the dropdown");
  }

  /**
   * Opens the org-unit change dialog of a personal row, picks {@code orgUnitId} (empty for no
   * unit), submits it, waits for {@code POST /inventory/{id}/org-unit} and asserts no page reload.
   *
   * @param page the authenticated page expanded to the entry
   * @param itemId the personal row
   * @param orgUnitId the unit to pick, or {@code ""} for no unit
   */
  private static void submitOrgUnitChange(Page page, String itemId, String orgUnitId) {
    page.locator("button[data-trigger='inv-my-org-unit'][data-id='" + itemId + "']").click();
    assertThat(page.locator("#orgUnitChangeModal")).isVisible();
    Locator select = page.locator("#orgUnitChangeTarget");
    assertThat(select.locator("option[value='" + IRIDIUM_ID + "']")).hasCount(1);
    select.selectOption(orgUnitId);
    page.evaluate("window.__krtNoReload = true;");
    page.waitForResponse(
        r -> r.url().contains("/org-unit") && "POST".equals(r.request().method()),
        () -> page.locator("#orgUnitChangeSubmitBtn").click());
    assertEquals(
        Boolean.TRUE,
        page.evaluate("window.__krtNoReload === true"),
        "the in-place org-unit change must not reload the page");
  }

  /**
   * The stack headers of one material carrying the given „gestohlen" marker.
   *
   * @param materialId the material
   * @param stolen the marker
   * @param page the page showing Mein Lager
   * @return the matching stack headers
   */
  private static Locator stackHeader(String materialId, boolean stolen, Page page) {
    return page.locator(
        "div.stack-header[data-material-id='" + materialId + "'][data-stolen='" + stolen + "']");
  }

  /**
   * Expands the material group and the stack with the given „gestohlen" marker on the page as it
   * stands until the entry leaf row appears.
   *
   * @param page the page showing Mein Lager
   * @param materialId the material whose group and stack to expand
   * @param stolen the marker of the stack to expand
   * @param itemId the entry whose leaf row signals the entries loaded
   */
  private static void openStackToEntry(
      Page page, String materialId, boolean stolen, String itemId) {
    Locator groupRow = page.locator("div.tree-row--group[data-material-id='" + materialId + "']");
    assertThat(groupRow).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
    if (E2eSupport.isLagerTreeCollapsed(
        page,
        "div.tree-row--group[data-material-id='" + materialId + "'] + div.tree-group-items")) {
      groupRow.click();
    }
    Locator header = stackHeader(materialId, stolen, page);
    assertThat(header).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
    if (E2eSupport.isLagerTreeCollapsed(
        page,
        "div.stack-header[data-material-id='"
            + materialId
            + "'][data-stolen='"
            + stolen
            + "'] + div.tree-stack-entries")) {
      header.click();
    }
    assertThat(page.locator("div.tree-row--leaf[data-item-id='" + itemId + "']"))
        .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
  }

  /**
   * Opens the mark / unmark dialog of a row, enters {@code amount} or takes the whole row with
   * „Alles", submits it, waits for {@code POST /inventory/{id}/stolen} and asserts no page reload.
   *
   * @param page the page expanded to the entry
   * @param itemId the row
   * @param amount the part to change, or {@code null} for the whole row
   * @param currentlyStolen whether the row carries the marker now, so the dialog unmarks
   * @return the id of the row that carries the requested marker afterwards
   */
  private static String submitStolenMark(
      Page page, String itemId, String amount, boolean currentlyStolen) {
    Locator action = page.locator("button[data-trigger='inv-my-stolen'][data-id='" + itemId + "']");
    assertThat(action).hasAttribute("data-stolen", String.valueOf(currentlyStolen));
    action.click();
    assertThat(page.locator("#stolenMarkModal")).isVisible();
    assertThat(page.locator("#stolenMarkModal .krt-modal-foot .btn-ghost")).isFocused();
    if (amount == null) {
      page.locator("[data-testid='stolen-mark-all']").click();
    } else {
      page.locator("#stolenMarkAmount").fill(amount);
    }
    page.evaluate("window.__krtNoReload = true;");
    Response response =
        page.waitForResponse(
            r -> r.url().contains("/stolen") && "POST".equals(r.request().method()),
            () -> page.locator("#stolenMarkSubmitBtn").click());
    assertEquals(200, response.status(), "the marker change must succeed");
    assertEquals(
        Boolean.TRUE,
        page.evaluate("window.__krtNoReload === true"),
        "the in-place marker change must not reload the page");
    return JsonParser.parseString(response.text()).getAsJsonObject().get("id").getAsString();
  }

  /**
   * Sums the {@code totalAmount} of the stacks carrying the given „gestohlen" marker.
   *
   * @param stacks the stacks of one material
   * @param stolen the marker to sum
   * @return the summed amount (0 when none carries it)
   */
  private static double amountByMarker(JsonArray stacks, boolean stolen) {
    double sum = 0;
    for (JsonElement s : stacks) {
      JsonObject stack = s.getAsJsonObject();
      JsonElement marker = stack.get("stolen");
      boolean isStolen = marker != null && !marker.isJsonNull() && marker.getAsBoolean();
      if (isStolen == stolen) {
        sum += stack.get("totalAmount").getAsDouble();
      }
    }
    return sum;
  }

  /**
   * Collects the owning-unit ids of the given stacks, {@code none} for a stack without one.
   *
   * @param stacks the stacks of one material
   * @return the owning-unit ids
   */
  private static java.util.Set<String> owningUnitIdsOf(JsonArray stacks) {
    java.util.Set<String> ids = new java.util.HashSet<>();
    stacks.forEach(s -> {
      com.google.gson.JsonElement unit = s.getAsJsonObject().get("owningSquadron");
      ids.add(
          unit == null || unit.isJsonNull()
              ? "none"
              : unit.getAsJsonObject().get("id").getAsString());
    });
    return ids;
  }

  /**
   * Fetches the owned ("my") grouped Lager for one material and returns that material's stacks as a
   * JSON array (empty when the material holds no owned stock).
   *
   * @param materialId the material to query
   * @return the material's stack array, or an empty array
   */
  private static JsonArray stacksForMaterial(String materialId) {
    String body =
        seeder.getBody(
            USERNAME, PASSWORD, "/api/v1/inventory/my-inventory/grouped?materialIds=" + materialId);
    JsonArray groups = JsonParser.parseString(body).getAsJsonArray();
    return groups.isEmpty()
        ? new JsonArray()
        : groups.get(0).getAsJsonObject().getAsJsonArray("stacks");
  }

  /**
   * Sums the {@code totalAmount} across all given stacks.
   *
   * @param stacks the stacks of one material
   * @return the summed amount (0 when empty)
   */
  private static double totalAmount(JsonArray stacks) {
    double sum = 0;
    for (JsonElement element : stacks) {
      JsonObject stack = element.getAsJsonObject();
      if (stack.has("totalAmount") && !stack.get("totalAmount").isJsonNull()) {
        sum += stack.get("totalAmount").getAsDouble();
      }
    }
    return sum;
  }

  /**
   * Sums the {@code totalAmount} of the stacks stored at the given location.
   *
   * @param stacks the stacks of one material
   * @param locationId the location id to filter on
   * @return the summed amount at that location (0 when none match)
   */
  private static double amountAtLocation(JsonArray stacks, String locationId) {
    double sum = 0;
    for (JsonElement element : stacks) {
      JsonObject stack = element.getAsJsonObject();
      JsonObject location = stack.getAsJsonObject("location");
      if (location != null
          && locationId.equals(location.get("id").getAsString())
          && stack.has("totalAmount")
          && !stack.get("totalAmount").isJsonNull()) {
        sum += stack.get("totalAmount").getAsDouble();
      }
    }
    return sum;
  }

  /**
   * Counts the stacks of a material.
   *
   * @param stacks the stacks of one material
   * @return the number of stacks
   */
  private static int stackCount(JsonArray stacks) {
    return stacks.size();
  }
}

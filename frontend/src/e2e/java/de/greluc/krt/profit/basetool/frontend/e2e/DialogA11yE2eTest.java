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

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.TimeoutError;
import de.greluc.krt.profit.basetool.testsupport.web.FrontendPageRoutes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Checks the dialog contract on every dialog the app renders (REQ-UI-013, ADR-0177): modal opening,
 * focus inside, inert background, and closing via Escape and ✕.
 *
 * <p>Every declared {@code modalId} must be exercised or listed in {@link #UNREACHED}. The page
 * walk also collects every Trusted Types violation the report-only policy raises (ADR-0239) and
 * fails on any; a planted violation on the first page proves the collector hears them.
 */
@Tag("e2e")
class DialogA11yE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  /** Canonical IRIDIUM Squadron id, the org unit the seeded job order is placed with. */
  private static final String IRIDIUM_ID = "00000000-0000-0000-0000-000000000001";

  /** The refinery-hosting location {@code E2eStackExtension} seeds into the catalog. */
  private static final String REFINERY_HUB = "E2E Refinery Hub";

  /** The dialog under test in the opener flow, and the button that opens it. */
  private static final String DIALOG = "ship-modal";

  private static final String OPENER = "add-ship-btn";

  /**
   * Dialogs a template declares that a freshly seeded stack does not render, each with the reason.
   * An entry here is a known gap in this test's reach, not in the dialog: the shell is still the
   * wrapper's, which {@code SingleModalShapeTest} asserts statically.
   */
  private static final Map<String, String> UNREACHED = Map.of();

  /**
   * The dialogs the page shell renders on every page. They are checked on the first page only;
   * every other dialog is checked on each page that renders it.
   */
  private static final Set<String> SHELL_DIALOGS =
      Set.of("nav-palette", "nav-shortcuts", "org-unit-changed-modal", "unsaved-changes-modal");

  /** How long a dialog may take to close, or a close handler to leave the page. */
  private static final double CLOSE_TIMEOUT_MILLIS = 5_000;

  /** The binding the violation collector reports through. */
  private static final String TRUSTED_TYPES_BINDING = "__krtTrustedTypesViolation";

  /**
   * Registered before every page script: forwards each Trusted Types violation, enforced or
   * report-only, to {@link #TRUSTED_TYPES_BINDING}.
   */
  private static final String TRUSTED_TYPES_COLLECTOR =
      """
      document.addEventListener('securitypolicyviolation', (e) => {
        if (e.effectiveDirective !== 'require-trusted-types-for'
            && e.effectiveDirective !== 'trusted-types') {
          return;
        }
        window.__krtTrustedTypesViolation(
          e.effectiveDirective + ' ' + e.sample + ' at ' + e.sourceFile + ':' + e.lineNumber);
      });
      """;

  /** Writes a string into an HTML sink, which every Trusted Types policy mode reports. */
  private static final String TRUSTED_TYPES_CANARY =
      """
      () => {
        try {
          document.createElement('div').innerHTML = '<b>krt-trusted-types-canary</b>';
        } catch (_enforced) {
        }
      }
      """;

  /** Detail pages reached by the seeded entities' ids; filled in {@link #setUp}. */
  private static final List<String> SEEDED_DETAILS = new ArrayList<>();

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the browser and seeds one entity per detail page that renders dialogs. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    if (STACK.managesStack()) {
      BackendSeeder seeder = new BackendSeeder();
      seeder.ensureIridiumMembership(USERNAME, PASSWORD);
      RouteTool.switchOn(browser, STACK.baseUrl(), USERNAME, PASSWORD);
      SEEDED_DETAILS.add("/trade-routes/code/0000000000");
      String missionId = seeder.createMission(USERNAME, PASSWORD, "E2E Dialog Mission", false);
      SEEDED_DETAILS.add("/missions/" + missionId);
      String operationId = seeder.createOperation(USERNAME, PASSWORD, "E2E Dialog Operation");
      SEEDED_DETAILS.add("/operations/" + operationId);
      String jobMaterial = seeder.ensureJobOrderMaterial(USERNAME, PASSWORD, "E2E Dialog Material");
      String orderId =
          seeder.createJobOrder(
              USERNAME, PASSWORD, IRIDIUM_ID, "E2E Dialog Order", jobMaterial, 650, 100.0);
      SEEDED_DETAILS.add("/orders/" + orderId);
      String widget = seeder.seedOrderableItem("E2E Dialog Widget", jobMaterial);
      String itemOrderId =
          seeder.createItemJobOrder(USERNAME, PASSWORD, IRIDIUM_ID, "E2E Dialog Item", widget, 2);
      seeder.manufactureItemOrderLineFully(
          USERNAME,
          PASSWORD,
          itemOrderId,
          seeder.createLocation(USERNAME, PASSWORD, "E2E Dialog Loc " + UUID.randomUUID()));
      SEEDED_DETAILS.add("/orders/" + itemOrderId);
      JsonObject money = new JsonObject();
      money.addProperty("responsibleOrgUnitId", IRIDIUM_ID);
      money.addProperty("requestingOrgUnitId", IRIDIUM_ID);
      money.addProperty("handle", "E2E Dialog aUEC Order");
      money.addProperty("target", "100");
      String moneyOrder =
          seeder.postBody(USERNAME, PASSWORD, "/api/v1/orders/auec", money.toString());
      SEEDED_DETAILS.add(
          "/orders/"
              + JsonParser.parseString(moneyOrder).getAsJsonObject().get("id").getAsString());
      String specialCommandId =
          seeder.createSpecialCommand(USERNAME, PASSWORD, "E2E Dialog SK", "EDSK");
      seeder.moveOrgUnitToProfit(USERNAME, PASSWORD, specialCommandId);
      String skOrderId =
          seeder.createJobOrder(
              USERNAME, PASSWORD, specialCommandId, "E2E Dialog SK Order", jobMaterial, 650, 100.0);
      SEEDED_DETAILS.add("/orders/" + skOrderId);
      SEEDED_DETAILS.add("/organisation/special-commands/" + specialCommandId);
      String orgUnitAccountId =
          seeder.ensureOrgUnitBankAccount(USERNAME, PASSWORD, "E2E Dialog OU Account", IRIDIUM_ID);
      SEEDED_DETAILS.add("/org-unit-bank/accounts/" + orgUnitAccountId);
      seeder.raiseBankDepositRequest(USERNAME, PASSWORD, orgUnitAccountId, 100);
      String hub = seeder.findLocationIdByName(USERNAME, PASSWORD, REFINERY_HUB);
      String refineryMaterial =
          seeder.createRefineryMaterial(USERNAME, PASSWORD, "E2E Dialog Refinery Material");
      String refineryOrderId =
          seeder.createRefineryOrder(USERNAME, PASSWORD, hub, refineryMaterial, null, null);
      SEEDED_DETAILS.add("/refinery-orders/" + refineryOrderId);
      String accountId =
          seeder.createBankAccount(USERNAME, PASSWORD, "E2E Dialog Account", "SPECIAL");
      SEEDED_DETAILS.add("/bank/accounts/" + accountId);
      String purchasingSuffix = UUID.randomUUID().toString().substring(0, 8);
      String purchasingNeed =
          seeder.preparePurchasing(USERNAME, PASSWORD, "dialog" + purchasingSuffix);
      String dealId =
          seeder.createPurchasingDeal(
              USERNAME, PASSWORD, purchasingNeed, "E2E Dialog Partner " + purchasingSuffix);
      SEEDED_DETAILS.add("/purchasing/deals/" + dealId);
      String adminId = seeder.getUserId(USERNAME, PASSWORD);
      SEEDED_DETAILS.add("/admin/members/" + adminId + "/hangar");
      SEEDED_DETAILS.add("/admin/members/" + adminId + "/home-location");
      String shipId =
          seeder.seedShipWithSlots(USERNAME, PASSWORD, "E2E Dialog Ship " + UUID.randomUUID());
      SEEDED_DETAILS.add("/hangar/ships/" + shipId + "/loadouts");
      SEEDED_DETAILS.add(
          "/loadouts/code/" + seeder.shareNewLoadout(USERNAME, PASSWORD, shipId, "E2E Dialog"));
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

  /**
   * Opens the hangar's add-ship dialog through its real button, checks the modal state, the inert
   * background and the focus containment, closes it with Escape, checks focus came back to the
   * button, and opens it again.
   */
  @Test
  @Tag("browser-sensitive")
  void aDialogIsModalClosesOnEscapeReturnsFocusAndReopens() {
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
        page.locator("#" + OPENER).click();

        assertThat(evaluate(page, "d => d.matches(':modal') && d.open"))
            .as("the dialog is shown with showModal(), in the top layer")
            .isEqualTo(true);
        assertThat(evaluate(page, "d => d.contains(document.activeElement)"))
            .as("focus moved into the dialog")
            .isEqualTo(true);
        assertThat(
                page.evaluate(
                    "() => { const b = document.getElementById('"
                        + OPENER
                        + "'); b.focus(); return document.activeElement === b; }"))
            .as("the page behind the dialog is inert: its controls cannot take focus")
            .isEqualTo(false);

        for (int i = 0; i < 12; i++) {
          page.keyboard().press("Tab");
          assertThat(
                  evaluate(
                      page,
                      "d => d.contains(document.activeElement)"
                          + " || document.activeElement === document.body"
                          + " || document.activeElement === null"))
              .as("Tab #%d never lands on a control behind the dialog", i + 1)
              .isEqualTo(true);
        }

        page.keyboard().press("Escape");
        assertThat(evaluate(page, "d => !d.open && getComputedStyle(d).display === 'none'"))
            .as("Escape closed the dialog, both its modal state and its display")
            .isEqualTo(true);
        assertThat(page.evaluate("() => document.activeElement && document.activeElement.id"))
            .as("focus returned to the button that opened the dialog")
            .isEqualTo(OPENER);

        page.locator("#" + OPENER).click();
        assertThat(evaluate(page, "d => d.open && getComputedStyle(d).display !== 'none'"))
            .as("the dialog opens again after an Escape close")
            .isEqualTo(true);
        page.locator("#" + DIALOG + " .krt-modal-close").click();
        assertThat(evaluate(page, "d => !d.open && getComputedStyle(d).display === 'none'"))
            .as("the close control closes it through the same contract")
            .isEqualTo(true);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(page, "dialog-a11y");
        throw failure;
      }
    }
  }

  /**
   * Visits every page route and seeded detail page, checks every rendered dialog, and fails once
   * with all findings, including declared dialogs neither exercised nor in {@link #UNREACHED}.
   */
  @Test
  @Timeout(value = 8, unit = TimeUnit.MINUTES)
  void everyDialogFollowsTheContract() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    List<String> findings = new ArrayList<>();
    Set<String> exercised = new TreeSet<>();
    Set<String> visited = new TreeSet<>();
    List<String> violations = new CopyOnWriteArrayList<>();
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(storageState))) {
      context.exposeBinding(
          TRUSTED_TYPES_BINDING,
          (source, args) -> {
            violations.add(source.page().url() + " -> " + args[0]);
            return null;
          });
      context.addInitScript(TRUSTED_TYPES_COLLECTOR);
      Page page = context.newPage();
      assertTheCollectorHearsAViolation(page, baseUrl, violations);
      List<String> paths = new ArrayList<>(FrontendPageRoutes.PAGES);
      paths.addAll(SEEDED_DETAILS);
      for (int i = 0; i < paths.size(); i++) {
        String path = paths.get(i);
        if (!visited.add(path)) {
          continue;
        }
        try {
          E2eSupport.navigate(page, baseUrl + path);
          String detail = firstDetailLink(page, FrontendPageRoutes.detailPrefixOf(path));
          if (detail != null && !visited.contains(detail)) {
            paths.add(detail);
          }
          for (String id : dialogIds(page)) {
            if (SHELL_DIALOGS.contains(id) && exercised.contains(id)) {
              continue;
            }
            checkDialog(page, baseUrl, path, id, findings);
            exercised.add(id);
          }
        } catch (PlaywrightException failure) {
          findings.add(path + ": could not be checked: " + firstLine(failure.getMessage()));
        }
      }
    }

    List<String> unreached = new ArrayList<>();
    for (String declared : declaredDialogIds()) {
      boolean covered = exercisedAny(exercised, declared) || UNREACHED.containsKey(declared);
      if (!covered) {
        unreached.add(declared);
      }
    }
    System.out.printf(
        "[E2E][dialogs] %d dialogs exercised on %d pages, %d Trusted Types violations%n",
        exercised.size(), visited.size(), violations.size());
    assertThat(violations)
        .as(
            "no page writes a DOM sink without a Trusted Types policy value (ADR-0239): use"
                + " krtHtml.set, krtFetch.setTrustedHtml or replaceChildren")
        .isEmpty();
    assertThat(findings)
        .as("every dialog follows the one dialog contract (REQ-UI-013, ADR-0177)")
        .isEmpty();
    assertThat(unreached)
        .as(
            "every dialog a template declares is exercised here, or listed in UNREACHED with the"
                + " reason a seeded stack cannot show it")
        .isEmpty();
  }

  /**
   * Plants one Trusted Types violation on the home page and waits for the collector to report it,
   * then forgets it, so the walk below cannot pass because the report-only policy or the collector
   * went missing. A browser engine without Trusted Types reports nothing to collect; Chromium must
   * have them.
   *
   * @param page the page
   * @param baseUrl the frontend origin
   * @param violations the collected violations
   */
  private static void assertTheCollectorHearsAViolation(
      Page page, String baseUrl, List<String> violations) {
    E2eSupport.navigate(page, baseUrl + "/");
    boolean supported =
        Boolean.TRUE.equals(page.evaluate("() => typeof window.trustedTypes !== 'undefined'"));
    if (!supported) {
      assertThat(browser.browserType().name())
          .as("Chromium ships Trusted Types; the collector must be proven there")
          .isNotEqualTo("chromium");
      System.out.printf(
          "[E2E][dialogs] %s has no Trusted Types; the collector stays silent%n",
          browser.browserType().name());
      return;
    }
    page.evaluate(TRUSTED_TYPES_CANARY);
    for (int i = 0; i < 50 && violations.isEmpty(); i++) {
      page.waitForTimeout(100);
    }
    assertThat(violations)
        .as(
            "the planted innerHTML write is reported; the Content-Security-Policy-Report-Only"
                + " header or the violation collector is missing")
        .anyMatch(v -> v.contains("require-trusted-types-for"));
    violations.clear();
  }

  /**
   * Runs the contract on one dialog of the current page.
   *
   * @param page the page
   * @param baseUrl the frontend origin
   * @param path the app-relative path the page was loaded from, for the finding and a reload
   * @param id the dialog's id
   * @param findings where each broken expectation is recorded
   */
  private static void checkDialog(
      Page page, String baseUrl, String path, String id, List<String> findings) {
    String where = path + " #" + id + ": ";
    Object shape =
        page.evaluate(
            """
            (id) => {
              const d = document.getElementById(id);
              window.__krtDialogProbe = true;
              window.krtModal.open(d);
              const head = d.querySelector(':scope > .krt-modal > .krt-modal-head');
              const h2 = head && head.querySelector(':scope > h2');
              const x = head && head.querySelector(':scope > button.krt-modal-close');
              const labelledBy = d.getAttribute('aria-labelledby');
              const name = labelledBy
                ? (document.getElementById(labelledBy) || {}).textContent
                : d.getAttribute('aria-label');
              const problems = [];
              if (!(d.open && d.matches(':modal'))) problems.push('not shown modally');
              if (!d.contains(document.activeElement)) problems.push('focus did not move into it');
              if (!h2 || !h2.textContent.trim()) problems.push('no <h2> title in its head');
              if (!x || !x.getAttribute('aria-label')) problems.push('no labelled close control');
              if (!name || !name.trim()) problems.push('no accessible name');
              if (x && x.getClientRects().length === 0) problems.push('its close control is not visible');
              return problems.join(', ');
            }
            """,
            id);
    String problems = String.valueOf(shape);
    if (!problems.isEmpty()) {
      findings.add(where + problems);
    }
    if (!closedOrLeft(page, id, () -> page.keyboard().press("Escape"))) {
      findings.add(where + "Escape did not close it");
      forceClose(page, id);
    }
    reloadIfLeft(page, baseUrl, path);
    page.evaluate(
        "(id) => { window.__krtDialogProbe = true;"
            + " window.krtModal.open(document.getElementById(id)); }",
        id);
    try {
      Locator close = page.locator("#" + id + " > .krt-modal > .krt-modal-head > .krt-modal-close");
      if (!closedOrLeft(
          page, id, () -> close.click(new Locator.ClickOptions().setTimeout(5_000)))) {
        findings.add(where + "its ✕ did not close it");
        forceClose(page, id);
      }
    } catch (PlaywrightException failure) {
      findings.add(where + "its ✕ could not be clicked: " + firstLine(failure.getMessage()));
      forceClose(page, id);
    }
    reloadIfLeft(page, baseUrl, path);
  }

  /**
   * Runs a close action and reports whether the dialog closed — or the page navigated away, which
   * some close handlers do on purpose (a server-driven dialog that drops its query parameter) and
   * which also ends it. A navigation the handler started has completed on return.
   *
   * @param page the page showing the dialog
   * @param id the dialog's id
   * @param close the action that closes it
   * @return whether the dialog is gone within {@link #CLOSE_TIMEOUT_MILLIS}
   */
  private static boolean closedOrLeft(Page page, String id, Runnable close) {
    AtomicBoolean leaving = new AtomicBoolean();
    Consumer<Request> onRequest =
        request -> {
          if (request.isNavigationRequest() && request.frame().equals(page.mainFrame())) {
            leaving.set(true);
          }
        };
    page.onRequest(onRequest);
    try {
      close.run();
      if (!closes(page, id)) {
        return false;
      }
      settleUnlessLeaving(page, leaving);
      if (leaving.get()) {
        page.waitForFunction(
            "() => !window.__krtDialogProbe && document.readyState === 'complete'");
      }
      return true;
    } finally {
      page.offRequest(onRequest);
    }
  }

  /**
   * Waits until the dialog is closed or its document is gone.
   *
   * @param page the page showing the dialog
   * @param id the dialog's id
   * @return whether that happened within {@link #CLOSE_TIMEOUT_MILLIS}
   */
  private static boolean closes(Page page, String id) {
    try {
      page.waitForFunction(
          "(id) => { if (!window.__krtDialogProbe) return true;"
              + " const d = document.getElementById(id);"
              + " return !d || (!d.open && getComputedStyle(d).display === 'none'); }",
          id,
          new Page.WaitForFunctionOptions().setTimeout(CLOSE_TIMEOUT_MILLIS));
      return true;
    } catch (TimeoutError _) {
      return false;
    }
  }

  /**
   * Gives the close handlers time to act, unless one of them navigates and so ends the round trip.
   *
   * @param page the page whose dialog closed
   * @param leaving set once the main frame requested a navigation
   */
  private static void settleUnlessLeaving(Page page, AtomicBoolean leaving) {
    try {
      E2eSupport.settle(page);
    } catch (PlaywrightException interrupted) {
      if (!leaving.get()) {
        throw interrupted;
      }
    }
  }

  /** Closes a dialog that failed to close itself, so the next check starts from a clean page. */
  private static void forceClose(Page page, String id) {
    page.evaluate(
        "(id) => { const d = document.getElementById(id); if (d) window.krtModal.close(d); }", id);
  }

  /** Reloads the page when a close handler navigated away from it. */
  private static void reloadIfLeft(Page page, String baseUrl, String path) {
    if (!Boolean.TRUE.equals(page.evaluate("() => window.__krtDialogProbe === true"))) {
      E2eSupport.navigate(page, baseUrl + path);
    }
  }

  /** The ids of every dialog the current page renders. */
  private static List<String> dialogIds(Page page) {
    Object ids =
        page.evaluate(
            "() => Array.from(document.querySelectorAll('dialog.krt-modal-overlay[id]'))"
                + ".map(d => d.id)");
    return ids instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
  }

  /**
   * The first detail link the current list page renders, as {@code TouchClassLayoutE2eTest} finds
   * it: an href under the list's prefix whose last segment is an id.
   */
  private static String firstDetailLink(Page page, String listPath) {
    if ("/".equals(listPath)) {
      return null;
    }
    Object href =
        page.evaluate(
            """
            (prefix) => {
              for (const a of document.querySelectorAll('a[href]')) {
                const path = new URL(a.getAttribute('href'), location.origin).pathname;
                if (!path.startsWith(prefix + '/')) continue;
                const rest = path.slice(prefix.length + 1);
                if (rest.length >= 6 && /^[0-9a-fA-F-]+$/.test(rest)) return path;
              }
              return null;
            }
            """,
            listPath);
    return href instanceof String s ? s : null;
  }

  /**
   * Returns every {@code modalId} the templates pass to the modal wrapper; an id built from {@code
   * 'literal-' + ${…}} is returned as the prefix {@code literal-*}, and a bare expression is
   * skipped.
   */
  private static Set<String> declaredDialogIds() {
    Path templates =
        repoRoot().resolve("frontend/src/main/resources/templates").toAbsolutePath().normalize();
    Pattern modalId = Pattern.compile("modal-wrapper :: modal\\(modalId='([^']*)'(\\s*\\+)?");
    Set<String> ids = new TreeSet<>();
    try (Stream<Path> tree = Files.walk(templates)) {
      for (Path template : tree.filter(p -> p.toString().endsWith(".html")).toList()) {
        Matcher m = modalId.matcher(Files.readString(template, StandardCharsets.UTF_8));
        while (m.find()) {
          ids.add(m.group(2) == null ? m.group(1) : m.group(1) + "*");
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ids;
  }

  /**
   * Whether a declared id was exercised: exactly, or — for a prefix id ending in {@code *} — by any
   * dialog whose id starts with the prefix.
   */
  private static boolean exercisedAny(Set<String> exercised, String declared) {
    if (declared.endsWith("*")) {
      String prefix = declared.substring(0, declared.length() - 1);
      return exercised.stream().anyMatch(id -> id.startsWith(prefix));
    }
    return exercised.contains(declared);
  }

  /** The repository root: the nearest ancestor of the working directory with docker-compose.yml. */
  private static Path repoRoot() {
    for (Path p = Paths.get("").toAbsolutePath(); p != null; p = p.getParent()) {
      if (Files.exists(p.resolve("docker-compose.yml"))) {
        return p;
      }
    }
    throw new IllegalStateException("repository root not found");
  }

  /** The first line of a Playwright message, which is the useful one. */
  private static String firstLine(String message) {
    return message == null ? "" : message.lines().findFirst().orElse("");
  }

  /**
   * Evaluates a predicate against the dialog under test of the opener flow.
   *
   * @param page the page
   * @param predicate a JavaScript arrow function taking the dialog element
   * @return the predicate's result
   */
  private static Object evaluate(Page page, String predicate) {
    return page.evaluate("(" + predicate + ")(document.getElementById('" + DIALOG + "'))");
  }
}

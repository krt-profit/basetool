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
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.WebSocketRoute;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exercises the collection filters and selection with the shipped browser modules. */
@Tag("e2e")
@Tag("browser-sensitive")
class BlueprintCategoryE2eTest {
  private static final String COLLECTION =
      """
      <!doctype html><html lang="de"><head><meta charset="utf-8">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/kernel/filters.css">
      <link rel="stylesheet" href="/css/personalinventory/personal-inventory.css">
      <script src="/js/kernel/krt-client-error.js"></script>
      <script>
      window.krtBlueprintsRecipeI18n = {craftableLabel:'Craftbar',notEvaluated:'Offen',countTemplate:'{0}x'};
      </script>
      <script type="module" src="/js/kernel/krt-filter-panel.js"></script>
      <script type="module" src="/js/kernel/krt-filter-chips.js"></script>
      <script type="module" src="/js/personalinventory/personal-inventory-blueprints-recipe.js"></script>
      </head><body><main><section class="list-panel">
      <form id="krt-bp-filter-form"><div class="toolbar">
      <input type="search" id="krt-bp-q" placeholder="In meinen Blueprints suchen">
      <div data-filter-chip-ignore><label><input type="radio" name="bpScope" value="" checked>Alle</label>
      <label><input type="radio" name="bpScope" value="craftable">Craftbar</label></div>
      <div class="filter-popover">
      <button class="btn btn-ghost filter-toggle" type="button" aria-controls="categories">Filter</button>
      <div class="filter-panel filter-popover__panel" id="categories" data-filter-panel="blueprints">
      <label for="blueprint-category">Kategorie</label>
      <select id="blueprint-category" name="category">
      <option value="">Alle Kategorien</option><option value="SIGHTS">Visiere</option>
      <option value="TOOLS">Werkzeuge</option></select></div></div></div>
      <div class="filter-chips" data-filter-chips data-filter-form="krt-bp-filter-form" data-remove-label="Entfernen" hidden></div></form>
      <div id="krt-bp-list"><div id="krt-bp-md" class="master-detail krt-bp-md">
      <div class="master-list"><div id="krt-bp-master-rows">
      <button class="master-row" data-id="a" data-name="Pyro" data-category="TOOLS">Pyro</button>
      <button class="master-row" data-id="b" data-name="Delta" data-category="SIGHTS">Delta</button>
      <button class="master-row" data-id="c" data-name="Gamma" data-category="SIGHTS">Gamma</button>
      </div><div id="krt-bp-filter-empty" hidden>Keine Treffer</div></div></div></div>
      </section></main></body></html>
      """;

  @Test
  void catalogueChangeDefersListReplacementWhenFocusMovesDuringTheRead() {
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context = browser.newContext()) {
      context.route(
          "https://collection.test/**", route -> StaticFixtureServer.serve(route, COLLECTION));
      Page page = context.newPage();
      page.setDefaultTimeout(7500);
      page.addInitScript("window.krtLiveSyncI18n = {updatesAvailable:'Refresh'};");
      var socket = new AtomicReference<WebSocketRoute>();
      var pending = new AtomicReference<Route>();
      page.routeWebSocket(
          "wss://collection.test/ws/sync",
          ws ->
              ws.onMessage(frame -> {
                ws.send(
                    """
                    {"type":"subscribed","topic":"catalogue","missed":false}
                    """);
                socket.set(ws);
              }));
      page.route("**/*fragment=list*", pending::set);
      page.navigate("https://collection.test/");
      page.waitForCondition(() -> socket.get() != null);
      var row = page.locator("[data-id=b]");
      row.focus();
      socket
          .get()
          .send(
              """
              {"type":"changed","topic":"catalogue","sections":["catalogue"]}
              """);
      var pill = page.locator("#krt-livesync-pill");
      assertThat(pill).isVisible();
      assertThat(row).isFocused();
      org.junit.jupiter.api.Assertions.assertNull(pending.get());
      page.locator("#krt-bp-q").focus();
      pill.click();
      page.waitForCondition(() -> pending.get() != null);
      row.focus();
      var updated =
          new Route.FulfillOptions().setContentType("text/html").setBody("<p>Updated</p>");
      pending.getAndSet(null).fulfill(updated);
      assertThat(pill).isVisible();
      assertThat(row).isFocused();
      page.locator("#krt-bp-q").focus();
      pill.click();
      page.waitForCondition(() -> pending.get() != null);
      pending.get().fulfill(updated);
      assertThat(page.locator("#krt-bp-list")).hasText("Updated");
      assertThat(pill).isHidden();
    }
  }

  @Test
  void savedCraftableFilterPreservesLinkedSelectionUntilFreshCountsRuleItOut() {
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context = browser.newContext()) {
      context.route(
          "https://collection.test/**", route -> StaticFixtureServer.serve(route, COLLECTION));
      Page page = context.newPage();
      page.addInitScript(
          """
          window.krtBlueprintsEndpoints = {craftability:'/craftability'};
          localStorage.setItem('personal_blueprints_toggles', JSON.stringify({craftable:true}));
          """);
      String endpoint = "https://collection.test/craftability?*";
      page.route(
          endpoint,
          route ->
              route.fulfill(
                  new Route.FulfillOptions()
                      .setContentType("application/json")
                      .setBody(
                          """
                          [{"blueprintId":"b","recipeResolved":true,"hasResourceIngredients":true,"craftable":1,"craftableWithRefinery":1},
                           {"blueprintId":"c","recipeResolved":true,"hasResourceIngredients":true,"craftable":1,"craftableWithRefinery":1}]
                          """)));
      page.navigate("https://collection.test/?bp=c");
      assertThat(page.locator("[data-id=c]")).hasAttribute("data-craft", "ok");
      assertThat(page.locator(".master-row:visible")).hasCount(2);
      assertThat(page.locator("[data-id=c].is-active")).isVisible();
      assertThat(page).hasURL("https://collection.test/?bp=c");
      page.unroute(endpoint);
      page.route(
          endpoint,
          route ->
              route.fulfill(
                  new Route.FulfillOptions().setContentType("application/json").setBody("[]")));
      page.reload();
      assertThat(page.locator("[data-id=c]")).hasAttribute("data-craft", "na");
      assertThat(page.locator("#krt-bp-filter-empty")).isVisible();
      assertThat(page.locator(".master-row.is-active")).hasCount(0);
      assertThat(page).hasURL("https://collection.test/");
    }
  }

  @Test
  void availabilityCategoryRestartsPagingInPlaceKeepingSearchAndSize() {
    String html =
        """
        <!doctype html><html lang="en"><head>
        <script type="module" src="/js/blueprint/blueprint-overview.js"></script>
        </head><body>
        <form id="bp-overview-filter-form" action="/blueprint-overview">
        <input type="search" name="search" value="A+B">
        <select name="category"><option value="">All</option><option value="TOOLS">Tools</option></select>
        </form>
        <div id="bp-overview-results"></div></body></html>
        """;
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context = browser.newContext()) {
      context.route("https://collection.test/**", route -> StaticFixtureServer.serve(route, html));
      Page page = context.newPage();
      page.route(
          "https://collection.test/blueprint-overview?*",
          route ->
              route.fulfill(
                  new Route.FulfillOptions().setContentType("text/html").setBody("<p>Pyro</p>")));
      page.navigate("https://collection.test/?page=2&size=50");
      page.locator("select").selectOption("TOOLS");
      assertThat(page.locator("#bp-overview-results")).hasText("Pyro");
      assertThat(page)
          .hasURL("https://collection.test/blueprint-overview?search=A%2BB&category=TOOLS&size=50");
      page.locator("select").selectOption("");
      assertThat(page).hasURL("https://collection.test/blueprint-overview?search=A%2BB&size=50");
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {375, 820, 1280, 2560})
  void categoryCombinesWithSearchAndSurvivesListReplacement(int width) {
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context =
            browser.newContext(new Browser.NewContextOptions().setViewportSize(width, 812))) {
      context.route(
          "https://collection.test/**", route -> StaticFixtureServer.serve(route, COLLECTION));
      Page page = context.newPage();
      page.setDefaultTimeout(5000);
      page.navigate("https://collection.test/");
      assertThat(page.locator(".master-row.is-active")).hasText("Pyro");
      page.locator(".filter-toggle").click();
      page.locator("#blueprint-category").selectOption("SIGHTS");
      page.keyboard().press("Escape");
      assertThat(page.locator(".master-row:visible")).hasCount(2);
      assertThat(page.locator(".master-row.is-active")).hasText("Delta");
      assertThat(page.locator(".filter-chip")).isVisible();
      E2eSupport.capture(page, "blueprint-category-" + width);
      page.locator("#krt-bp-q").fill("GAM");
      assertThat(page.locator(".master-row:visible")).hasText("Gamma");
      page.route(
          "https://collection.test/craftability?*",
          route ->
              route.fulfill(
                  new Route.FulfillOptions()
                      .setContentType("application/json")
                      .setBody(
                          """
                          [{"blueprintId":"b","recipeResolved":true,"hasResourceIngredients":true,
                            "craftable":1,"craftableWithRefinery":1}]
                          """)));
      page.evaluate(
          """
          () => {
            window.krtBlueprintsEndpoints = {craftability:'/craftability'};
            const container = document.getElementById('krt-bp-list');
            const copy = container.firstElementChild.cloneNode(true);
            copy.querySelectorAll('.master-row').forEach(row => row.hidden = false);
            container.replaceChildren(copy);
            document.dispatchEvent(new CustomEvent('krt:swapped', {detail: {container}}));
          }
          """);
      assertThat(page.locator(".master-row:visible")).hasCount(1);
      assertThat(page.locator("[data-id=c]")).isVisible();
      assertThat(page.locator("[data-id=b]")).hasAttribute("data-craft", "ok");
      page.locator("input[value=craftable]").check();
      assertThat(page.locator("#krt-bp-filter-empty")).isVisible();
      page.locator("#krt-bp-q").fill("");
      assertThat(page.locator(".master-row:visible")).hasCount(1);
      assertThat(page.locator("[data-id=b]")).isVisible();
      page.locator("input[name=bpScope][value='']").check();
      page.locator("#krt-bp-q").fill("Pyro");
      assertThat(page.locator("#krt-bp-filter-empty")).isVisible();
      assertThat(page.locator(".master-row.is-active")).hasCount(0);
      page.evaluate(
          """
          () => {
            document.querySelector('input[name=bpScope]:checked').dispatchEvent(new Event('change', {bubbles:true}));
            document.querySelector('.filter-chip').focus();
            return new Promise(resolve => requestAnimationFrame(resolve));
          }
          """);
      assertThat(page.locator(".filter-chip")).isFocused();
      page.locator(".filter-chip").click();
      assertThat(page.locator(".master-row:visible")).hasCount(1);
      assertThat(page.locator("[data-id=a].is-active")).isVisible();
    }
  }
}

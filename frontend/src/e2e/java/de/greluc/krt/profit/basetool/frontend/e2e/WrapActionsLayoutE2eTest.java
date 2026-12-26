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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ReducedMotion;
import java.util.List;
import org.assertj.core.api.SoftAssertions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks without a stack that a list table whose rows carry several actions keeps every action and
 * setting inside its box beside long names and technical keys, that wrapped actions keep a gap,
 * that an empty cell takes no room on a phone, and that a refused field shows the danger border
 * with and without focus (REQ-UI-027 rule 6).
 */
@Tag("e2e")
@Tag("browser-sensitive")
class WrapActionsLayoutE2eTest {

  private static final String ORIGIN = "https://wrap-actions.test";

  /**
   * Two list tables as the admin starmap renders them: an object with its storage-place action and
   * its visibility setting, and a UEX place without a star system and with all three link actions.
   */
  private static final String FIXTURE =
      """
      <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/pages/catalogue/admin-starmap.css">
      </head><body><main>
      <div class="card card--flush"><div class="table-responsive">
      <table class="data-table data-table--stack data-table--wrap-actions">
        <thead><tr><th>Name</th><th>P4K-Daten</th><th class="cell-status">Sichtbarkeit</th>
          <th class="cell-actions">Einstellung</th></tr></thead>
        <tbody><tr>
          <td><span class="cell-title">Forschungsaußenposten der Vereinigten Bergbaugesellschaft</span>
            <span class="cell-sub data-value--mono">%1$s</span></td>
          <td><span>Typ: Outpost · System: stanton</span><span class="cell-sub">Position: ja</span>
            <span class="cell-sub">Im Spiel ausgeblendet: nein</span></td>
          <td class="cell-status starmap-phone-label" data-label="Sichtbarkeit">
            <span class="chip chip--success">sichtbar</span></td>
          <td class="cell-actions">
            <button type="button" class="btn btn-ghost btn-xs">Lagerort anlegen</button>
            <span class="starmap-override starmap-phone-label" data-label="Einstellung">
              <select aria-label="Einstellung"><option>Nach Regel</option>
                <option>Ausgeblendet</option></select></span></td>
        </tr></tbody>
      </table></div></div>
      <div class="card card--flush"><div class="table-responsive">
      <table class="data-table data-table--stack data-table--wrap-actions">
        <thead><tr><th>UEX-Name</th><th>System</th><th>Verknüpftes Objekt</th>
          <th class="cell-actions">Aktionen</th></tr></thead>
        <tbody><tr>
          <td><span class="cell-title">Forschungsaußenposten der Vereinigten Bergbaugesellschaft</span></td>
          <td id="empty-cell" data-label="System"></td>
          <td data-label="Verknüpftes Objekt"><span class="data-value--mono">Stanton3_Area18</span>
            <span class="chip chip--info">manuell</span></td>
          <td class="cell-actions">
            <button type="button" class="btn btn-ghost btn-xs">Verknüpfen</button>
            <button type="button" class="btn btn-quiet-danger btn-xs">Lösen</button>
            <button type="button" class="btn btn-ghost btn-xs">An Import zurückgeben</button></td>
        </tr></tbody>
      </table></div></div>
      <input type="text" id="refused" class="input-error" aria-label="Name">
      </main></body></html>
      """
          .formatted("Stanton_TSG_QuantumValleyExtractionStation_Research_Outpost_Large_022");

  /** Names every action or setting that reaches past its table's box, or that takes no room. */
  private static final String CUT_OFF =
      """
      () => [...document.querySelectorAll('.cell-actions :is(button, select)')].filter(control => {
        const box = control.closest('.table-responsive').getBoundingClientRect();
        const own = control.getBoundingClientRect();
        return own.width === 0 || own.left < box.left - 0.5 || own.right > box.right + 0.5;
      }).map(control => control.getAttribute('aria-label') || control.textContent.trim())
      """;

  /** The vertical gaps between two neighbouring actions of a cell that lie on different lines. */
  private static final String LINE_GAPS =
      """
      () => [...document.querySelectorAll('td.cell-actions')].flatMap(cell => {
        const boxes = [...cell.querySelectorAll('button, select')]
          .map(control => control.getBoundingClientRect());
        return boxes.slice(1).map((box, index) => [boxes[index], box])
          .filter(([before, after]) => after.top >= before.bottom - 0.5)
          .map(([before, after]) => Math.round(after.top - before.bottom));
      })
      """;

  /** The least gap between two lines of actions, in CSS pixels ({@code --space-1}). */
  private static final int LINE_GAP = 4;

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the configured browser. */
  @BeforeAll
  static void openBrowser() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, false);
  }

  /** Releases the browser and the Playwright driver process. */
  @AfterAll
  static void closeBrowser() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
  }

  /**
   * Asserts that every action and setting lies inside its table's box, that wrapped ones do not
   * touch, and that the empty cell shows only where the table keeps its columns.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @param stacked whether the rows stack at this width
   */
  @ParameterizedTest
  @CsvSource({"375,812,true", "810,1080,false", "1280,800,false"})
  void everyActionAndSettingLiesInsideTheBox(int width, int height, boolean stacked) {
    try (BrowserContext context = fixtureContext(width, height)) {
      Page page = openFixture(context);
      List<?> cutOff = (List<?>) page.evaluate(CUT_OFF);
      List<Integer> lineGaps =
          ((List<?>) page.evaluate(LINE_GAPS))
              .stream().map(gap -> ((Number) gap).intValue()).toList();
      SoftAssertions.assertSoftly(soft -> {
        soft.assertThat(page.locator(".cell-actions :is(button, select)").count()).isEqualTo(5);
        soft.assertThat(cutOff)
            .as("REQ-UI-027 rule 6: actions outside their box at %d px", width)
            .isEmpty();
        if (stacked) {
          soft.assertThat(lineGaps).as("wrapped actions at %d px", width).isNotEmpty();
        }
        soft.assertThat(lineGaps)
            .as("gaps between wrapped actions at %d px", width)
            .allSatisfy(gap -> assertThat(gap).isGreaterThanOrEqualTo(LINE_GAP));
        soft.assertThat(page.locator("#empty-cell").isVisible())
            .as("the empty cell takes room at %d px", width)
            .isEqualTo(!stacked);
      });
      E2eSupport.capture(page, "wrap-actions-" + width);
    }
  }

  /** Asserts that a refused field keeps the danger border when it takes the focus. */
  @Test
  void aRefusedFieldKeepsTheDangerBorderWithAndWithoutFocus() {
    try (BrowserContext context = fixtureContext(1280, 800)) {
      Page page = openFixture(context);
      Object danger =
          page.evaluate(
              """
              () => {
                const probe = document.createElement('span');
                probe.style.color = 'var(--color-danger)';
                document.body.append(probe);
                const colour = getComputedStyle(probe).color;
                probe.remove();
                return colour;
              }
              """);

      assertThat(borderOfTheRefusedField(page)).as("at rest").isEqualTo(danger);
      page.locator("#refused").focus();
      assertThat(borderOfTheRefusedField(page)).as("focused").isEqualTo(danger);
    }
  }

  /**
   * The settled border colour of the refused field.
   *
   * @param page the fixture page
   * @return the computed colour once its transitions have finished
   */
  private static @NotNull Object borderOfTheRefusedField(@NotNull Page page) {
    return page.evaluate(
        """
        () => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => {
          document.getAnimations().forEach(animation => animation.finish());
          done(getComputedStyle(document.querySelector('#refused')).borderTopColor);
        })))
        """);
  }

  /**
   * A context at the given viewport that answers the fixture origin from the checkout's assets.
   *
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   * @return the context; the caller closes it
   */
  private static @NotNull BrowserContext fixtureContext(int width, int height) {
    BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setViewportSize(width, height)
                .setReducedMotion(ReducedMotion.REDUCE));
    context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, FIXTURE));
    return context;
  }

  /**
   * Opens the fixture and waits for its fonts.
   *
   * @param context the fixture context
   * @return the loaded page
   */
  private static @NotNull Page openFixture(@NotNull BrowserContext context) {
    Page page = context.newPage();
    page.navigate(ORIGIN + "/");
    page.evaluate("() => document.fonts.ready.then(() => true)");
    return page;
  }
}

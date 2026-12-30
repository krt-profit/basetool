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
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.BoundingBox;
import java.io.IOException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Checks that the price matrix filters stay in the usable viewport. */
@Tag("e2e")
@Tag("browser-sensitive")
class FilterPanelLayoutE2eTest {
  @Test
  void splitDateAndTimeKeepTheHiddenFilterChipCurrent() {
    String html =
        """
        <!doctype html><html lang="en"><head>
        <script type="module" src="/js/kernel/krt-filter-chips.js"></script>
        </head><body>
        <form id="filters"><div class="datetime-split-group">
        <input type="hidden" name="start" data-chip-label="From">
        <input type="date" class="date-part"><input type="time" class="time-part">
        </div></form>
        <div data-filter-chips data-filter-form="filters" hidden></div></body></html>
        """;
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context =
            browser.newContext(new Browser.NewContextOptions().setTimezoneId("UTC"))) {
      context.route("https://filters.test/**", route -> StaticFixtureServer.serve(route, html));
      Page page = context.newPage();
      page.navigate("https://filters.test/");
      page.locator(".date-part").fill("2026-12-30");
      page.locator(".time-part").fill("12:30");
      var chip = page.locator(".filter-chip");
      PlaywrightAssertions.assertThat(chip).containsText("12:30");
      page.locator(".time-part").fill("14:20");
      PlaywrightAssertions.assertThat(chip).containsText("14:20");
      page.locator(".date-part").fill("");
      PlaywrightAssertions.assertThat(chip).hasCount(0);
    }
  }

  @ParameterizedTest
  @CsvSource({"pinned,1280", "pinned,1100", "pinned,2560", "rail,1440", "drawer,820", "drawer,375"})
  void dropdownClearsNavigation(String mode, int width) throws IOException {
    String toolbar =
        StaticFixtureServer.cut(
            "templates/catalogue/materials-overview.html",
            "<div class=\"toolbar mtx-toolbar\"",
            "<div class=\"mtx-category\">");
    String html =
        """
        <!doctype html><html lang="de"><head><meta charset="utf-8">
        <link rel="stylesheet" href="/css/kernel/styles.css">
        <link rel="stylesheet" href="/css/kernel/filters.css">
        <link rel="stylesheet" href="/css/catalogue/materials-overview.css">
        <script type="module" src="/js/kernel/krt-filter-panel.js"></script>
        </head><body data-nav-mode="%s"><nav class="nav-rail"></nav><aside class="sidebar"></aside>
        <main>%s</div></div></main></body></html>
        """
            .formatted(mode, toolbar);
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context =
            browser.newContext(new Browser.NewContextOptions().setViewportSize(width, 800))) {
      context.route("https://filters.test/**", route -> StaticFixtureServer.serve(route, html));
      Page page = context.newPage();
      page.navigate("https://filters.test/");
      double start =
          ((Number)
                  page.evaluate(
                      """
                      () => Math.max(0, ...Array.from(document.querySelectorAll('body[data-nav-mode=pinned] .sidebar, .nav-rail'),
                          nav => nav.getBoundingClientRect().right))
                      """))
              .doubleValue();
      for (String id : new String[] {"material", "system"}) {
        page.locator("#" + id + "Header").click();
        BoundingBox box = page.locator("#" + id + "Options").boundingBox();
        assertThat(box.x).isGreaterThanOrEqualTo(start);
        assertThat(box.x + box.width).isLessThanOrEqualTo(width);
        if (id.equals("material")) {
          E2eSupport.capture(page, "material-options-" + width);
        }
        page.keyboard().press("Escape");
      }
    }
  }
}

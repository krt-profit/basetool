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
import com.microsoft.playwright.options.BoundingBox;
import java.io.IOException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Checks without a stack that the drawing of the starmap shows its focus frame to the keyboard only
 * (REQ-MAP-027). It loads the shipped drawing element and stylesheets.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class StarmapFocusFrameE2eTest {

  private static final String ORIGIN = "https://starmap-focus.test";

  /** The frame of the design system: two pixels in house orange. */
  private static final String KEYBOARD_FRAME = "solid 2px rgb(231, 126, 35)";

  /** Reads the style of the outline around the drawing. */
  private static final String OUTLINE_STYLE =
      "() => getComputedStyle(document.getElementById('starmap-canvas')).outlineStyle";

  /** Reads the whole outline around the drawing. */
  private static final String OUTLINE =
      """
      () => {
        const style = getComputedStyle(document.getElementById('starmap-canvas'));
        return [style.outlineStyle, style.outlineWidth, style.outlineColor].join(' ');
      }
      """;

  private static final String PAGE =
      """
      <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
      <link rel="stylesheet" href="/css/kernel/styles.css">
      <link rel="stylesheet" href="/css/kernel/starmap.css">
      </head><body><div style="width: 600px; height: 300px">%s</div>
      <button type="button">Danach</button></body></html>
      """;

  /** Dragging the drawing with the mouse shows no frame, coming back to it by keyboard does. */
  @Test
  void theFrameShowsToTheKeyboardOnly() throws IOException {
    String html =
        PAGE.formatted(
            StaticFixtureServer.cut(
                "templates/starmap/starmap.html", "<svg class=\"map-page__canvas\"", "</svg>"));
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context = browser.newContext()) {
      context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, html));
      Page page = context.newPage();
      page.navigate(ORIGIN + "/");

      drag(page);
      assertThat(page.evaluate("() => document.activeElement.id"))
          .as("focused by the drag")
          .isEqualTo("starmap-canvas");
      assertThat(page.evaluate(OUTLINE_STYLE)).as("after a drag with the mouse").isEqualTo("none");

      page.keyboard().press("Tab");
      page.keyboard().press("Shift+Tab");
      assertThat(page.evaluate(OUTLINE)).as("by keyboard").isEqualTo(KEYBOARD_FRAME);
    }
  }

  /** The area around the map shows the same frame to the keyboard, and Tab leads on to the map. */
  @Test
  void theAreaAroundTheMapLeadsToTheMap() throws IOException {
    String html =
        PAGE.formatted(
            StaticFixtureServer.cut(
                    "templates/starmap/starmap.html",
                    "<section class=\"map-page__stage\"",
                    "</svg>")
                + "</section>");
    try (Playwright playwright = Playwright.create();
        Browser browser = E2eSupport.launchBrowser(playwright, false);
        BrowserContext context = browser.newContext()) {
      context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, html));
      Page page = context.newPage();
      page.navigate(ORIGIN + "/");

      page.locator("button").press("Enter");
      page.evaluate("() => document.getElementById('starmap-stage').focus()");
      assertThat(page.evaluate(OUTLINE)).as("on the area").isEqualTo(KEYBOARD_FRAME);

      page.keyboard().press("Tab");
      assertThat(page.evaluate("() => document.activeElement.id"))
          .as("after the next Tab")
          .isEqualTo("starmap-canvas");
    }
  }

  private static void drag(@NotNull Page page) {
    BoundingBox drawing = page.locator("#starmap-canvas").boundingBox();
    double x = drawing.x + drawing.width / 2;
    double y = drawing.y + drawing.height / 2;
    page.mouse().move(x, y);
    page.mouse().down();
    page.mouse().move(x + drawing.width / 4, y);
    page.mouse().up();
  }
}

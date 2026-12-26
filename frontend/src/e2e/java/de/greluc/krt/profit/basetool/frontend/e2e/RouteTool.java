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

import static org.awaitility.Awaitility.await;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import java.nio.file.Path;
import java.time.Duration;
import org.jetbrains.annotations.NotNull;

/** Switches the route tool on for the tests that open its pages (REQ-TRADE-168). */
final class RouteTool {

  private static final Duration POLL = Duration.ofSeconds(2);
  private static final Duration LONGEST_WAIT = Duration.ofSeconds(60);

  private RouteTool() {}

  /**
   * Switches the tool on and waits until its pages open: the frontend keeps the last answer about
   * the switch for half a minute and answers 404 until then. The tool stays on for the rest of the
   * run.
   *
   * @param browser the browser that looks at the page
   * @param baseUrl the address of the frontend
   * @param username an administrator
   * @param password their password
   */
  static void switchOn(
      @NotNull Browser browser,
      @NotNull String baseUrl,
      @NotNull String username,
      @NotNull String password) {
    new BackendSeeder().switchTradeRoutesOn(username, password);
    Path session = E2eSupport.authenticatedStorageState(browser, baseUrl, username, password);
    try (BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true)
                .setStorageStatePath(session))) {
      Page page = context.newPage();
      await("the route tool opens")
          .pollInSameThread()
          .pollInterval(POLL)
          .atMost(LONGEST_WAIT)
          .until(() -> E2eSupport.navigate(page, baseUrl + "/trade-routes").ok());
    }
  }
}

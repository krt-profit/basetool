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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.Cookie;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Verifies the sessions {@link E2eSupport#authenticatedStorageState} saves: the states of two
 * accounts stay two identities, and a repeated login of one account starts a new application
 * session.
 */
@Tag("e2e")
class StoredSessionE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String ADMIN = "test-admin";
  private static final String MEMBER = "test-member";

  /** The cookie that carries the application session. */
  private static final String SESSION_COOKIE = "__Host-SESSION";

  private static Playwright playwright;
  private static Browser browser;

  /** Launches the configured browser. */
  @BeforeAll
  static void setUp() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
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

  /** A state captured for a second account leaves the first account's state untouched. */
  @Test
  void statesOfTwoAccountsStayTwoIdentities() {
    Path member = capture(MEMBER);
    Path admin = capture(ADMIN);

    assertSignedInAs(member, MEMBER);
    assertSignedInAs(admin, ADMIN);
  }

  /** A second login of an account is a session of its own, though Keycloak knows the account. */
  @Test
  void aRepeatedLoginStartsANewApplicationSession() {
    String first = sessionId(capture(MEMBER));
    String second = sessionId(capture(MEMBER));

    assertNotEquals(first, second);
  }

  private static Path capture(String username) {
    return E2eSupport.authenticatedStorageState(
        browser, STACK.baseUrl(), username, username + "-pw");
  }

  private static BrowserContext open(Path state) {
    return browser.newContext(
        new Browser.NewContextOptions().setIgnoreHTTPSErrors(true).setStorageStatePath(state));
  }

  private static void assertSignedInAs(Path state, String username) {
    try (BrowserContext context = open(state)) {
      Page page = context.newPage();
      E2eSupport.navigate(page, STACK.baseUrl() + "/missions");
      assertEquals(STACK.baseUrl() + "/missions", page.url());
      assertThat(page.locator(".nav-user-name").first()).hasText(username);
    }
  }

  private static String sessionId(Path state) {
    try (BrowserContext context = open(state)) {
      return context.cookies(STACK.baseUrl()).stream()
          .filter(cookie -> SESSION_COOKIE.equals(cookie.name))
          .map((Cookie cookie) -> cookie.value)
          .findFirst()
          .orElseThrow();
    }
  }
}

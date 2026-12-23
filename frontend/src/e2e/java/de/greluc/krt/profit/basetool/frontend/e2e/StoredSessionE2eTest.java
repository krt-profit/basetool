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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
 * accounts stay two identities, a repeated login of one account starts a new application session in
 * the same Keycloak session, and a change of memberships ends that reuse.
 */
@Tag("e2e")
class StoredSessionE2eTest {

  /** Provisions (or, in staging mode, targets) the stack for the whole run. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String ADMIN = "test-admin";
  private static final String MEMBER = "test-member";
  private static final String SQUADRON = "00000000-0000-0000-0000-000000000001";

  /** The cookie that carries the application session. */
  private static final String SESSION_COOKIE = "__Host-SESSION";

  /** The cookie that names the Keycloak session. */
  private static final String KEYCLOAK_COOKIE = "KEYCLOAK_SESSION";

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
    Path state = capture(MEMBER);
    String first = cookie(state, SESSION_COOKIE);
    String keycloak = cookie(state, KEYCLOAK_COOKIE);
    capture(MEMBER);

    assertNotEquals(first, cookie(state, SESSION_COOKIE));
    assertEquals(keycloak, cookie(state, KEYCLOAK_COOKIE));
  }

  /**
   * A login after a change of memberships opens a new Keycloak session, because the backend keeps a
   * member's rights per Keycloak session (REQ-SEC-056).
   */
  @Test
  void aMembershipChangeEndsTheReuseOfTheKeycloakSession() {
    assumeTrue(STACK.managesStack(), "writes a membership on the isolated stack");
    String before = cookie(capture(MEMBER), KEYCLOAK_COOKIE);

    try (var grant =
        new ContextualOrderCreator(new BackendSeeder())
            .grantWriter(ADMIN, ADMIN + "-pw", MEMBER, MEMBER + "-pw", SQUADRON)) {
      assertNotEquals(before, cookie(capture(MEMBER), KEYCLOAK_COOKIE));
    }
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

  private static String cookie(Path state, String name) {
    try (BrowserContext context = open(state)) {
      return context.cookies().stream()
          .filter(cookie -> name.equals(cookie.name))
          .map((Cookie cookie) -> cookie.value)
          .findFirst()
          .orElseThrow();
    }
  }
}

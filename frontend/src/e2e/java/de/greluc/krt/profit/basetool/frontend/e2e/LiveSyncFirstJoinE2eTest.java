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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.WebSocketRoute;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Verifies that a page shows a change made after it was loaded and before it joined its live-sync
 * room (REQ-FE-015). The page's own frames to the relay are held until the change is saved.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class LiveSyncFirstJoinE2eTest {

  /** Provides the isolated stack for the seeded operation. */
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String USERNAME = System.getProperty("e2e.username", "test-admin");
  private static final String PASSWORD = System.getProperty("e2e.password", "test-admin-pw");

  private static final Pattern RELAY = Pattern.compile(".*/ws/sync");
  private static final String RENAMED = "E2E First Join Renamed";
  private static final LocatorAssertions.ContainsTextOptions SHOWN =
      new LocatorAssertions.ContainsTextOptions().setTimeout(20_000);

  private static Playwright playwright;
  private static Browser browser;
  private static String operationId;

  /** Launches the browser and seeds the user's IRIDIUM membership plus an operation. */
  @BeforeAll
  static void setUp() {
    assumeTrue(STACK.managesStack());
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, STACK.managesStack());
    BackendSeeder seeder = new BackendSeeder();
    seeder.ensureIridiumMembership(USERNAME, PASSWORD);
    operationId = seeder.createOperation(USERNAME, PASSWORD, "E2E First Join");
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
   * The reader's page is loaded and asks for its room, the writer renames the operation, and only
   * then the relay hears the request. The reader's head shows the new name without a reload. A
   * third page that shows the new name proves that the relay has announced it before.
   */
  @Test
  void aChangeBeforeTheFirstJoinReachesThePage() {
    String baseUrl = STACK.baseUrl();
    Path storageState = E2eSupport.authenticatedStorageState(browser, baseUrl, USERNAME, PASSWORD);
    try (BrowserContext writing = context(storageState);
        BrowserContext reading = context(storageState)) {
      Page writer = writing.newPage();
      Page witness = writing.newPage();
      Page reader = reading.newPage();
      HeldFrames held = new HeldFrames();
      reader.routeWebSocket(RELAY, held::hold);
      try {
        E2eSupport.navigate(reader, baseUrl + "/operations/" + operationId);
        reader.waitForCondition(() -> held.asksFor("operation:" + operationId));
        reader.evaluate("window.__krtNoReload = true;");

        E2eSupport.navigate(witness, baseUrl + "/operations/" + operationId);
        E2eSupport.awaitRooms(witness, "operation:" + operationId);
        E2eSupport.navigate(writer, baseUrl + "/operations/" + operationId);
        writer.locator("[data-testid='operation-edit']").click();
        writer.locator("#op-name").fill(RENAMED);
        writer.locator("button[type='submit'][form='operation-form']").click();
        assertThat(witness.locator("#operation-title")).containsText(RENAMED, SHOWN);
        assertThat(reader.locator("#operation-title")).not().containsText(RENAMED);

        held.release();

        assertThat(reader.locator("#operation-title")).containsText(RENAMED, SHOWN);
        assertEquals(
            Boolean.TRUE,
            reader.evaluate("window.__krtNoReload === true"),
            "the page must read its section again, not reload");
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(writer, "livesync-first-join-writer");
        E2eSupport.dump(witness, "livesync-first-join-witness");
        E2eSupport.dump(reader, "livesync-first-join-reader");
        throw failure;
      }
    }
  }

  private static BrowserContext context(Path storageState) {
    return browser.newContext(
        new Browser.NewContextOptions()
            .setIgnoreHTTPSErrors(true)
            .setStorageStatePath(storageState));
  }

  /**
   * The frames a page sends to the relay, held back until they are released. Playwright calls it on
   * the test's thread.
   */
  private static final class HeldFrames {

    private final List<Runnable> waiting = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private boolean released;

    /**
     * Connects a page's socket to the relay and holds what the page sends.
     *
     * @param page the page's end of the socket
     */
    void hold(@NotNull WebSocketRoute page) {
      WebSocketRoute relay = page.connectToServer();
      page.onMessage(frame -> {
        asked.add(frame.text());
        if (released) {
          relay.send(frame.text());
        } else {
          waiting.add(() -> relay.send(frame.text()));
        }
      });
    }

    /**
     * Tells whether the page sent a frame for a room.
     *
     * @param topic the room
     * @return whether it did
     */
    boolean asksFor(String topic) {
      return asked.stream().anyMatch(frame -> frame.contains(topic));
    }

    /** Sends the held frames in their order and holds no further ones. */
    void release() {
      released = true;
      waiting.forEach(Runnable::run);
      waiting.clear();
    }
  }
}

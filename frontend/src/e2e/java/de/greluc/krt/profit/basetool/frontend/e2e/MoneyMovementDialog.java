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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/**
 * Saves the order money movement dialog the way a person does. A live refresh of the money section
 * that lands at the moment of the click resets the dialog's preview and shows its basis-changed
 * notice, so the click starts nothing; the save is then clicked once more as soon as the new
 * preview enables it.
 */
final class MoneyMovementDialog {

  private MoneyMovementDialog() {}

  /**
   * Saves the open dialog and waits for the answer to its movement command.
   *
   * @param page the order page with the open movement dialog
   * @param path the path the movement command posts to
   * @return the body of the accepted command response
   */
  static String save(@NotNull Page page, String path) {
    var response =
        page.waitForResponse(result -> isCommand(result.request(), path), () -> submit(page, path));
    assertTrue(response.ok(), () -> response.status() + " " + response.text());
    return response.text();
  }

  /**
   * Clicks save, and clicks it once more when the first click started no submission and the
   * basis-changed notice shows.
   *
   * @param page the order page with the open movement dialog
   * @param path the path the movement command posts to
   */
  static void submit(@NotNull Page page, String path) {
    var sent = new AtomicBoolean();
    Consumer<Request> watch =
        request -> {
          if (isCommand(request, path)) {
            sent.set(true);
          }
        };
    page.onRequest(watch);
    try {
      var save = page.getByTestId("order-money-movement-save");
      save.click();
      // An accepted click's command request is reported before the answer that re-enables the
      // fields, so reading the field state first leaves no window in which both checks miss it.
      if (!saving(page) && !sent.get()) {
        assertThat(page.locator("#order-money-movement-form [data-money-basis-changed]"))
            .isVisible();
        save.click();
      }
    } finally {
      page.offRequest(watch);
    }
  }

  /**
   * Tells whether the dialog is saving: an accepted save click disables its fields until the
   * command's answer is handled.
   *
   * @param page the order page with the open movement dialog
   * @return whether the dialog's fields are disabled by a submission
   */
  private static boolean saving(Page page) {
    return page.getByTestId("order-money-movement-amount").isDisabled();
  }

  /**
   * Tells whether a request is the dialog's movement command.
   *
   * @param request a request of the page
   * @param path the path the movement command posts to
   * @return whether the request posts to that path
   */
  private static boolean isCommand(Request request, String path) {
    return "POST".equals(request.method()) && request.url().endsWith(path);
  }
}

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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import lombok.experimental.UtilityClass;

/** What a member does on the loadout page of a ship, for the browser tests of loadouts. */
@UtilityClass
class LoadoutPageActions {

  /**
   * Finds the loadout in the switcher.
   *
   * @param page the loadout page
   * @param name the loadout's name
   * @return its tab
   */
  static Locator tab(Page page, String name) {
    return page.getByTestId("loadout-tab").filter(new Locator.FilterOptions().setHasText(name));
  }

  /**
   * Creates a loadout from the default one and waits until it is shown.
   *
   * @param page the loadout page
   * @param name the loadout's name
   */
  static void create(Page page, String name) {
    page.getByTestId("loadout-tab-default").click();
    page.getByTestId("loadout-create").click();
    saveName(page, name);
    assertThat(tab(page, name)).hasAttribute("aria-current", "page");
  }

  /**
   * Fills the open name dialog and saves it.
   *
   * @param page the loadout page
   * @param name the new name
   */
  static void saveName(Page page, String name) {
    page.getByTestId("loadout-name").fill(name);
    page.getByTestId("loadout-label-submit").click();
    assertThat(page.getByTestId("loadout-label-form")).isHidden();
  }

  /**
   * Chooses an entry of the loadout's menu.
   *
   * @param page the loadout page
   * @param item the entry's test id
   */
  static void openMore(Page page, String item) {
    page.getByTestId("loadout-editor").getByTestId("overflow-menu-toggle").click();
    page.getByTestId(item).click();
  }

  /**
   * Finds a slot by its place in the table.
   *
   * @param page the loadout page
   * @param index the place, from 0
   * @return the slot
   */
  static Locator slot(Page page, int index) {
    return page.getByTestId("loadout-slot").nth(index);
  }

  /**
   * Opens a slot and the run it stands in, unless they are open.
   *
   * @param page the loadout page
   * @param index the slot's place, from 0
   * @return the slot
   */
  static Locator openSlot(Page page, int index) {
    Locator slot = slot(page, index);
    slot.evaluate(
        "it => { for (let at = it; at; at = at.parentElement?.closest('details')) at.open = true;"
            + " }");
    return slot;
  }

  /**
   * Focuses a control and presses Enter.
   *
   * @param page the page
   * @param control the control
   */
  static void press(Page page, Locator control) {
    control.focus();
    page.keyboard().press("Enter");
  }

  /**
   * Searches the open part dialog and mounts a part by keyboard.
   *
   * @param page the loadout page
   * @param query the text to search for
   * @param part the part's whole name
   */
  static void pickPart(Page page, String query, String part) {
    page.getByTestId("loadout-part-search").fill(query);
    press(
        page,
        page.getByTestId("loadout-part-pick").filter(new Locator.FilterOptions().setHasText(part)));
    assertThat(page.getByTestId("loadout-parts")).isHidden();
  }

  /**
   * Opens a slot or a run by keyboard, unless it is open.
   *
   * @param page the page
   * @param place the slot or run, whose row is visible
   * @return the slot or run
   */
  static Locator unfold(Page page, Locator place) {
    if (place.getAttribute("open") == null) {
      press(page, place.locator("summary").first());
    }
    assertThat(place).hasAttribute("open", "");
    return place;
  }

  /**
   * Chooses an option by the first letter of its text.
   *
   * @param page the page
   * @param select the select, which is closed
   * @param letter the letter only the wanted option begins with
   */
  static void chooseByLetter(Page page, Locator select, String letter) {
    select.focus();
    page.keyboard().type(letter);
  }

  /**
   * Confirms the question the page asks.
   *
   * @param page the page
   */
  static void confirm(Page page) {
    page.locator(".krt-confirm-overlay .krt-confirm-ok").click();
    assertThat(page.locator(".krt-confirm-overlay")).hasCount(0);
  }

  /**
   * Fails when something lies over the middle of a control.
   *
   * @param control the control, which is in view
   */
  static void assertUncovered(Locator control) {
    assertEquals(
        Boolean.TRUE,
        control.evaluate(
            "it => { const box = it.getBoundingClientRect(); return it.contains("
                + "document.elementFromPoint(box.x + box.width / 2, box.y + box.height / 2)); }"),
        "nothing covers the middle of " + control);
  }

  /**
   * Fails when a chip reaches beyond the box it stands in.
   *
   * @param box the box
   */
  static void assertChipsInside(Locator box) {
    assertEquals(
        Boolean.TRUE,
        box.evaluate(
            "it => { const edge = it.getBoundingClientRect().right;"
                + " return [...it.querySelectorAll('.chip')]"
                + ".every(chip => chip.getBoundingClientRect().right <= edge); }"),
        "no chip is cut off in " + box);
  }

  /**
   * Fails when the page is wider than the window.
   *
   * @param page the page
   */
  static void assertNoSidewaysScroll(Page page) {
    assertEquals(
        Boolean.TRUE,
        page.evaluate(
            "document.documentElement.scrollWidth <= document.documentElement.clientWidth"),
        "the page does not scroll sideways");
  }
}

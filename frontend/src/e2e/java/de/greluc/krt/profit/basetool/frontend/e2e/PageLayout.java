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

import com.microsoft.playwright.Page;
import java.util.List;
import org.junit.jupiter.api.Assertions;

/** Measures a drawn page for faults that no text or attribute shows. */
final class PageLayout {

  /**
   * Lists what leaves its box, has no inner distance, shows no icon or lies under something else.
   * Content of a box that scrolls sideways itself may leave the box.
   */
  private static final String FAULTS =
      """
      () => {
        const faults = [];
        const name = (element) =>
          element.tagName.toLowerCase() + (element.id ? `#${element.id}` : '') +
          [...element.classList].map((part) => `.${part}`).join('');
        const seen = (element) => element.checkVisibility({ visibilityProperty: true });
        const boxes = '.card, .krt-modal';
        const scrollsWithin = (element, box) => {
          for (let at = element.parentElement; at !== box; at = at.parentElement) {
            if (getComputedStyle(at).overflowX !== 'visible') return true;
          }
          return false;
        };
        for (const element of document.querySelectorAll('main :is(input, select, button, table)')) {
          const box = element.parentElement.closest(boxes);
          if (!box || !seen(element) || scrollsWithin(element, box)) continue;
          const inner = element.getBoundingClientRect();
          const outer = box.getBoundingClientRect();
          if (inner.right > outer.right + 1 || inner.left < outer.left - 1) {
            faults.push(`${name(element)} leaves ${name(box)}`);
          }
        }
        for (const box of document.querySelectorAll('main :is(.card:not(.card--flush), .alert)')) {
          if (seen(box) && parseFloat(getComputedStyle(box).paddingLeft) === 0) {
            faults.push(`${name(box)} has no inner distance`);
          }
        }
        for (const use of document.querySelectorAll('main svg use')) {
          const icon = use.getAttribute('href') ?? '';
          if (icon.startsWith('#') && !document.getElementById(icon.slice(1))) {
            faults.push(`${icon} is not on the page`);
          }
        }
        for (const button of document.querySelectorAll('main .btn--cta')) {
          if (!seen(button)) continue;
          button.scrollIntoView({ block: 'center', behavior: 'instant' });
          const { left, top, width, height } = button.getBoundingClientRect();
          const upper = document.elementFromPoint(left + width / 2, top + height / 2);
          if (!button.contains(upper)) {
            faults.push(`${name(button)} lies under ${upper ? name(upper) : 'the edge'}`);
          }
        }
        return [...new Set(faults)];
      }
      """;

  /** Not instantiable. */
  private PageLayout() {}

  /**
   * Fails when the drawn page has a fault or scrolls sideways.
   *
   * @param page the page in the size to measure
   */
  static void assertTidy(Page page) {
    Assertions.assertEquals(
        true,
        page.evaluate(
            "document.documentElement.scrollWidth <= document.documentElement.clientWidth"),
        "the page scrolls sideways");
    Assertions.assertEquals(List.of(), page.evaluate(FAULTS));
  }

  /**
   * Fails when the drawn page has a fault in one of the sizes.
   *
   * @param page the page, which keeps the last size
   * @param height the height of the window
   * @param widths the widths of the window
   */
  static void assertTidyAt(Page page, int height, int... widths) {
    for (int width : widths) {
      page.setViewportSize(width, height);
      assertTidy(page);
    }
  }
}

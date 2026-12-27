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
   * Lists what leaves its box, has no inner distance, shows no icon or lies under something else,
   * selects and folds without the look of the design system, and grids nested so deep that WebKit
   * takes seconds to draw them (REQ-UI-009). Content of a box that scrolls sideways itself may
   * leave the box, except in a dialog. An open dialog is measured instead of the page and its
   * header, whose parts stay inside it and apart.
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
        const root =
          document.querySelector('dialog[open]') ?? document.querySelector('main, .page-wrapper');
        const arrow = 24;
        const readable = 64;
        const deepest = 4;
        const pen = document.createElement('canvas').getContext('2d');
        const scrollsWithin = (element, box) => {
          for (let at = element.parentElement; at !== box; at = at.parentElement) {
            if (getComputedStyle(at).overflowX !== 'visible') return true;
          }
          return false;
        };
        for (const element of root.querySelectorAll('input, select, button, table, .chip')) {
          const box = element.parentElement.closest(boxes);
          if (!box || !seen(element) || scrollsWithin(element, box)) continue;
          const inner = element.getBoundingClientRect();
          const outer = box.getBoundingClientRect();
          if (inner.right > outer.right + 1 || inner.left < outer.left - 1) {
            faults.push(`${name(element)} leaves ${name(box)}`);
          }
        }
        const header = document.querySelector('body > header');
        const parts = root.matches('dialog') ? [] : [...(header?.children ?? [])].filter(seen);
        parts.forEach((part, index) => {
          const { top, bottom } = part.getBoundingClientRect();
          const outer = header.getBoundingClientRect();
          if (top < outer.top - 1 || bottom > outer.bottom + 1) {
            faults.push(`${name(part)} leaves the page header`);
          }
          const above = parts[index - 1]?.getBoundingClientRect().bottom ?? top;
          if (top < above - 1) faults.push(`${name(part)} lies over ${name(parts[index - 1])}`);
        });
        for (const box of root.querySelectorAll('.card:not(.card--flush), .alert')) {
          if (seen(box) && parseFloat(getComputedStyle(box).paddingLeft) === 0) {
            faults.push(`${name(box)} has no inner distance`);
          }
        }
        for (const use of root.querySelectorAll('svg use')) {
          const icon = use.getAttribute('href') ?? '';
          if (icon.startsWith('#') && !document.getElementById(icon.slice(1))) {
            faults.push(`${icon} is not on the page`);
          }
        }
        for (const button of root.querySelectorAll('.btn--cta')) {
          if (!seen(button)) continue;
          button.scrollIntoView({ block: 'center', behavior: 'instant' });
          const { left, top, width, height } = button.getBoundingClientRect();
          const upper = document.elementFromPoint(left + width / 2, top + height / 2);
          if (!button.contains(upper)) {
            faults.push(`${name(button)} lies under ${upper ? name(upper) : 'the edge'}`);
          }
        }
        for (const body of root.querySelectorAll('.krt-modal-body')) {
          if (body.scrollWidth > body.clientWidth) faults.push(`${name(body)} scrolls sideways`);
        }
        for (const select of root.querySelectorAll('select')) {
          if (!seen(select)) continue;
          const style = getComputedStyle(select);
          const right = parseFloat(style.paddingRight);
          if (right < arrow) faults.push(`${name(select)} has no room for its arrow`);
          pen.font = style.font;
          const text = pen.measureText(select.selectedOptions[0]?.textContent.trim() ?? '').width;
          const room = select.clientWidth - parseFloat(style.paddingLeft) - right;
          if (room < Math.min(text, readable) - 1) faults.push(`${name(select)} hides its text`);
        }
        for (const summary of root.querySelectorAll('summary')) {
          const { display, listStyleType } = getComputedStyle(summary);
          if (seen(summary) && display === 'list-item' && listStyleType !== 'none') {
            faults.push(`${name(summary.parentElement)} shows the marker of the browser`);
          }
        }
        const nested = (element, around) => {
          const isGrid = getComputedStyle(element).display.endsWith('grid');
          const grids = around + (isGrid ? 1 : 0);
          if (isGrid && grids > deepest) faults.push(`${name(element)} is grid ${grids} in a row`);
          for (const child of element.children) nested(child, grids);
        };
        nested(document.body, 0);
        return [...new Set(faults)];
      }
      """;

  /** Not instantiable. */
  private PageLayout() {}

  /**
   * Fails when the drawn page or its open dialog has a fault, or the page scrolls sideways.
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

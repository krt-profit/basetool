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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Brings a control into view in each way a page does and names what covers it afterwards, for the
 * checks that nothing scrolled into view lands under a pinned area (WCAG 2.4.11).
 */
final class ScrollClearance {

  /**
   * Hit-tests the control's top and bottom edge at its horizontal centre and names what covers
   * either edge; an empty result means both edges are the control's own.
   */
  private static final String COVERED_EDGES =
      """
      control => {
        const describe = (el) => el
            ? el.tagName.toLowerCase() + (el.id ? '#' + el.id : '')
                + (el.classList.length ? '.' + [...el.classList].join('.') : '')
            : 'nothing';
        const box = control.getBoundingClientRect();
        const x = box.left + box.width / 2;
        return [['top', box.top + 2], ['bottom', box.bottom - 2]]
            .map(([edge, y]) => [edge, document.elementFromPoint(x, y)])
            .filter(([, hit]) => hit !== control && !control.contains(hit))
            .map(([edge, hit]) => edge + ' edge at ' + Math.round(box.top) + '..'
                + Math.round(box.bottom) + ' under ' + describe(hit))
            .join('; ');
      }
      """;

  /** A promise that resolves two frames later, after the next rendering update has run. */
  private static final String TWO_FRAMES =
      "new Promise(done => requestAnimationFrame(() => requestAnimationFrame(done)))";

  /**
   * Moves focus onto the control and resolves two frames later: WebKit scrolls a focused element
   * into view in its next rendering update, not inside {@code focus()}.
   */
  private static final String FOCUS = "el => { el.blur(); el.focus(); return " + TWO_FRAMES + "; }";

  /** The block alignments of {@code scrollIntoView} the checks use. */
  private static final List<String> ALIGNMENTS = List.of("start", "center", "end");

  private ScrollClearance() {}

  /**
   * Scrolls the control into view with each block alignment, starting each time from the page's
   * end, then focuses it from each end of the page, and records after every move what covers its
   * top or bottom edge.
   *
   * @param page the page that holds the control
   * @param control the control to bring into view
   * @return one finding per move that left an edge covered, naming the move and what covers the
   *     edge; empty when every move left both edges the control's own
   */
  static @NotNull List<String> coveredAfterEachMove(@NotNull Page page, @NotNull Locator control) {
    List<String> covered = new ArrayList<>();
    for (String block : ALIGNMENTS) {
      page.evaluate(PageEnd.END.scrollScript);
      control.evaluate("(el, block) => el.scrollIntoView({ block, behavior: 'instant' })", block);
      record(covered, "scrollIntoView " + block, control);
    }
    for (PageEnd from : PageEnd.values()) {
      page.evaluate(from.scrollScript);
      control.evaluate(FOCUS);
      record(covered, "focus from " + from.name().toLowerCase(Locale.ROOT), control);
    }
    return covered;
  }

  /**
   * Names what covers the control's top or bottom edge where it stands now.
   *
   * @param control the control to hit-test
   * @return what covers either edge, or an empty string when both edges are the control's own
   */
  static @NotNull String coveredEdges(@NotNull Locator control) {
    return (String) control.evaluate(COVERED_EDGES);
  }

  /**
   * Waits two frames, so a scroll the page scheduled for its next rendering update has run.
   *
   * @param page the page that scrolls
   */
  static void awaitRendering(@NotNull Page page) {
    page.evaluate("() => " + TWO_FRAMES);
  }

  /**
   * Records what covers the control's edges after a move, if anything.
   *
   * @param covered the findings so far
   * @param move the move that brought the control into view
   * @param control the control
   */
  private static void record(
      @NotNull List<String> covered, @NotNull String move, @NotNull Locator control) {
    String edges = coveredEdges(control);
    if (!edges.isEmpty()) {
      covered.add(move + ": " + edges);
    }
  }

  /** An end of the page that a move starts from. */
  @RequiredArgsConstructor
  private enum PageEnd {

    /** The top of the page. */
    TOP("() => window.scrollTo({ top: 0, behavior: 'instant' })"),

    /** The end of the page. */
    END(
        "() => window.scrollTo({ top: document.documentElement.scrollHeight,"
            + " behavior: 'instant' })");

    /** The script that scrolls the page to this end. */
    private final String scrollScript;
  }
}

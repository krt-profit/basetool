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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.HtmlUtils;

/**
 * The question of an undo dialog as a page renders it: a lead of at most two sentences and the
 * points of the list below it (REQ-XCH-022).
 *
 * @param lead the text above the list
 * @param points the texts of the list, in their order
 */
record UndoQuestion(String lead, List<String> points) {

  private static final Pattern QUESTION =
      Pattern.compile(
          "<p>([^<]*)</p>\\s*<ul class=\"help-card__list mb-1\">(.*?)</ul>", Pattern.DOTALL);

  private static final Pattern POINT = Pattern.compile("<li>([^<]*)</li>");

  /**
   * Reads the question of one dialog.
   *
   * @param html the rendered page
   * @param modalId the id of the dialog
   * @return the lead and the points, without markup
   */
  static UndoQuestion of(String html, String modalId) {
    int start = html.indexOf("id=\"" + modalId + "\"");
    assertThat(start).as(modalId).isNotNegative();
    String dialog = html.substring(start, html.indexOf("</dialog>", start));
    Matcher question = QUESTION.matcher(dialog);
    assertThat(question.find()).as("a lead with a list below it in " + modalId).isTrue();
    return new UndoQuestion(
        HtmlUtils.htmlUnescape(question.group(1)),
        POINT
            .matcher(question.group(2))
            .results()
            .map(point -> HtmlUtils.htmlUnescape(point.group(1)))
            .toList());
  }
}

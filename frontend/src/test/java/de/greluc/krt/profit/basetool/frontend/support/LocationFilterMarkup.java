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

package de.greluc.krt.profit.basetool.frontend.support;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the shared location filter from a rendered list page: the toolbar's control and the offer
 * the list container carries for it.
 *
 * @param options the options in order
 */
public record LocationFilterMarkup(@NotNull List<Option> options) {

  private static final Pattern CONTROL =
      Pattern.compile("<select[^>]*data-location-filter[^>]*>(.*?)</select>", Pattern.DOTALL);
  private static final Pattern OFFER =
      Pattern.compile("<template[^>]*data-location-offer[^>]*>(.*?)</template>", Pattern.DOTALL);
  private static final Pattern OPTION =
      Pattern.compile("<option value=\"([^\"]*)\"([^>]*)>([^<]*)</option>");

  /**
   * One option of the filter.
   *
   * @param value the place's id, empty for every place
   * @param label the visible label
   * @param selected whether the server rendered it as chosen
   */
  public record Option(@NotNull String value, @NotNull String label, boolean selected) {}

  /**
   * Reads the toolbar's control.
   *
   * @param html the page
   * @return the control's options
   */
  public static @NotNull LocationFilterMarkup control(@NotNull String html) {
    return read(CONTROL, html);
  }

  /**
   * Reads the offer the list container carries.
   *
   * @param html the page or its list fragment
   * @return the offer's options
   */
  public static @NotNull LocationFilterMarkup offer(@NotNull String html) {
    return read(OFFER, html);
  }

  /**
   * Returns the labels on offer.
   *
   * @return the labels in order
   */
  public @NotNull List<String> labels() {
    return options.stream().map(Option::label).toList();
  }

  /**
   * Returns the options the server rendered as chosen.
   *
   * @return the chosen options, empty while none is marked
   */
  public @NotNull List<Option> chosen() {
    return options.stream().filter(Option::selected).toList();
  }

  private static @NotNull LocationFilterMarkup read(@NotNull Pattern part, @NotNull String html) {
    List<MatchResult> found = part.matcher(html).results().toList();
    if (found.size() != 1) {
      throw new AssertionError("expected one location filter part, found " + found.size());
    }
    return new LocationFilterMarkup(
        OPTION
            .matcher(found.getFirst().group(1))
            .results()
            .map(o -> new Option(o.group(1), o.group(3), o.group(2).contains("selected")))
            .toList());
  }
}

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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells which texts an administrator confirms only one at a time (REQ-HANGAR-028): a grouped form
 * names several ships, and a text without a proposal has nothing to confirm by selection.
 */
final class LoanerTextForms {

  /**
   * The marks of a grouped form: a comma, "+", "&amp;", "/", or the word "and" or "Variants", as in
   * "Hull D, E", "Pulse (+ LX)", "Idris-M &amp; P" or "600i Explorer and Executive".
   */
  private static final Pattern GROUPED =
      Pattern.compile("[,+&/]|\\b(?:and|variants)\\b", Pattern.CASE_INSENSITIVE);

  /** Non-instantiable static-helper holder. */
  private LoanerTextForms() {}

  /**
   * Whether a text names several ships at once.
   *
   * @param text the text as the article writes it
   * @return {@code true} for a grouped form
   */
  static boolean isGrouped(@NotNull String text) {
    return GROUPED.matcher(text).find();
  }

  /**
   * Returns why a text is confirmed only on its own.
   *
   * @param text the stored text with its kind, wording and resolution
   * @param proposal the ship type the matching proposes for it, or {@code null} for none
   * @return {@link LoanerTextFlag#GROUPED} for a grouped form, else {@link
   *     LoanerTextFlag#NO_PROPOSAL} for an open text without a proposal, else {@code null}
   */
  static @Nullable LoanerTextFlag flag(
      @NotNull LoanerMatrixText text, @Nullable ShipType proposal) {
    if (isGrouped(text.getText())) {
      return LoanerTextFlag.GROUPED;
    }
    return text.getResolution() == LoanerTextResolution.OPEN && proposal == null
        ? LoanerTextFlag.NO_PROPOSAL
        : null;
  }
}

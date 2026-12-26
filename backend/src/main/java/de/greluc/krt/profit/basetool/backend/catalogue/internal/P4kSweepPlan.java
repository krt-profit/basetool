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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the orphan sweep does with one kind (REQ-P4K-011, REQ-P4K-012).
 *
 * @param outcome whether it marks the kind, or why it skips it
 * @param base the rows the mass guard measures the removal against
 * @param unlisted the P4K-known rows no sweep marked yet that the catalogue does not list, whether
 *     or not it allows the conclusion that they are gone
 * @param overridden whether it marks the kind only because of the admin's override
 */
record P4kSweepPlan(
    @NotNull P4kSweepOutcome outcome,
    @NotNull P4kMassGuard.Base base,
    @NotNull @Unmodifiable List<P4kKnownRow> unlisted,
    boolean overridden) {

  /**
   * Whether the sweep marks the unlisted rows.
   *
   * @return {@code true} for a swept kind
   */
  boolean marks() {
    return outcome == P4kSweepOutcome.SWEPT;
  }

  /**
   * Whether the run compared every row of the kind with the catalogue.
   *
   * @return {@code true} for a kind the sweep marks or only the mass guard holds back
   */
  boolean isJudged() {
    return outcome.isJudged();
  }
}

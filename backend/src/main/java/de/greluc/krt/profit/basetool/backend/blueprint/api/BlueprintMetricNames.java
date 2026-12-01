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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

/**
 * Backend {@code basetool_*} metric names of the blueprint module (REQ-OBS-011). The names are part
 * of the dashboards under {@code monitoring/}.
 */
public final class BlueprintMetricNames {

  /**
   * Counter {@code basetool_blueprint_import_fuzzy_budget_exhausted_total}, no labels — blueprint
   * import previews with more entries needing a fuzzy search than the per-import budget allows, so
   * the rest were left unmatched without one (REQ-INV-014).
   */
  public static final String IMPORT_FUZZY_BUDGET_EXHAUSTED =
      "basetool.blueprint.import.fuzzy.budget.exhausted";

  /** Gauge counting blueprint name proposals awaiting a catalogue decision (REQ-OBS-011). */
  public static final String ALIAS_REVIEWS_PENDING = "basetool.blueprint.alias.reviews.pending";

  private BlueprintMetricNames() {}
}

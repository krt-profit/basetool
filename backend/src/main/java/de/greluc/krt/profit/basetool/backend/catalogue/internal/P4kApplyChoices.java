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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import org.jetbrains.annotations.NotNull;

/**
 * The boxes an administrator ticks when applying a finished preview.
 *
 * @param createItemsAndShips whether unmatched playable items and ships are created (REQ-P4K-009)
 * @param overrideMassGuard whether the mass guard releases the kinds and tables the applied preview
 *     named as held and no more rows than it showed, unless a run was applied since that preview
 *     (REQ-P4K-012)
 * @param overrideAppliedBuild whether the Build of the newest applied run is applied again
 *     (REQ-P4K-107)
 */
public record P4kApplyChoices(
    boolean createItemsAndShips, boolean overrideMassGuard, boolean overrideAppliedBuild) {

  /**
   * Reads the choices an APPLY job stores.
   *
   * @param job the APPLY job
   * @return its choices
   */
  @NotNull
  public static P4kApplyChoices of(@NotNull P4kImportJob job) {
    return new P4kApplyChoices(
        job.isCreateItemsAndShips(), job.isOverrideMassGuard(), job.isOverrideAppliedBuild());
  }

  /**
   * Stores these choices on an APPLY job.
   *
   * @param job the APPLY job
   */
  public void applyTo(@NotNull P4kImportJob job) {
    job.setCreateItemsAndShips(createItemsAndShips);
    job.setOverrideMassGuard(overrideMassGuard);
    job.setOverrideAppliedBuild(overrideAppliedBuild);
  }
}

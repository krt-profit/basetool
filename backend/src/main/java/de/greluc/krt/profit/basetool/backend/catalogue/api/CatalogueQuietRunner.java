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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.NotNull;

/**
 * Runs work that must see a settled catalogue: only while no catalogue sync, import or correction
 * holds the catalogue's sync lock, and without waiting for one (REQ-CATX-006).
 */
public interface CatalogueQuietRunner {

  /**
   * Runs {@code task} under the catalogue's sync lock when no other holder has it; a sync that
   * starts meanwhile waits for the task.
   *
   * @param label short name of the caller, shown in the log lines of a sync that waits for it
   * @param task the work
   * @return {@code true} when the task ran, {@code false} when another holder had the lock
   */
  boolean runWhileQuiet(@NotNull String label, @NotNull Runnable task);
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueQuietRunner;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Runs work through the {@link SyncCoordinator}'s non-waiting try (REQ-CATX-006). */
@Component
@RequiredArgsConstructor
class CatalogueQuietRunnerService implements CatalogueQuietRunner {

  private final SyncCoordinator syncCoordinator;

  @Override
  public boolean runWhileQuiet(@NotNull String label, @NotNull Runnable task) {
    return syncCoordinator.tryRunExclusively(label, task);
  }
}

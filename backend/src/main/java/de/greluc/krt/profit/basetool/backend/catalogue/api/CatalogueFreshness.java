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

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How current the catalogue is: the latest applied P4K import run and the last change to a P4K
 * correction (REQ-CATX-004).
 *
 * @param runId the id of the latest applied import run
 * @param buildVersion the game build's version text, or {@code null}
 * @param changeNumber the game build's change number
 * @param patchVersion the patch version, or {@code null} when it is unknown
 * @param patchVersionOrigin the name of the patch version's origin, or {@code null} when unknown
 * @param exportedAt when p4kx exported the catalogue, or {@code null}
 * @param appliedAt when the import was applied, or {@code null}
 * @param completeness per P4K kind name, {@code COMPLETE} or {@code PARTIAL}
 * @param lastCorrectionChangeAt when a P4K correction was last created, changed or lifted, or
 *     {@code null} when there is none
 */
public record CatalogueFreshness(
    @NotNull UUID runId,
    @Nullable String buildVersion,
    long changeNumber,
    @Nullable String patchVersion,
    @Nullable String patchVersionOrigin,
    @Nullable Instant exportedAt,
    @Nullable Instant appliedAt,
    @NotNull @Unmodifiable Map<String, String> completeness,
    @Nullable Instant lastCorrectionChangeAt) {

  /** Copies the completeness map. */
  public CatalogueFreshness {
    completeness = Map.copyOf(completeness);
  }
}

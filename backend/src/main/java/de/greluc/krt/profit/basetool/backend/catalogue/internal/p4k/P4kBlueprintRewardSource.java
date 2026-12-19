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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A contract that draws from a catalogue blueprint pool (REQ-P4K-106), one row of {@code
 * declarations.blueprintRewardSources}.
 *
 * @param generatorGuid the GUID of the contract generator record
 * @param generatorRecordPath the generator's record path without {@code .xml}; the absent value
 *     when the catalogue states none
 * @param contractId the id of the contract within its generator
 * @param title the contract's title, a game text; {@code null} when the catalogue names none
 * @param chance the chance that the contract draws from the pool
 */
public record P4kBlueprintRewardSource(
    @NotNull P4kSourced<String> generatorGuid,
    @NotNull P4kSourced<String> generatorRecordPath,
    @NotNull P4kSourced<String> contractId,
    @Nullable P4kLocalisedText title,
    @NotNull P4kSourced<Double> chance) {

  /**
   * Returns the origin of the source (REQ-P4K-085).
   *
   * @return the strictest origin of its values; a missing title counts as unencrypted
   */
  @NotNull
  public P4kValueOrigin origin() {
    P4kValueOrigin values =
        generatorGuid
            .origin()
            .and(generatorRecordPath.origin())
            .and(contractId.origin())
            .and(chance.origin());
    return title == null ? values : values.and(P4kLocalisedText.originOf(title));
  }
}

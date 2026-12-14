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

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A perk list of the catalogue ({@code definitions.reputationPerks}): the rewards a faction grants
 * at a standing of a scope (REQ-P4K-090).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param perks the perks, entries without a perk left out; {@code null} when the catalogue states
 *     no list
 */
public record P4kReputationPerkListDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @Nullable List<P4kReputationPerk> perks)
    implements P4kRecord {

  /**
   * Returns no name: a perk list has none.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }
}

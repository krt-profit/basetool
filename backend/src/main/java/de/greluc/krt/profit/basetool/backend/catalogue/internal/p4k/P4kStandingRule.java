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

import org.jetbrains.annotations.Nullable;

/**
 * A faction's rule that ties a relation to a standing: at which standing of which scope the faction
 * turns hostile or counts a player as allied (REQ-P4K-089).
 *
 * @param sourceType the rule's type in the game data
 * @param scopeGuid the GUID of the scope the rule reads, or {@code null}
 * @param standingGuid the GUID of the standing the rule names, or {@code null}
 */
public record P4kStandingRule(
    @Nullable String sourceType, @Nullable String scopeGuid, @Nullable String standingGuid) {

  /** The rule a record without one reads as. */
  public static final P4kStandingRule NONE = new P4kStandingRule(null, null, null);
}

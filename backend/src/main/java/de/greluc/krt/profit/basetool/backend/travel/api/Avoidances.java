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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a member does not want to fly through (REQ-TRADE-029). A connection the system graph does
 * not hold has no effect.
 *
 * @param connections the avoided jump connections
 * @param starSystemIds the avoided star systems
 */
public record Avoidances(
    @NotNull @Unmodifiable Set<JumpConnection> connections,
    @NotNull @Unmodifiable Set<UUID> starSystemIds) {

  /** Nothing is avoided. */
  public static final Avoidances NONE = new Avoidances(Set.of(), Set.of());

  /** Copies the sets. */
  public Avoidances {
    connections = Set.copyOf(connections);
    starSystemIds = Set.copyOf(starSystemIds);
  }
}

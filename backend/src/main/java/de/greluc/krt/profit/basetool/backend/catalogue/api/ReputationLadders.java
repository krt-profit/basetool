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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads the reputation ladders of the P4K catalogue a member records standings on (REQ-REP-001).
 */
public interface ReputationLadders {

  /**
   * Returns the factions a member may record a standing for, each with the scopes it shows and the
   * ladder of every scope.
   *
   * <p>A faction is listed when it is neither stamped nor hidden, has an English name and shows at
   * least one scope. A faction shows the scopes of its reputation context, then the scopes its
   * released contracts grant, each once. A scope is shown when it is neither stamped nor hidden,
   * has an English name and a ladder whose every standing is listed and has an English name.
   *
   * @return the factions, ordered by English name
   */
  @NotNull
  @Unmodifiable
  List<ReputationFactionLadder> factions();
}

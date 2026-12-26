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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMarksDto;
import java.util.Collection;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads which of the member's ships have loadouts (REQ-LOADOUT-026). */
@Component
@RequiredArgsConstructor
public class LoadoutMarksBackendClient {

  private final BackendApiClient backendApiClient;

  /**
   * Reads the marks of some ships.
   *
   * @param shipIds the ships, none for the number of all loadouts alone
   * @return the marks of those with a loadout and the number of all loadouts
   */
  public @Nullable LoadoutMarksDto marks(@NotNull Collection<UUID> shipIds) {
    return backendApiClient.get(
        "/api/v1/loadouts/marks?ships={ships}",
        LoadoutMarksDto.class,
        shipIds.stream().map(UUID::toString).collect(Collectors.joining(",")));
  }
}

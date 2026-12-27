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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutMarksBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Reads the loadout marks of the ships „Meine Schiffe" lists (REQ-LOADOUT-027). */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShipLoadoutMarksLoader {

  private final LoadoutMarksBackendClient marks;

  /**
   * Reads the marks of some ships in one request.
   *
   * @param ships the listed ships
   * @return the marks by ship, without the ships that have no loadout; empty when they cannot be
   *     read
   */
  @NotNull
  @Unmodifiable
  public Map<UUID, ShipLoadoutMark> of(@NotNull List<ShipDto> ships) {
    if (ships.isEmpty()) {
      return Map.of();
    }
    List<UUID> ids = ships.stream().map(ShipDto::id).toList();
    LoadoutMarksDto read = SectionFallback.load(log, "ship-loadouts", () -> marks.marks(ids), null);
    return read == null
        ? Map.of()
        : read.ships().stream()
            .collect(Collectors.toUnmodifiableMap(ShipLoadoutMark::shipId, Function.identity()));
  }
}

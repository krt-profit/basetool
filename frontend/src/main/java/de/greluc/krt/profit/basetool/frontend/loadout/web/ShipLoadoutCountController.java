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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutMarksBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCounts;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tells the hangar page how many loadouts a write to a ship touches (REQ-LOADOUT-019). */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class ShipLoadoutCountController {

  private final LoadoutMarksBackendClient marks;

  /**
   * Counts the loadouts of a ship and of the whole hangar.
   *
   * @param shipId the ship, or {@code null} for the whole hangar alone
   * @return the numbers, or the relayed refusal
   */
  @GetMapping("/hangar/loadout-counts")
  public ResponseEntity<Object> countLoadouts(@RequestParam(required = false) UUID shipId) {
    return relay(log, "count loadouts (ajax)", () -> ResponseEntity.ok(counts(shipId)));
  }

  private @NotNull LoadoutCounts counts(@Nullable UUID shipId) {
    LoadoutMarksDto read = marks.marks(shipId == null ? List.of() : List.of(shipId));
    if (read == null) {
      return new LoadoutCounts(0L, 0L);
    }
    return new LoadoutCounts(
        read.ships().stream().mapToLong(ShipLoadoutMark::loadouts).sum(), read.total());
  }
}

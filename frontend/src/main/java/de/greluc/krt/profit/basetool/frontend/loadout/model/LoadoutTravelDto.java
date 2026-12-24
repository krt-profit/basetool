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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How a ship moves and what it emits, as stored per part (REQ-LCALC-003).
 *
 * @param flight the flight controllers
 * @param quantumDrives the quantum drives
 * @param signatures the parts with a signature
 */
@DtoMirror
public record LoadoutTravelDto(
    @NotNull @Unmodifiable List<LoadoutFlightDto> flight,
    @NotNull @Unmodifiable List<LoadoutQuantumDriveDto> quantumDrives,
    @NotNull @Unmodifiable List<LoadoutSignatureDto> signatures) {

  /**
   * Copies the lists.
   *
   * @param flight the flight controllers
   * @param quantumDrives the quantum drives
   * @param signatures the parts with a signature
   */
  public LoadoutTravelDto {
    flight = List.copyOf(flight);
    quantumDrives = List.copyOf(quantumDrives);
    signatures = List.copyOf(signatures);
  }
}

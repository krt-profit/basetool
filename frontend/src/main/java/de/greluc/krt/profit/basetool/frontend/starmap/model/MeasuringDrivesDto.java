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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MeasuringDrivesDto}: the quantum drives a member can choose
 * for a ship type (REQ-TRADE-019).
 *
 * @param fitKnown whether the drives are known to fit
 * @param drives the drives by size and name
 */
@DtoMirror
public record MeasuringDrivesDto(boolean fitKnown, List<OfferedDrive> drives) {

  /**
   * A quantum drive.
   *
   * @param id its item
   * @param name its English name
   * @param nameDe its German name, or {@code null}
   * @param size its size, or {@code null}
   * @param factory whether the ship type leaves the factory with it
   */
  public record OfferedDrive(UUID id, String name, String nameDe, Integer size, boolean factory) {}
}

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
 * Frontend mirror of the backend {@code MeasuringShipsDto}: the ships a member can measure with
 * (REQ-MAP-004).
 *
 * @param own their own ships that take a quantum drive, by name
 * @param types the offered ship types that take a quantum drive, by name
 */
@DtoMirror
public record MeasuringShipsDto(List<OwnShip> own, List<OfferedType> types) {

  /**
   * An own ship.
   *
   * @param id the stored ship
   * @param shipTypeId its type
   * @param name the name the member gave it, or {@code null}
   * @param typeName the English name of its type
   * @param typeNameDe the German name of its type, or {@code null}
   */
  public record OwnShip(
      UUID id, UUID shipTypeId, String name, String typeName, String typeNameDe) {}

  /**
   * A ship type.
   *
   * @param id the ship type
   * @param name its English name
   * @param nameDe its German name, or {@code null}
   */
  public record OfferedType(UUID id, String name, String nameDe) {}
}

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

import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Data transfer record carrying Ship Type payload.
 *
 * @param id the ship type's id
 * @param name its name
 * @param manufacturer its manufacturer
 * @param description its English description, falling back to the German one
 * @param scu its normal cargo capacity, or {@code null} when it is unknown
 * @param hidden whether an admin hid it from the pickers
 * @param catalogueFacts the source-owned vehicle facts, or {@code null} in a summary
 * @param noLongerInGame whether the P4K stamped it as gone from the game or an admin hid it through
 *     a review case; an existing ship of the type then shows the "no longer in the game" notice
 *     (REQ-P4K-013)
 * @param nameDe its German name, or {@code null} (REQ-P4K-023)
 * @param descriptionInEnglish whether its description is the English source variant (REQ-P4K-023)
 * @param notInGame whether the game files do not list it, so the pickers never offer it and an
 *     existing ship of the type shows the "not in the game" notice (REQ-P4K-080)
 * @param typeStatus the status its chip shows (REQ-P4K-081)
 * @param conceptOverride the administrator's concept-ship override (REQ-P4K-081)
 */
public record ShipTypeDto(
    UUID id,
    String name,
    ManufacturerDto manufacturer,
    String description,
    BigDecimal scu,
    boolean hidden,
    @Nullable ShipCatalogueFacts catalogueFacts,
    boolean noLongerInGame,
    @Nullable String nameDe,
    boolean descriptionInEnglish,
    boolean notInGame,
    @NotNull ShipTypeStatus typeStatus,
    @NotNull ConceptOverrideDto conceptOverride) {

  /**
   * Creates a flight-ready ship type the game files list, without a German name or an override.
   *
   * @param id the ship type's id
   * @param name its name
   * @param manufacturer its manufacturer
   * @param description its English description, falling back to the German one
   * @param scu its normal cargo capacity, or {@code null} when it is unknown
   * @param hidden whether an admin hid it from the pickers
   * @param catalogueFacts the source-owned vehicle facts, or {@code null} in a summary
   * @param noLongerInGame whether it is gone from the game or hidden through a review case
   */
  public ShipTypeDto(
      UUID id,
      String name,
      ManufacturerDto manufacturer,
      String description,
      BigDecimal scu,
      boolean hidden,
      @Nullable ShipCatalogueFacts catalogueFacts,
      boolean noLongerInGame) {
    this(
        id,
        name,
        manufacturer,
        description,
        scu,
        hidden,
        catalogueFacts,
        noLongerInGame,
        null,
        false,
        false,
        ShipTypeStatus.FLIGHT_READY,
        ConceptOverrideDto.AUTOMATIC);
  }

  /** Creates a ship summary of a type still in the game, without source-owned catalogue facts. */
  public ShipTypeDto(
      UUID id,
      String name,
      ManufacturerDto manufacturer,
      String description,
      BigDecimal scu,
      boolean hidden) {
    this(id, name, manufacturer, description, scu, hidden, null, false);
  }
}

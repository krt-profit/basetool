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

import de.greluc.krt.profit.basetool.backend.platform.api.CentralMapperConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** MapStruct mapper of the catalogue's {@link ShipType} to its outbound DTO. */
@Mapper(config = CentralMapperConfig.class, uses = ManufacturerMapper.class)
public interface ShipTypeMapper {

  /**
   * Maps a {@link ShipType} to its DTO, with {@code description} taken from {@code descriptionEn},
   * falling back to {@code descriptionDe} only when no English description exists (REQ-P4K-023).
   * The DTO indicates whether the selected description came from the English source.
   *
   * @param shipType the entity to project; {@code null} returns {@code null}
   * @return the ship-type DTO
   */
  @Mapping(
      target = "description",
      expression =
          "java(shipType.getDescriptionEn() != null ? shipType.getDescriptionEn()"
              + " : shipType.getDescriptionDe())")
  @Mapping(
      target = "descriptionInEnglish",
      expression = "java(shipType.getDescriptionEn() != null)")
  @Mapping(target = "scu", expression = "java(shipType.cargoCapacityScu())")
  @Mapping(target = "catalogueFacts", expression = "java(ShipCatalogueFacts.of(shipType))")
  @Mapping(target = "noLongerInGame", expression = "java(shipType.isP4kRetired())")
  @Mapping(target = "notInGame", expression = "java(OfferedShipTypes.isNotInGame(shipType))")
  @Mapping(target = "typeStatus", expression = "java(ConceptShips.typeStatus(shipType))")
  @Mapping(
      target = "conceptOverride",
      expression =
          "java(new ConceptOverrideDto(shipType.getConceptOverride(),"
              + " shipType.getConceptOverrideVersion(),"
              + " ConceptShips.contradictsSources(shipType),"
              + " shipType.isLoanerMatrixGrants(), shipType.isRsiPledgeListed(),"
              + " shipType.getRsiProductionStatus()))")
  ShipTypeDto toDto(ShipType shipType);
}

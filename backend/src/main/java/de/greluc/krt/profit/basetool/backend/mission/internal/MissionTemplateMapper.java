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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.CentralMapperConfig;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Maps a persisted mission template to its editor and preview response. */
@Mapper(config = CentralMapperConfig.class, uses = ShipTypeMapper.class)
interface MissionTemplateMapper {

  /**
   * Maps the saved template, its ordered planning rows and the ship types of its units that
   * missions refuse.
   *
   * @param template the saved template
   * @param refusedShipTypes the ship types its units name that missions refuse, in response order
   * @return the reusable plan and current revision
   */
  @Mapping(target = "owningOrgUnitId", source = "template.owningOrgUnit.id")
  @Mapping(target = "refusedShipTypes", source = "refusedShipTypes")
  MissionTemplateDto toDto(MissionTemplate template, List<ShipType> refusedShipTypes);
}

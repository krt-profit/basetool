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
import org.mapstruct.Named;

/** MapStruct mapper between Location entities and DTOs. */
@Mapper(config = CentralMapperConfig.class)
public interface LocationMapper {
  /** Maps a {@link Location} entity to its outbound DTO, without the P4K and UEX names. */
  @Mapping(target = "starmapObjectId", source = "id")
  @Mapping(target = "p4kName", ignore = true)
  @Mapping(target = "p4kNameDe", ignore = true)
  @Mapping(target = "uexName", ignore = true)
  LocationDto toDto(Location entity);

  /** Builds a {@link Location} that refers to the stored place of the inbound DTO's id. */
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "city", ignore = true)
  @Mapping(target = "spaceStation", ignore = true)
  Location toEntity(LocationDto dto);

  /**
   * Builds a new {@link Location} entity on the starmap object the inbound DTO names (REQ-P4K-115);
   * the DTO's own id and version are ignored, so JPA performs an INSERT.
   */
  @Named("newLocation")
  @Mapping(target = "id", source = "starmapObjectId")
  @Mapping(target = "version", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "city", ignore = true)
  @Mapping(target = "spaceStation", ignore = true)
  Location toNewEntity(LocationDto dto);
}

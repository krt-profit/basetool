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

package de.greluc.krt.profit.basetool.backend.mapper;

import static org.junit.jupiter.api.Assertions.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class LocationMapperTest {

  private final LocationMapper mapper = Mappers.getMapper(LocationMapper.class);

  @Test
  void toDto_shouldMapExposedFields() {
    UUID id = UUID.randomUUID();
    Location entity = new Location();
    entity.setId(id);
    entity.setName("Port Olisar");
    entity.setDescription("Crusader station");
    entity.setHidden(false);
    entity.setHomeLocation(true);
    entity.setVersion(3L);

    LocationDto dto = mapper.toDto(entity);

    assertNotNull(dto);
    assertEquals(id, dto.id());
    assertEquals(id, dto.starmapObjectId());
    assertEquals("Port Olisar", dto.name());
    assertEquals("Crusader station", dto.description());
    assertFalse(dto.hidden());
    assertTrue(dto.homeLocation());
    assertEquals(3L, dto.version());
  }

  @Test
  void toEntity_shouldMapExposedFields() {
    UUID id = UUID.randomUUID();
    LocationDto dto =
        new LocationDto(id, "Lorville", "Hurston city", true, true, 1L, null, null, null, null);

    Location entity = mapper.toEntity(dto);

    assertNotNull(entity);
    assertEquals(id, entity.getId());
    assertEquals("Lorville", entity.getName());
    assertEquals("Hurston city", entity.getDescription());
    assertTrue(entity.getHidden());
    assertTrue(entity.getHomeLocation());
    assertEquals(1L, entity.getVersion());
    assertNull(entity.getCity());
    assertNull(entity.getSpaceStation());
  }

  @Test
  void toNewEntity_takesTheIdOfTheStarmapObject_andIsNew() {
    UUID object = UUID.randomUUID();
    StoragePlaceCreateRequest request =
        new StoragePlaceCreateRequest("New", "Text", false, true, object, UUID.randomUUID());

    Location entity = mapper.toNewEntity(request);

    assertEquals(object, entity.getId());
    assertNull(entity.getVersion());
    assertTrue(entity.isNew());
    assertEquals("New", entity.getName());
    assertEquals("Text", entity.getDescription());
    assertTrue(entity.getHomeLocation());
  }

  @Test
  void nullSafety_shouldReturnNull_whenSourceNull() {
    assertNull(mapper.toDto(null));
    assertNull(mapper.toEntity(null));
    assertNull(mapper.toNewEntity(null));
  }
}

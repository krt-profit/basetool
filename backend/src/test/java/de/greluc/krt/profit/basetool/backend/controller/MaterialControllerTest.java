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

package de.greluc.krt.profit.basetool.backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialCreateDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialMatrixItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialOccurrenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialOccurrenceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialOccurrenceService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialService;
import de.greluc.krt.profit.basetool.backend.catalogue.web.MaterialController;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class MaterialControllerTest {

  @Mock private MaterialService materialService;

  @Mock private MaterialMapper materialMapper;

  @Mock private MaterialOccurrenceService materialOccurrenceService;

  @InjectMocks private MaterialController materialController;

  @Test
  void getMaterialOccurrences_returnsTheServiceList() {
    UUID id = UUID.randomUUID();
    List<MaterialOccurrenceDto> occurrences =
        List.of(
            new MaterialOccurrenceDto(
                UUID.randomUUID(), MaterialOccurrenceKind.MOON, "Aberdeen", "Stanton", "Hurston"));
    when(materialOccurrenceService.getOccurrences(id)).thenReturn(occurrences);

    assertEquals(occurrences, materialController.getMaterialOccurrences(id));
  }

  @Test
  void getJobOrderMaterials_ShouldReturnOnlyJobOrderMaterials() {
    Material mat = new Material();
    mat.setId(UUID.randomUUID());
    mat.setName("Agricium");
    mat.setType(MaterialType.RAW);
    mat.setIsJobOrder(true);

    MaterialDto dto =
        new MaterialDto(
            mat.getId(),
            "Agricium",
            "RAW",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            true,
            false,
            true,
            0L);

    when(materialService.getAllJobOrderMaterials()).thenReturn(List.of(mat));
    when(materialMapper.toDto(mat)).thenReturn(dto);

    List<MaterialDto> result = materialController.getJobOrderMaterials();

    assertEquals(1, result.size());
    assertEquals("Agricium", result.get(0).name());
    assertEquals(true, result.get(0).isJobOrder());
  }

  @Test
  void getAllMaterials_byDefault_returnsVisibleOnly() {
    when(materialService.getVisibleMaterials(any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(minimalDto(UUID.randomUUID(), "Agricium", true))));

    PageResponse<MaterialDto> result =
        materialController.getAllMaterials(false, false, 0, 10, null, null);

    assertEquals(1, result.content().size());
    verify(materialService).getVisibleMaterials(any(Pageable.class));
    verify(materialService, never()).getAllMaterials(any(Pageable.class));
  }

  @Test
  void getAllMaterials_includeHidden_returnsFullCatalogForAdmin() {
    when(materialService.getAllMaterials(any(Pageable.class)))
        .thenReturn(
            new PageImpl<>(
                List.of(minimalDto(UUID.randomUUID(), "Ace Interceptor Helmet", false))));

    PageResponse<MaterialDto> result =
        materialController.getAllMaterials(false, true, 0, 10, null, null);

    assertEquals(1, result.content().size());
    verify(materialService).getAllMaterials(any(Pageable.class));
    verify(materialService, never()).getVisibleMaterials(any(Pageable.class));
  }

  @Test
  void getAllMaterials_withQuery_searchesTheStrippedNameIncludingHidden() {
    when(materialService.searchMaterials(eq("Alu"), eq(true), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(minimalDto(UUID.randomUUID(), "Aluminum", false))));

    PageResponse<MaterialDto> result =
        materialController.getAllMaterials(false, true, 0, 25, "name,asc", " Alu ");

    assertEquals(1, result.content().size());
    verify(materialService, never()).getAllMaterials(any(Pageable.class));
  }

  @Test
  void getAllMaterials_withQueryButNotHidden_searchesVisibleOnly() {
    when(materialService.searchMaterials(eq("Alu"), eq(false), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    materialController.getAllMaterials(false, false, 0, 25, null, "Alu");

    verify(materialService).searchMaterials(eq("Alu"), eq(false), any(Pageable.class));
    verify(materialService, never()).getVisibleMaterials(any(Pageable.class));
  }

  @Test
  void getMaterialMatrixItems_relaysFilterParamsToService() {
    UUID categoryId = UUID.randomUUID();
    when(materialService.getMatrixItems(
            eq(List.of("Aluminum")),
            eq(List.of("Stanton")),
            eq(Boolean.TRUE),
            eq(null),
            eq(categoryId),
            any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    PageResponse<MaterialMatrixItemDto> result =
        materialController.getMaterialMatrixItems(
            0, 100000, null, List.of("Aluminum"), List.of("Stanton"), true, null, categoryId);

    assertEquals(0, result.content().size());
    verify(materialService)
        .getMatrixItems(
            eq(List.of("Aluminum")),
            eq(List.of("Stanton")),
            eq(Boolean.TRUE),
            eq(null),
            eq(categoryId),
            any(Pageable.class));
  }

  @Test
  void getMaterialMatrixItems_withoutFilters_passesNullsForEveryDimension() {
    when(materialService.getMatrixItems(
            eq(null), eq(null), eq(null), eq(null), eq(null), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    PageResponse<MaterialMatrixItemDto> result =
        materialController.getMaterialMatrixItems(null, null, null, null, null, null, null, null);

    assertEquals(0, result.content().size());
    verify(materialService)
        .getMatrixItems(eq(null), eq(null), eq(null), eq(null), eq(null), any(Pageable.class));
  }

  private static MaterialDto minimalDto(UUID id, String name, boolean visible) {
    return new MaterialDto(
        id, name, "RAW", null, null, null, null, null, null, null, null, null, null, visible, 0L);
  }

  @Test
  void createMaterial_delegatesToService_andReturnsMappedDto() {
    MaterialCreateDto request =
        new MaterialCreateDto(
            "Raw Ouratite", "RAW", "SCU", "manual", null, null, true, false, false, false, false);
    Material persisted = new Material();
    persisted.setId(UUID.randomUUID());
    persisted.setName("Raw Ouratite");

    MaterialDto responseDto =
        new MaterialDto(
            persisted.getId(),
            "Raw Ouratite",
            "RAW",
            "SCU",
            "manual",
            null,
            null,
            false,
            false,
            false,
            true,
            false,
            true,
            true,
            0L);

    when(materialService.createMaterial(request)).thenReturn(persisted);
    when(materialMapper.toDto(persisted)).thenReturn(responseDto);

    MaterialDto result = materialController.createMaterial(request);

    assertEquals(responseDto, result);
    assertEquals(true, result.isManualEntry(), "Server-stamped audit flag is propagated");
  }
}

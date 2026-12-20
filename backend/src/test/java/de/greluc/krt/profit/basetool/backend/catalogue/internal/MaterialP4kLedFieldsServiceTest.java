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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialDeletionObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The admin edit keeps the resource group and refined material of a P4K-known material, which only
 * a P4K correction changes, and edits them on a material the P4K does not know (REQ-P4K-024,
 * REQ-P4K-025).
 */
@ExtendWith(MockitoExtension.class)
class MaterialP4kLedFieldsServiceTest {

  @Mock private MaterialRepository materialRepository;
  @Mock private MaterialPriceRepository materialPriceRepository;
  @Mock private MaterialCategoryRepository materialCategoryRepository;
  @Mock private MaterialMapper materialMapper;
  @Mock private MaterialDeletionObserver materialDeletionObserver;
  @Mock private AuditRecorder auditRecorder;

  @InjectMocks private MaterialService materialService;

  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000f0001");

  private static MaterialCategory category(@NotNull String name) {
    MaterialCategory category = new MaterialCategory();
    category.setId(UUID.randomUUID());
    category.setName(name);
    return category;
  }

  private static Material material(@NotNull String name) {
    Material material = new Material();
    material.setId(UUID.randomUUID());
    material.setName(name);
    material.setType(MaterialType.REFINED);
    return material;
  }

  private static Material stored(@Nullable UUID p4kUuid, @Nullable MaterialCategory category) {
    Material material = new Material();
    material.setId(ID);
    material.setName("Borase");
    material.setType(MaterialType.RAW);
    material.setP4kUuid(p4kUuid);
    material.setCategory(category);
    material.setVersion(4L);
    return material;
  }

  private static Material edit(@Nullable MaterialCategory category, @Nullable Material refined) {
    Material update = new Material();
    update.setName("Borase");
    update.setType(MaterialType.RAW);
    update.setCategory(category);
    update.setRefinedMaterial(refined);
    update.setVersion(4L);
    return update;
  }

  private void storing(@NotNull Material material) {
    when(materialRepository.findById(ID)).thenReturn(Optional.of(material));
  }

  @Test
  void changingTheGroupOfAP4kKnownMaterial_isRefusedBeforeAnyWrite() {
    MaterialCategory mineral = category("Mineral");
    Material borase = stored(UUID.randomUUID(), mineral);
    storing(borase);

    assertThatThrownBy(() -> materialService.updateMaterial(ID, edit(category("Metal"), null)))
        .isInstanceOf(BadRequestException.class);

    assertThat(borase.getCategory()).isEqualTo(mineral);
    verify(materialRepository, never()).save(any(Material.class));
    verifyNoInteractions(auditRecorder);
  }

  @Test
  void changingTheRefinedMaterialOfAP4kKnownMaterial_isRefused() {
    Material borase = stored(UUID.randomUUID(), null);
    storing(borase);

    assertThatThrownBy(() -> materialService.updateMaterial(ID, edit(null, material("Aslarite"))))
        .isInstanceOf(BadRequestException.class);

    assertThat(borase.getRefinedMaterial()).isNull();
  }

  @Test
  void anEditLeavingTheP4kLedFields_savesTheOtherFields() {
    MaterialCategory mineral = category("Mineral");
    Material borase = stored(UUID.randomUUID(), mineral);
    storing(borase);
    when(materialCategoryRepository.findById(mineral.getId())).thenReturn(Optional.of(mineral));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));
    Material update = edit(mineral, null);
    update.setIsJobOrder(true);

    materialService.updateMaterial(ID, update);

    assertThat(borase.getIsJobOrder()).isTrue();
    assertThat(borase.getCategory()).isEqualTo(mineral);
  }

  @Test
  void changingTheGroupOfAMaterialTheP4kDoesNotKnow_isSaved() {
    MaterialCategory metal = category("Metal");
    Material manual = stored(null, null);
    storing(manual);
    when(materialCategoryRepository.findById(metal.getId())).thenReturn(Optional.of(metal));
    when(materialRepository.save(any(Material.class))).thenAnswer(inv -> inv.getArgument(0));

    materialService.updateMaterial(ID, edit(metal, null));

    assertThat(manual.getCategory()).isEqualTo(metal);
  }
}

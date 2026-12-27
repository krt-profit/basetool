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

package de.greluc.krt.profit.basetool.backend.inventory.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredMaterialException;
import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.kernel.AppExceptionKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The refusal of one entry of a booking answers as that refusal, plus its position. */
class InventoryBatchEntryExceptionTest {

  @Test
  void answersWithTheRefusalsStatusCodeTextsAndProperties() {
    UUID materialId = UUID.randomUUID();
    AppException refusal = new RetiredMaterialException(materialId);

    InventoryBatchEntryException wrapped = new InventoryBatchEntryException(3, refusal);

    assertThat(wrapped.status()).isEqualTo(refusal.status());
    assertThat(wrapped.code()).isEqualTo(refusal.code());
    assertThat(wrapped.titleKey()).isEqualTo(refusal.titleKey());
    assertThat(wrapped.detailKey()).isEqualTo(refusal.detailKey());
    assertThat(wrapped.typeSuffix()).isEqualTo(refusal.typeSuffix());
    assertThat(wrapped.logLabel()).isEqualTo(refusal.logLabel());
    assertThat(wrapped.disclosurePolicy()).isEqualTo(refusal.disclosurePolicy());
    assertThat(wrapped.routineAnswer()).isEqualTo(refusal.routineAnswer());
    assertThat(wrapped.responseHeaders()).isEqualTo(refusal.responseHeaders());
    assertThat(wrapped.getMessage()).isEqualTo(refusal.getMessage());
    assertThat(wrapped.getCause()).isSameAs(refusal);
    assertThat(wrapped.getEntry()).isEqualTo(3);
    assertThat(wrapped.extraProperties())
        .containsOnly(
            entry("materialId", materialId.toString()),
            entry(InventoryBatchEntryException.ENTRY_PROPERTY, 3));
  }

  @Test
  void passesTheArgumentsOfTheRefusalsTextOn() {
    AppException refusal = new BusinessConflictException("error.some.key", List.of("Alpha", "7"));

    assertThat(new InventoryBatchEntryException(2, refusal).messageArguments())
        .containsExactly("Alpha", "7");
  }

  @Test
  void aRefusalWithoutPropertiesCarriesOnlyThePosition() {
    InventoryBatchEntryException wrapped =
        new InventoryBatchEntryException(1, new BadRequestException("Material stock requires"));

    assertThat(wrapped.code()).isEqualTo(AppExceptionKind.BAD_REQUEST.code());
    assertThat(wrapped.extraProperties())
        .containsOnly(entry(InventoryBatchEntryException.ENTRY_PROPERTY, 1));
    Map<String, Object> logged = Map.copyOf(wrapped.logExtra());
    assertThat(logged).containsOnly(entry(InventoryBatchEntryException.ENTRY_PROPERTY, 1));
  }
}

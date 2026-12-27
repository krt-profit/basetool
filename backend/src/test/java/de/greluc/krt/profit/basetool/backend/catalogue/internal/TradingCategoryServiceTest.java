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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests of {@link TradingCategoryService} (REQ-TRADE-047). */
@ExtendWith(MockitoExtension.class)
class TradingCategoryServiceTest {

  private static final UUID METAL = UUID.randomUUID();
  private static final UUID ALLOY = UUID.randomUUID();

  @Mock private MaterialCategoryRepository categoryRepository;
  @Mock private MaterialPriceRepository priceRepository;

  @InjectMocks private TradingCategoryService service;

  @Test
  void theOptionsAreTheGroupsOfTheTradedCommodities() {
    when(categoryRepository.findNodes()).thenReturn(tree());
    when(priceRepository.findTradedCategoryIds()).thenReturn(Set.of(ALLOY));

    assertThat(service.findOptions())
        .containsExactly(
            new TradingCategoryDto(METAL, "Metal", 0), new TradingCategoryDto(ALLOY, "Alloy", 1));
  }

  @Test
  void aChosenGroupStandsForItselfAndItsSubgroups() {
    when(categoryRepository.findNodes()).thenReturn(tree());

    assertThat(service.withSubgroups(METAL)).containsExactlyInAnyOrder(METAL, ALLOY);
  }

  private static List<MaterialCategoryNode> tree() {
    return List.of(
        new MaterialCategoryNode(METAL, "Metal", null, true),
        new MaterialCategoryNode(ALLOY, "Alloy", METAL, true));
  }
}

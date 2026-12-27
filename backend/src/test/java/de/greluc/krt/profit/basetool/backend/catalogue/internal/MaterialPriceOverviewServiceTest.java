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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPriceOverviewDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** Unit tests of the material list's prices, order and pages (REQ-UI-039). */
@ExtendWith(MockitoExtension.class)
class MaterialPriceOverviewServiceTest {

  private static final UUID GOLD = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID AGRICIUM = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID TIN = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final UUID METAL = UUID.fromString("00000000-0000-0000-0000-000000000009");

  @Mock private MaterialPriceRepository materialPriceRepository;

  @InjectMocks private MaterialPriceOverviewService service;

  /** Each terminal enters with its average, or with its last price without one. */
  @Test
  void prices_areTheBestExpectedOnes() {
    when(materialPriceRepository.findTradeRows(any()))
        .thenReturn(
            List.of(
                row(GOLD, "Gold", "500", "520", "600", "540"),
                row(GOLD, "Gold", "510", "505", "560", "555"),
                row(GOLD, "Gold", "515", null, "550", "0"),
                row(GOLD, "Gold", null, "1", "0", "999")));

    assertThat(service.getMaterialPriceOverview(null, PageRequest.of(0, 10)).getContent())
        .singleElement()
        .satisfies(gold -> {
          assertThat(gold.minPriceBuy()).isEqualByComparingTo("505");
          assertThat(gold.maxPriceSell()).isEqualByComparingTo("555");
          assertThat(gold.category()).isEqualTo(new MaterialCategoryDto(METAL, "Metal", 3L));
          assertThat(gold.isIllegal()).isTrue();
          assertThat(gold.isVolatileQt()).isFalse();
          assertThat(gold.isVolatileTime()).isFalse();
          assertThat(gold.nameDe()).isEqualTo("Gold (de)");
        });
  }

  /** A side no terminal trades has no price, whatever average is stored. */
  @Test
  void aSideWithoutAPositiveLastPrice_hasNoPrice() {
    when(materialPriceRepository.findTradeRows(any()))
        .thenReturn(List.of(row(TIN, "Tin", null, "70", "90", null)));

    assertThat(service.getMaterialPriceOverview(null, PageRequest.of(0, 10)).getContent())
        .extracting(MaterialPriceOverviewDto::minPriceBuy, MaterialPriceOverviewDto::maxPriceSell)
        .containsExactly(tuple(null, new BigDecimal("90")));
  }

  /** The order by a price follows the shown price, and materials without it come last. */
  @Test
  void sortingByAPrice_followsTheExpectedPrice_withMissingOnesLastInBothDirections() {
    when(materialPriceRepository.findTradeRows(any()))
        .thenReturn(
            List.of(
                row(TIN, "Tin", "5", null, null, null),
                row(GOLD, "Gold", null, null, "600", "540"),
                row(AGRICIUM, "Agricium", null, null, "560", "555")));

    assertThat(names(Sort.by(Sort.Direction.DESC, "maxPriceSell")))
        .containsExactly("Agricium", "Gold", "Tin");
    assertThat(names(Sort.by("maxPriceSell"))).containsExactly("Gold", "Agricium", "Tin");
    assertThat(names(Sort.by(Sort.Direction.DESC, "minPriceBuy")))
        .containsExactly("Tin", "Gold", "Agricium");
  }

  /** The pages follow the order by name and count every material once. */
  @Test
  void pages_followTheNameOrder_andCountMaterials() {
    when(materialPriceRepository.findTradeRows(any()))
        .thenReturn(
            List.of(
                row(TIN, "tin", null, null, "9", null),
                row(GOLD, "Gold", null, null, "8", null),
                row(GOLD, "Gold", null, null, "7", null),
                row(AGRICIUM, "Agricium", null, null, "6", null)));

    Page<MaterialPriceOverviewDto> second =
        service.getMaterialPriceOverview(null, PageRequest.of(1, 2, Sort.by("name")));

    assertThat(second.getContent())
        .extracting(MaterialPriceOverviewDto::name)
        .containsExactly("tin");
    assertThat(second.getTotalElements()).isEqualTo(3);
    assertThat(names(Sort.by(Sort.Direction.DESC, "name")))
        .containsExactly("tin", "Gold", "Agricium");
    assertThat(names(Sort.by(Sort.Direction.DESC, "id")))
        .containsExactly("tin", "Agricium", "Gold");
  }

  /** One query serves the list, with the name escaped for the pattern. */
  @Test
  void theNameFilter_isEscaped_andOneQueryServesTheList() {
    when(materialPriceRepository.findTradeRows("Ore\\_B"))
        .thenReturn(
            List.of(
                row(TIN, "Ore_B", null, null, "9", null),
                row(GOLD, "Ore_B2", "1", null, "9", null)));

    assertThat(service.getMaterialPriceOverview("Ore_B", PageRequest.of(0, 10))).hasSize(2);

    verify(materialPriceRepository).findTradeRows("Ore\\_B");
    verifyNoMoreInteractions(materialPriceRepository);
  }

  @Test
  void anUnknownSortProperty_isRefused() {
    when(materialPriceRepository.findTradeRows(any())).thenReturn(List.of());
    PageRequest unknown = PageRequest.of(0, 10, Sort.by("version"));

    assertThatThrownBy(() -> service.getMaterialPriceOverview(null, unknown))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /**
   * The names of the first page in an order.
   *
   * @param sort the order
   * @return the names
   */
  private @NotNull List<String> names(@NotNull Sort sort) {
    return service
        .getMaterialPriceOverview(null, PageRequest.of(0, 10, sort))
        .map(MaterialPriceOverviewDto::name)
        .getContent();
  }

  /**
   * One material at one terminal.
   *
   * @param id the material
   * @param name its name
   * @param buy the last reported purchase price, or {@code null}
   * @param buyAvg UEX's average purchase price, or {@code null}
   * @param sell the last reported sale price, or {@code null}
   * @param sellAvg UEX's average sale price, or {@code null}
   * @return the row
   */
  private static @NotNull MaterialTradeRow row(
      @NotNull UUID id,
      @NotNull String name,
      @Nullable String buy,
      @Nullable String buyAvg,
      @Nullable String sell,
      @Nullable String sellAvg) {
    return new MaterialTradeRow(
        id,
        name,
        name + " (de)",
        METAL,
        "Metal",
        3L,
        1,
        0,
        null,
        decimal(buy),
        decimal(buyAvg),
        decimal(sell),
        decimal(sellAvg));
  }

  /**
   * Reads a price.
   *
   * @param value the digits, or {@code null}
   * @return the price, or {@code null}
   */
  private static @Nullable BigDecimal decimal(@Nullable String value) {
    return value == null ? null : new BigDecimal(value);
  }
}

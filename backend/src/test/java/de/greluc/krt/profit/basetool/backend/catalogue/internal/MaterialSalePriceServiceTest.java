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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSaleQuote;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSaleQuote.TerminalSalePrice;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link MaterialSalePriceService} (REQ-INV-072): no query for no material, the
 * highest and lowest price with the first terminal by name on a tie, the average rounded like the
 * material page's, and each terminal's expected price (REQ-DATA-030).
 */
class MaterialSalePriceServiceTest {

  private final MaterialPriceRepository repository = mock(MaterialPriceRepository.class);
  private final MaterialSalePriceService service = new MaterialSalePriceService(repository);

  @Test
  void noMaterialRunsNoQuery() {
    assertThat(service.quotes(List.of())).isEmpty();

    verifyNoInteractions(repository);
  }

  @Test
  void condensesEachMaterialsTerminals_firstByNameOnATie() {
    UUID agricium = UUID.randomUUID();
    UUID titanium = UUID.randomUUID();
    UUID unpriced = UUID.randomUUID();
    List<UUID> ids = List.of(agricium, titanium, unpriced);
    when(repository.findSaleRows(ids))
        .thenReturn(
            List.of(
                row(agricium, "Alpha", "2700"),
                row(titanium, "Baijini Point", "820"),
                row(agricium, "Bravo", "2700"),
                row(agricium, "Charlie", "2500"),
                row(agricium, "Delta", "2500"),
                row(agricium, "Echo", "2601")));

    assertThat(service.quotes(ids))
        .containsOnlyKeys(agricium, titanium)
        .containsEntry(
            agricium,
            new MaterialSaleQuote(
                price("2700", "Alpha"), price("2500", "Charlie"), new BigDecimal("2600.20"), 5))
        .containsEntry(
            titanium,
            new MaterialSaleQuote(
                price("820", "Baijini Point"),
                price("820", "Baijini Point"),
                new BigDecimal("820.00"),
                1));
  }

  /** The highest, the lowest and the mean price come from UEX's average of each terminal. */
  @Test
  void eachTerminalEntersWithItsUexAverage_orItsLastPriceWithoutOne() {
    UUID agricium = UUID.randomUUID();
    when(repository.findSaleRows(List.of(agricium)))
        .thenReturn(
            List.of(
                row(agricium, "Alpha", "600", "540"),
                row(agricium, "Bravo", "550", "560"),
                row(agricium, "Charlie", "500", "0"),
                row(agricium, "Delta", "490", "501")));

    assertThat(service.quotes(List.of(agricium)))
        .containsEntry(
            agricium,
            new MaterialSaleQuote(
                price("560", "Bravo"), price("500", "Charlie"), new BigDecimal("525.25"), 4));
  }

  /** Equal averages tie by terminal name, whatever was reported last. */
  @Test
  void equalAverages_keepTheFirstTerminalByName() {
    UUID agricium = UUID.randomUUID();
    when(repository.findSaleRows(List.of(agricium)))
        .thenReturn(
            List.of(row(agricium, "Alpha", "510", "540"), row(agricium, "Bravo", "600", "540")));

    assertThat(service.quotes(List.of(agricium)))
        .containsEntry(
            agricium,
            new MaterialSaleQuote(
                price("540", "Alpha"), price("540", "Alpha"), new BigDecimal("540.00"), 2));
  }

  /** The rows arrive in no order, and the case of a name does not matter. */
  @Test
  void aTie_goesToTheTerminalFirstByName_whateverTheOrderOfTheRows() {
    UUID agricium = UUID.randomUUID();
    when(repository.findSaleRows(List.of(agricium)))
        .thenReturn(
            List.of(
                row(agricium, "Charlie", "540"),
                row(agricium, "Bravo", "540"),
                row(agricium, "alpha", "540")));

    assertThat(service.quotes(List.of(agricium)))
        .containsEntry(
            agricium,
            new MaterialSaleQuote(
                price("540", "alpha"), price("540", "alpha"), new BigDecimal("540.00"), 3));
  }

  private static MaterialSaleRow row(UUID material, String terminal, String price) {
    return new MaterialSaleRow(material, terminal, new BigDecimal(price), null);
  }

  private static MaterialSaleRow row(
      UUID material, String terminal, String lastReported, String average) {
    return new MaterialSaleRow(
        material, terminal, new BigDecimal(lastReported), new BigDecimal(average));
  }

  private static TerminalSalePrice price(String price, String terminal) {
    return new TerminalSalePrice(new BigDecimal(price), terminal);
  }
}

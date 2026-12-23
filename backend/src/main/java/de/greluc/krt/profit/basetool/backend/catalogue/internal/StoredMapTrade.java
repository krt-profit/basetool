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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCommodityOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeTerminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapTradeRepository.OfferRow;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads what the commodity terminals of a place trade from the stored UEX prices. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapTrade implements MapTradeReader {

  private final MapTradeRepository trade;
  private final TradePriceLimits limits;
  private final Clock clock;

  @NotNull
  @Unmodifiable
  @Override
  public List<MapTradeTerminal> tradeAt(@NotNull MapObjectFacts place) {
    List<UUID> ids =
        place.terminals().stream()
            .filter(terminal -> terminal.kind() == MapTerminalKind.COMMODITY)
            .map(MapTerminalFacts::id)
            .toList();
    if (ids.isEmpty()) {
      return List.of();
    }
    Instant now = clock.instant();
    Map<UUID, List<MapCommodityOffer>> offers =
        trade.findOffers(ids).stream()
            .collect(
                Collectors.groupingBy(
                    OfferRow::getTerminalId,
                    Collectors.mapping(row -> offerOf(row, now), Collectors.toList())));
    return trade.findTerminals(ids).stream()
        .map(terminal -> terminalOf(terminal, offers.getOrDefault(terminal.getId(), List.of())))
        .toList();
  }

  @NotNull
  private static MapTradeTerminal terminalOf(
      @NotNull Terminal terminal, @NotNull List<MapCommodityOffer> offers) {
    return new MapTradeTerminal(
        terminal.getId(),
        terminal.getName(),
        Boolean.TRUE.equals(terminal.getIsAutoLoad()),
        Boolean.TRUE.equals(terminal.getHasLoadingDock()),
        Boolean.TRUE.equals(terminal.getHasFreightElevator()),
        terminal.getMaxContainerSize(),
        offers);
  }

  @NotNull
  private MapCommodityOffer offerOf(@NotNull OfferRow row, @NotNull Instant now) {
    BigDecimal buyPrice = positive(row.getPriceBuy());
    BigDecimal sellPrice = positive(row.getPriceSell());
    return new MapCommodityOffer(
        row.getMaterialId(),
        row.getName(),
        row.getNameDe(),
        buyPrice,
        buyPrice == null ? null : positive(row.getScuBuy()),
        sellPrice,
        sellPrice == null ? null : positive(row.getScuSell()),
        row.getReportedAt(),
        limits.ageOf(row.getReportedAt(), now));
  }

  /**
   * Reads UEX's zero as no statement.
   *
   * @param value the price or amount, or {@code null}
   * @return the value, or {@code null} unless it is above zero
   */
  @Nullable
  private static <N extends Number> N positive(@Nullable N value) {
    return value != null && value.doubleValue() > 0 ? value : null;
  }
}

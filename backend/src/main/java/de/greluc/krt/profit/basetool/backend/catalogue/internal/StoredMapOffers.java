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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ExpectedPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapGoodOffers;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOfferReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapOfferRepository.CommodityPriceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapOfferRepository.GoodRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds who trades a good from the stored UEX prices and the shops' item lists. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredMapOffers implements MapOfferReader {

  private final MapOfferRepository offers;
  private final MapPlaceContentsReader contents;

  @NotNull
  @Override
  public Optional<MapGoodOffers> commodity(@NotNull UUID materialId, @NotNull MapTradeSide side) {
    return offers
        .findCommodity(materialId)
        .map(commodity -> {
          Map<UUID, Report> reports = new HashMap<>();
          for (CommodityPriceRow row : offers.findCommodityPrices(materialId)) {
            Report report =
                switch (side) {
                  case BUY ->
                      Report.of(row.getPriceBuy(), row.getPriceBuyAvg(), row.getReportedAt());
                  case SELL ->
                      Report.of(row.getPriceSell(), row.getPriceSellAvg(), row.getReportedAt());
                };
            if (report != null) {
              reports.put(row.getTerminalId(), report);
            }
          }
          MapPlaceContents there = contents.among(reports.keySet(), List.of());
          return offersOf(
              commodity, atTerminals(there, MapTerminalKind.COMMODITY, reports).toList());
        });
  }

  @NotNull
  @Override
  public Optional<MapGoodOffers> item(@NotNull UUID itemId) {
    return offers
        .findItem(itemId)
        .map(item -> {
          Map<UUID, Report> reports =
              offers.findItemPrices(itemId).stream()
                  .collect(
                      Collectors.toMap(
                          MapOfferRepository.ItemPriceRow::getTerminalId,
                          row -> {
                            BigDecimal last = BigDecimal.valueOf(row.getPriceBuy());
                            return new Report(last, last, timeOf(row.getReportedAt()));
                          }));
          MapPlaceContents there = contents.among(reports.keySet(), offers.findShopsWith(itemId));
          return offersOf(
              item,
              Stream.concat(atTerminals(there, MapTerminalKind.ITEM, reports), atShops(there))
                  .toList());
        });
  }

  /**
   * Puts a good's offers together, without those at places that left the game.
   *
   * @param good the good
   * @param found the offers
   * @return the good with its offers
   */
  @NotNull
  private MapGoodOffers offersOf(@NotNull GoodRow good, @NotNull List<MapOffer> found) {
    Set<UUID> places = found.stream().map(MapOffer::placeId).collect(Collectors.toSet());
    Set<UUID> inGame = places.isEmpty() ? Set.of() : new HashSet<>(offers.findInGame(places));
    return new MapGoodOffers(
        good.getName(),
        good.getNameDe(),
        found.stream().filter(offer -> inGame.contains(offer.placeId())).toList());
  }

  @NotNull
  private static Stream<MapOffer> atTerminals(
      @NotNull MapPlaceContents there,
      @NotNull MapTerminalKind kind,
      @NotNull Map<UUID, Report> reports) {
    return there.terminals().entrySet().stream()
        .flatMap(place ->
            place.getValue().stream()
                .filter(terminal -> terminal.kind() == kind)
                .flatMap(terminal -> Optional.ofNullable(reports.get(terminal.id())).stream())
                .map(report ->
                    new MapOffer(
                        place.getKey(),
                        kind,
                        report.price(),
                        report.lastPrice(),
                        report.reportedAt())));
  }

  @NotNull
  private static Stream<MapOffer> atShops(@NotNull MapPlaceContents there) {
    return there.shops().entrySet().stream()
        .flatMap(place -> {
          Map<UUID, MapTerminalKind> kinds =
              there.terminals().getOrDefault(place.getKey(), List.of()).stream()
                  .collect(Collectors.toMap(MapTerminalFacts::id, MapTerminalFacts::kind));
          return place.getValue().stream()
              .map(shop ->
                  new MapOffer(
                      place.getKey(),
                      shop.terminalId() == null ? null : kinds.get(shop.terminalId()),
                      null,
                      null,
                      null));
        });
  }

  @Nullable
  private static Instant timeOf(@Nullable Long seconds) {
    return seconds == null ? null : Instant.ofEpochSecond(seconds);
  }

  /**
   * What a terminal reported.
   *
   * @param price the price that counts, above zero
   * @param lastPrice the last reported price, above zero
   * @param reportedAt the time, or {@code null}
   */
  private record Report(
      @NotNull BigDecimal price, @NotNull BigDecimal lastPrice, @Nullable Instant reportedAt) {

    /**
     * What a terminal reported for one side of a commodity, counting with its expected price.
     *
     * @param last the last reported price
     * @param average UEX's average price
     * @param reportedAt when it was reported
     * @return the report, or {@code null} when the terminal does not trade the side
     */
    @Nullable
    private static Report of(
        @Nullable BigDecimal last, @Nullable BigDecimal average, @Nullable Instant reportedAt) {
      BigDecimal expected = ExpectedPrice.of(last, average);
      return last == null || expected == null ? null : new Report(expected, last, reportedAt);
    }
  }
}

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
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the best per-material buy/sell margin for a chosen ship, optionally limited to star
 * systems and to one commodity category, from the lowest auto-load buy and highest auto-load sell
 * price, naming the terminal of each. Every terminal enters with its {@link ExpectedPrice}. "Hull
 * C"-class ships only get terminals with a loading dock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfitCalculationService {

  /** Separator between the parts of a location label. */
  private static final String LOCATION_SEPARATOR = " · ";

  /** Breaks a price tie between terminals by terminal name, case-insensitively, nameless last. */
  private static final Comparator<Offer> BY_TERMINAL_NAME =
      Comparator.comparing(
          (Offer offer) -> offer.terminal().getName(),
          Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

  private final MaterialPriceRepository materialPriceRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final TradingCategoryService tradingCategoryService;

  /**
   * Calculates the profit table for one ship across the chosen star systems. Materials without both
   * a positive buy and sell price are dropped. Only a ship type the pickers offer is calculated, so
   * a concept ship is refused (REQ-P4K-080).
   *
   * @param shipId chosen ship type's id; supplies the SCU capacity
   * @param starSystemNames optional star-system filter; null/empty means "all auto-load terminals"
   * @param categoryId the commodity category to keep with its subgroups, or {@code null} for all
   * @return profit rows, one per material with both buy and sell sides; alphabetically sorted
   * @throws IllegalArgumentException when {@code shipId} does not resolve to a ship type
   * @throws de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException when
   *     the ship type is hidden, retired, unknown to the game files or a concept ship
   */
  @NotNull
  public List<ProfitCalculationDto> calculateProfit(
      UUID shipId, List<String> starSystemNames, @Nullable UUID categoryId) {
    log.debug("Calculating profit for shipId: {} and starSystems: {}", shipId, starSystemNames);

    ShipType ship =
        OfferedShipTypes.requireOffered(
            shipTypeRepository
                .findById(shipId)
                .orElseThrow(() -> new IllegalArgumentException("ShipType not found: " + shipId)));

    BigDecimal shipScu = ship.cargoCapacityScu();
    boolean isHullC =
        ship.getName() != null && ship.getName().toLowerCase(Locale.ROOT).contains("hull c");

    log.debug("Ship: {}, SCU: {}, isHullC: {}", ship.getName(), shipScu, isHullC);

    List<MaterialPrice> prices;
    if (starSystemNames == null || starSystemNames.isEmpty()) {
      prices = materialPriceRepository.findAllAutoLoadPrices();
    } else {
      prices = materialPriceRepository.findAllAutoLoadPricesInSystems(starSystemNames);
    }

    log.debug("Found {} potential prices before Hull C filtering", prices.size());

    if (isHullC) {
      prices =
          prices.stream()
              .filter(p ->
                  p.getTerminal().getHasLoadingDock() != null
                      && p.getTerminal().getHasLoadingDock())
              .toList();
      log.debug("Hull C filtering reduced prices to {}", prices.size());
    }

    if (categoryId != null) {
      Set<UUID> categoryIds = tradingCategoryService.withSubgroups(categoryId);
      prices = prices.stream().filter(p -> isIn(p.getMaterial(), categoryIds)).toList();
    }

    Map<Material, List<MaterialPrice>> pricesByMaterial =
        prices.stream().collect(Collectors.groupingBy(MaterialPrice::getMaterial));

    List<ProfitCalculationDto> results = new ArrayList<>();

    for (Map.Entry<Material, List<MaterialPrice>> entry : pricesByMaterial.entrySet()) {
      Material material = entry.getKey();
      List<MaterialPrice> materialPrices = entry.getValue();

      Offer bestBuy =
          best(
              materialPrices,
              p -> ExpectedPrice.of(p.getPriceBuy(), p.getPriceBuyAvg()),
              Comparator.naturalOrder());
      Offer bestSell =
          best(
              materialPrices,
              p -> ExpectedPrice.of(p.getPriceSell(), p.getPriceSellAvg()),
              Comparator.reverseOrder());

      if (bestBuy != null && bestSell != null) {
        BigDecimal minBuy = bestBuy.price();
        BigDecimal maxSell = bestSell.price();
        BigDecimal profitPerScu = maxSell.subtract(minBuy);
        BigDecimal marginPercent =
            minBuy.compareTo(BigDecimal.ZERO) > 0
                ? profitPerScu
                    .multiply(BigDecimal.valueOf(100))
                    .divide(minBuy, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        MaterialCategory category = material.getCategory();
        results.add(
            new ProfitCalculationDto(
                material.getId(),
                material.getName(),
                minBuy,
                maxSell,
                profitPerScu,
                marginPercent,
                fullLoad(minBuy, shipScu),
                fullLoad(profitPerScu, shipScu),
                bestBuy.terminal().getName(),
                location(bestBuy.terminal()),
                bestSell.terminal().getName(),
                location(bestSell.terminal()),
                material.getNameDe(),
                category == null ? null : category.getId(),
                category == null ? null : category.getName()));
      }
    }

    results.sort(Comparator.comparing(ProfitCalculationDto::materialName));
    log.debug("Calculation finished, returned {} results", results.size());
    return results;
  }

  /**
   * Whether a material belongs to one of some categories.
   *
   * @param material the material
   * @param categoryIds the categories
   * @return {@code true} when its category is one of them
   */
  private static boolean isIn(@NotNull Material material, @NotNull Set<UUID> categoryIds) {
    MaterialCategory category = material.getCategory();
    return category != null && categoryIds.contains(category.getId());
  }

  /**
   * Multiplies an amount per SCU by the ship's capacity, at the amount's scale.
   *
   * @param perScu the amount per SCU
   * @param shipScu the capacity in SCU, or {@code null} when it is unknown
   * @return the amount of a full load, or {@code null} for an unknown capacity
   */
  @Nullable
  private static BigDecimal fullLoad(@NotNull BigDecimal perScu, @Nullable BigDecimal shipScu) {
    return shipScu == null
        ? null
        : perScu.multiply(shipScu).setScale(perScu.scale(), RoundingMode.HALF_UP);
  }

  /**
   * The best terminal of one side of a material, the first by name on a tie.
   *
   * @param prices the material's price rows
   * @param expected reads the side's expected price, {@code null} when it is not traded there
   * @param order puts the better price first
   * @return the best offer, or {@code null} when no terminal trades the side
   */
  @Nullable
  private static Offer best(
      @NotNull List<MaterialPrice> prices,
      @NotNull Function<MaterialPrice, @Nullable BigDecimal> expected,
      @NotNull Comparator<BigDecimal> order) {
    return prices.stream()
        .<Offer>mapMulti((row, offers) -> {
          BigDecimal price = expected.apply(row);
          if (price != null) {
            offers.accept(new Offer(row.getTerminal(), price));
          }
        })
        .min(Comparator.comparing(Offer::price, order).thenComparing(BY_TERMINAL_NAME))
        .orElse(null);
  }

  /**
   * One side of a material at a terminal that trades it.
   *
   * @param terminal the terminal
   * @param price the expected price per SCU
   */
  private record Offer(Terminal terminal, BigDecimal price) {}

  /**
   * The location label of a terminal: its planet, or its star system when it has none, then its
   * city, station or outpost when that differs.
   *
   * @param terminal the terminal
   * @return the label, or {@code null} when the terminal names no place
   */
  @Nullable
  private static String location(@NotNull Terminal terminal) {
    String region = firstPresent(terminal.getPlanetName(), terminal.getStarSystemName(), null);
    String place =
        firstPresent(
            terminal.getCityName(), terminal.getSpaceStationName(), terminal.getOutpostName());
    if (region == null) {
      return place;
    }
    return place == null || place.equalsIgnoreCase(region)
        ? region
        : region + LOCATION_SEPARATOR + place;
  }

  /**
   * The first non-blank of up to three values.
   *
   * @param first the preferred value
   * @param second the first fallback
   * @param third the second fallback
   * @return the first non-blank value, or {@code null}
   */
  @Nullable
  private static String firstPresent(
      @Nullable String first, @Nullable String second, @Nullable String third) {
    for (String value : new String[] {first, second, third}) {
      if (value != null && !value.isBlank()) {
        return value;
      }
    }
    return null;
  }
}

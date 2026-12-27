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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a market from two locally stored UEX answers, {@code terminals.json} and {@code
 * commodities_prices_all.json}. UEX states no positions, so the flight times are seeded by orbit.
 */
final class UexMarketFiles {

  private static final double HUNDREDTHS = 100;
  private static final int NO_STOCK_GRADE = 1;
  private static final int NO_DEMAND_GRADE = 7;

  private final Path folder;
  private final JsonMapper json = JsonMapper.builder().build();
  private final Map<UUID, RouteTerminal> terminals = new HashMap<>();
  private final Map<UUID, RouteCommodity> commodities = new HashMap<>();
  private final Map<UUID, double[]> positions = new HashMap<>();
  private final List<RouteOffer> offers = new ArrayList<>();

  UexMarketFiles(Path folder) {
    this.folder = folder;
  }

  /** Reads both files. */
  RouteInstances.Market read() {
    rows("terminals.json").filter(row -> flag(row, "is_available_live")).forEach(this::terminal);
    rows("commodities_prices_all.json").forEach(this::prices);
    return new RouteInstances.Market(
        new RouteSnapshot(
            Set.of(),
            terminals,
            Set.of(),
            commodities,
            RouteInstances.LOADING,
            offers,
            RouteRatings.NONE),
        (from, to) -> RouteInstances.flight(positions.get(from), positions.get(to)));
  }

  private Stream<JsonNode> rows(String file) {
    return json.readTree(folder.resolve(file)).path("data").valueStream();
  }

  private void terminal(JsonNode row) {
    if (!"commodity".equals(row.path("type").asString())) {
      return;
    }
    Set<LoadingMode> modes = EnumSet.noneOf(LoadingMode.class);
    if (flag(row, "is_auto_load")) {
      modes.add(LoadingMode.AUTO_LOAD);
    }
    if (flag(row, "has_freight_elevator")) {
      modes.add(LoadingMode.FREIGHT_ELEVATOR);
    }
    if (flag(row, "has_loading_dock")) {
      modes.add(LoadingMode.LOADING_DOCK);
    }
    UUID id = id(row, "id");
    UUID orbit = id(row, "id_orbit");
    terminals.put(
        id,
        new RouteTerminal(
            id,
            null,
            orbit,
            LocationKind.OTHER,
            modes,
            amount(row, "max_container_size"),
            true,
            true,
            true));
    positions.put(id, RouteInstances.positionOf(orbit.getLeastSignificantBits()));
  }

  private void prices(JsonNode row) {
    UUID terminal = id(row, "id_terminal");
    if (!terminals.containsKey(terminal)) {
      return;
    }
    UUID commodity = id(row, "id_commodity");
    commodities.putIfAbsent(commodity, new RouteCommodity(commodity, Set.of(), false, Set.of()));
    Integer stock = amount(row, "scu_buy");
    if (stock != null && row.path("status_buy").asInt() != NO_STOCK_GRADE) {
      offer(row, terminal, commodity, TradeSide.PURCHASE, "price_buy", stock);
    }
    if (row.path("status_sell").asInt() != NO_DEMAND_GRADE) {
      Integer demand = amount(row, "scu_sell");
      offer(
          row,
          terminal,
          commodity,
          TradeSide.SALE,
          "price_sell",
          demand == null ? amount(row, "scu_sell_stock") : demand);
    }
  }

  private void offer(
      JsonNode row,
      UUID terminal,
      UUID commodity,
      TradeSide side,
      String priceField,
      @Nullable Integer scu) {
    long price = Math.round(row.path(priceField).asDouble() * HUNDREDTHS);
    if (price > 0) {
      Instant reported = Instant.ofEpochSecond(row.path("date_modified").asLong());
      offers.add(
          new RouteOffer(
              terminal, commodity, side, price, scu, TradePriceAge.FRESH, true, reported));
    }
  }

  @Nullable
  private static Integer amount(JsonNode row, String field) {
    int amount = (int) row.path(field).asDouble();
    return amount > 0 ? amount : null;
  }

  private static boolean flag(JsonNode row, String field) {
    return row.path(field).asInt() == 1;
  }

  private static UUID id(JsonNode row, String field) {
    return new UUID(0, row.path(field).asLong());
  }
}

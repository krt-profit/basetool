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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Four committed terminals of one star system that trade two commodities. Ore is sold at A and
 * bought at B, C and D; gas is sold at A and B and bought at C and D.
 */
final class ExchangeTradeMarket {

  private static final long SCU = 5_000;

  private final ApplicationContext context;
  private final JdbcTemplate jdbc;
  private final CommittedRows committed;
  private final String system = "Trade exchange system " + UUID.randomUUID();
  final String stationName = "Trade exchange station " + UUID.randomUUID();

  final UUID a;
  final UUID b;
  final UUID c;
  final UUID d;
  final UUID ore;
  final UUID gas;

  /** The starmap object of the station terminal A stands at. */
  final UUID station;

  ExchangeTradeMarket(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    this.context = context;
    this.committed = committed;
    jdbc = context.getBean(JdbcTemplate.class);
    jdbc.update(
        "INSERT INTO star_system (id, version, name, is_available_live) VALUES (?, 0, ?, true)",
        committed.starSystem(UUID.randomUUID()),
        system);
    station = station();
    a = terminal();
    b = terminal();
    c = terminal();
    d = terminal();
    ore = commodity();
    gas = commodity();
    jdbc.update("UPDATE terminal SET space_station_name = ? WHERE id = ?", stationName, a);
    price(a, ore, "100", null);
    price(b, ore, null, "150");
    price(c, ore, null, "170");
    price(d, ore, null, "160");
    price(a, gas, "50", null);
    price(b, gas, "50", null);
    price(c, gas, null, "80");
    price(d, gas, null, "70");
    publish();
  }

  /** Lets the route tool read the catalogue again. */
  void publish() {
    context.publishEvent(new TradeCatalogueChangedEvent());
  }

  @NotNull
  private UUID station() {
    UUID object = committed.place(TestPlaces.visibleNode(jdbc));
    jdbc.update(
        "INSERT INTO space_station (id, version, name, star_system_name, starmap_object_id)"
            + " VALUES (?, 0, ?, ?, ?)",
        committed.spaceStation(UUID.randomUUID()),
        stationName,
        system,
        object);
    return object;
  }

  @NotNull
  private UUID terminal() {
    UUID id = committed.terminal(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO terminal (id, name, type, star_system_name, is_available_live, is_visible,"
            + " is_auto_load, has_freight_elevator, max_container_size)"
            + " VALUES (?, ?, 'commodity', ?, true, true, true, true, 32)",
        id,
        "Trade exchange terminal " + id,
        system);
    return id;
  }

  @NotNull
  private UUID commodity() {
    UUID id = committed.material(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,"
            + " is_job_order, is_visible, source_systems)"
            + " VALUES (?, ?, 'REFINED', 'SCU', false, false, true, 'UEX_ONLY')",
        id,
        "Trade exchange commodity " + id);
    return id;
  }

  private void price(
      @NotNull UUID terminal,
      @NotNull UUID commodity,
      @Nullable String buy,
      @Nullable String sell) {
    jdbc.update(
        "INSERT INTO material_price (id, version, material_id, terminal_id, price_buy, scu_buy,"
            + " price_sell, scu_sell, date_modified) VALUES (?, 0, ?, ?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        commodity,
        terminal,
        buy == null ? null : new BigDecimal(buy),
        buy == null ? null : SCU,
        sell == null ? null : new BigDecimal(sell),
        sell == null ? null : SCU,
        Timestamp.from(Instant.now()));
  }
}

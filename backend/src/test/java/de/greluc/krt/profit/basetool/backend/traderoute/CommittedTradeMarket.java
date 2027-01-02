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

package de.greluc.krt.profit.basetool.backend.traderoute;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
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
public final class CommittedTradeMarket {

  private static final long SCU = 5_000;

  private final ApplicationContext context;
  private final JdbcTemplate jdbc;
  private final CommittedRows committed;
  private final String system = "Trade exchange system " + UUID.randomUUID();
  private final UUID systemId;
  public final String stationName = "Trade exchange station " + UUID.randomUUID();

  public final UUID a;
  public final UUID b;
  public final UUID c;
  public final UUID d;
  public final UUID ore;
  public final UUID gas;

  /** The starmap object of the station terminal A stands at. */
  public final UUID station;

  /**
   * Commits the rows and lets the route tool read them.
   *
   * @param context the application under test
   * @param committed removes the rows after the test
   */
  public CommittedTradeMarket(
      @NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    this.context = context;
    this.committed = committed;
    jdbc = context.getBean(JdbcTemplate.class);
    systemId = committed.starSystem(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO star_system (id, version, name, is_available_live) VALUES (?, 0, ?, true)",
        systemId,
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
    context.publishEvent(new TravelDataChangedEvent());
  }

  /**
   * Commits a ship type that can fly a route.
   *
   * @param context the application under test
   * @param committed removes the row after the test
   * @param scu its cargo hold
   * @return its id
   */
  @NotNull
  public static UUID hauler(
      @NotNull ApplicationContext context, @NotNull CommittedRows committed, int scu) {
    ShipType type = new ShipType();
    type.setP4kUuid(UUID.randomUUID());
    type.setName("Trade exchange hauler " + UUID.randomUUID());
    makeHauler(type);
    type.setScu(BigDecimal.valueOf(scu));
    UUID id =
        committed.shipType(context.getBean(ShipTypeRepository.class).saveAndFlush(type).getId());
    context.publishEvent(new TradeCatalogueChangedEvent());
    return id;
  }

  /**
   * Gives a ship type a hold of 100 SCU and a quantum drive.
   *
   * @param type the ship type
   */
  public static void makeHauler(@NotNull ShipType type) {
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(BigDecimal.valueOf(100));
    type.setIsQuantumCapable(true);
  }

  /**
   * Changes what a terminal pays for a commodity.
   *
   * @param terminal the terminal
   * @param commodity the commodity
   * @param price aUEC per SCU
   */
  public void sellAt(@NotNull UUID terminal, @NotNull UUID commodity, @NotNull String price) {
    report("sell", terminal, commodity, price);
  }

  /**
   * Changes what a terminal asks for a commodity.
   *
   * @param terminal the terminal
   * @param commodity the commodity
   * @param price aUEC per SCU
   */
  public void buyAt(@NotNull UUID terminal, @NotNull UUID commodity, @NotNull String price) {
    report("buy", terminal, commodity, price);
  }

  private void report(
      @NotNull String side,
      @NotNull UUID terminal,
      @NotNull UUID commodity,
      @NotNull String price) {
    jdbc.update(
        "UPDATE material_price SET price_%1$s = ?, scu_%1$s = ?, date_modified = ?".formatted(side)
            + " WHERE terminal_id = ? AND material_id = ?",
        new BigDecimal(price),
        SCU,
        Timestamp.from(Instant.now()),
        terminal,
        commodity);
    publish();
  }

  /**
   * Keeps price reports of the last hours for both sides of a commodity at a terminal.
   *
   * @param jdbc where the price row is stored
   * @param terminal the terminal
   * @param commodity the commodity
   * @param prices the reported prices in aUEC per SCU, the newest first
   */
  public static void reported(
      @NotNull JdbcTemplate jdbc,
      @NotNull UUID terminal,
      @NotNull UUID commodity,
      @NotNull String... prices) {
    for (int hoursAgo = 0; hoursAgo < prices.length; hoursAgo++) {
      BigDecimal price = new BigDecimal(prices[hoursAgo]);
      jdbc.update(
          "INSERT INTO trade_price_report (material_price_id, reported_at, price_buy, price_sell)"
              + " SELECT id, now() - make_interval(hours => ?), ?, ? FROM material_price"
              + " WHERE terminal_id = ? AND material_id = ?",
          hoursAgo,
          price,
          price,
          terminal,
          commodity);
    }
  }

  /**
   * Puts two terminals into orbits of their own, so that a flight between them has a duration.
   *
   * @param from one terminal
   * @param to the other terminal
   * @param gigametres how far the orbits are apart
   */
  public void apart(@NotNull UUID from, @NotNull UUID to, int gigametres) {
    UUID origin = orbitOf(from);
    UUID destination = orbitOf(to);
    distance(origin, destination, gigametres);
    distance(destination, origin, gigametres);
    context.publishEvent(new TravelDataChangedEvent());
  }

  /** Lets the route tool read the catalogue again. */
  public void publish() {
    context.publishEvent(new TradeCatalogueChangedEvent());
  }

  @NotNull
  private UUID orbitOf(@NotNull UUID terminal) {
    UUID orbit = committed.orbit(UUID.randomUUID());
    String name = "Trade exchange orbit " + orbit;
    jdbc.update(
        "INSERT INTO orbit (id, version, name, star_system_name, is_available_live)"
            + " VALUES (?, 0, ?, ?, true)",
        orbit,
        name,
        system);
    jdbc.update("UPDATE terminal SET orbit_name = ? WHERE id = ?", name, terminal);
    return orbit;
  }

  private void distance(@NotNull UUID origin, @NotNull UUID destination, int gigametres) {
    jdbc.update(
        "INSERT INTO orbit_distance (id, version, origin_star_system_id, origin_orbit_id,"
            + " destination_star_system_id, destination_orbit_id, distance_gm)"
            + " VALUES (?, 0, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        systemId,
        origin,
        systemId,
        destination,
        gigametres);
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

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

package de.greluc.krt.profit.basetool.testsupport.exchange;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The identifiers the ingest gateway and the backend share on the anonymous public catalogue route
 * (REQ-CATX-016), asserted by each side's parity test like {@link ExchangeSeam}.
 */
public final class PublicCatalogSeam {

  /** The path prefix of the anonymous public catalogue route on the ingest gateway. */
  public static final String PUBLIC_GATEWAY_PREFIX = "/catalog/v1/public";

  /** The path prefix of the backend surface the gateway relays the public catalogue to. */
  public static final String PUBLIC_RELAY_PREFIX =
      ExchangeSeam.RELAY_PREFIX + "/public/catalog/domains";

  /**
   * The twenty-two operations of the public catalogue route (REQ-CATX-016): the gateway relays each
   * in its own name, with no member, client or capability, and checks the answer against its public
   * schema.
   */
  public static final @Unmodifiable List<PublicOperation> PUBLIC_OPERATIONS =
      List.of(
          new PublicOperation("/manufacturers", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/manufacturers/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/manufacturersPublicPage"),
          new PublicOperation("/items", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/items/v/{version}/{page}", "catalog-page.schema.json#/$defs/itemsPublicPage"),
          new PublicOperation("/blueprints", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/blueprints/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/blueprintsPublicPage"),
          new PublicOperation("/commodities", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/commodities/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/commoditiesPublicPage"),
          new PublicOperation("/blueprint-pools", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/blueprint-pools/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/blueprintPoolsPublicPage"),
          new PublicOperation("/contracts", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/contracts/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/contractsPublicPage"),
          new PublicOperation("/contract-scenarios", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/contract-scenarios/v/{version}/{page}",
              "catalog-page.schema.json#/$defs/contractScenariosPublicPage"),
          new PublicOperation("/factions", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/factions/v/{version}/{page}", "catalog-page.schema.json#/$defs/factionsPublicPage"),
          new PublicOperation("/ships", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/ships/v/{version}/{page}", "catalog-page.schema.json#/$defs/shipsPublicPage"),
          new PublicOperation("/loadouts", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/loadouts/v/{version}/{page}", "catalog-page.schema.json#/$defs/loadoutsPublicPage"),
          new PublicOperation("/starmap", "catalog-entry.schema.json#/$defs/public"),
          new PublicOperation(
              "/starmap/v/{version}/{page}", "catalog-page.schema.json#/$defs/starmapPublicPage"));

  private PublicCatalogSeam() {}

  /**
   * One {@code GET} operation of the public catalogue route, the same path below either prefix.
   *
   * @param path the path below {@link #PUBLIC_GATEWAY_PREFIX} and {@link #PUBLIC_RELAY_PREFIX}
   * @param responseSchema the public schema the gateway checks the backend's answer against
   */
  public record PublicOperation(@NotNull String path, @NotNull String responseSchema) {

    /**
     * Renders the backend side as {@code GET /api/v1/exchange/public/catalog/domains/items}.
     *
     * @return the method and the full backend path
     */
    public @NotNull String relayed() {
      return "GET " + PUBLIC_RELAY_PREFIX + path;
    }

    /**
     * Renders the gateway side as {@code GET /catalog/v1/public/items}.
     *
     * @return the method and the full gateway path
     */
    public @NotNull String gateway() {
      return "GET " + PUBLIC_GATEWAY_PREFIX + path;
    }
  }
}

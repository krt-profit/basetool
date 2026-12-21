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

package de.greluc.krt.profit.basetool.ingest.contract;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * The anonymous public catalogue routes (REQ-CATX-016): a domain's entry point and its pages, read
 * with {@code GET} or {@code HEAD}. Deny by default: any other path or method below {@link
 * #SURFACE} is {@code 404 NOT_FOUND}.
 */
public final class PublicCatalogRoutes {

  /** Every path of the public surface, the scope of its own filter chain. */
  public static final String SURFACE = "/catalog/**";

  /** The gateway path every public catalogue route lies below. */
  public static final String GATEWAY = "/catalog/v1/public";

  /** The manufacturers domain's public entry point (REQ-CATX-011). */
  public static final String MANUFACTURERS = GATEWAY + "/manufacturers";

  /** The items domain's public entry point (REQ-CATX-013). */
  public static final String ITEMS = GATEWAY + "/items";

  /** The blueprints domain's public entry point (REQ-CATX-018). */
  public static final String BLUEPRINTS = GATEWAY + "/blueprints";

  /** The commodities domain's public entry point (REQ-CATX-019). */
  public static final String COMMODITIES = GATEWAY + "/commodities";

  /** The blueprint pools domain's public entry point (REQ-CATX-020). */
  public static final String BLUEPRINT_POOLS = GATEWAY + "/blueprint-pools";

  /** The contracts domain's public entry point (REQ-CATX-021). */
  public static final String CONTRACTS = GATEWAY + "/contracts";

  /** The contract scenarios domain's public entry point (REQ-CATX-022). */
  public static final String CONTRACT_SCENARIOS = GATEWAY + "/contract-scenarios";

  /** The factions domain's public entry point (REQ-CATX-023). */
  public static final String FACTIONS = GATEWAY + "/factions";

  /** The ships domain's public entry point (REQ-CATX-024). */
  public static final String SHIPS = GATEWAY + "/ships";

  /** The loadouts domain's public entry point (REQ-CATX-025). */
  public static final String LOADOUTS = GATEWAY + "/loadouts";

  /** The starmap domain's public entry point (REQ-CATX-026); shops have none (REQ-CATX-027). */
  public static final String STARMAP = GATEWAY + "/starmap";

  /** One snapshot page below a domain's public entry point (REQ-CATX-005). */
  public static final String PAGE = "/v/{version}/{page}";

  /** The twenty-two public routes, as their mappings spell them. */
  public static final @Unmodifiable List<String> ROUTES =
      List.of(
          MANUFACTURERS,
          MANUFACTURERS + PAGE,
          ITEMS,
          ITEMS + PAGE,
          BLUEPRINTS,
          BLUEPRINTS + PAGE,
          COMMODITIES,
          COMMODITIES + PAGE,
          BLUEPRINT_POOLS,
          BLUEPRINT_POOLS + PAGE,
          CONTRACTS,
          CONTRACTS + PAGE,
          CONTRACT_SCENARIOS,
          CONTRACT_SCENARIOS + PAGE,
          FACTIONS,
          FACTIONS + PAGE,
          SHIPS,
          SHIPS + PAGE,
          LOADOUTS,
          LOADOUTS + PAGE,
          STARMAP,
          STARMAP + PAGE);

  /** The methods a public route answers. */
  public static final @Unmodifiable List<String> METHODS = List.of("GET", "HEAD");

  /** The parsed {@link #ROUTES}. */
  private static final @Unmodifiable List<PathPattern> PATTERNS =
      ROUTES.stream().map(PathPatternParser.defaultInstance::parse).toList();

  private PublicCatalogRoutes() {}

  /**
   * Tells whether a request names a public route with a method it answers.
   *
   * @param method the request method
   * @param path the request path without the context path
   * @return {@code true} for {@code GET} or {@code HEAD} on one of the {@link #ROUTES}
   */
  public static boolean serves(@NotNull String method, @NotNull String path) {
    PathContainer container = PathContainer.parsePath(path);
    return METHODS.contains(method)
        && PATTERNS.stream().anyMatch(pattern -> pattern.matches(container));
  }
}

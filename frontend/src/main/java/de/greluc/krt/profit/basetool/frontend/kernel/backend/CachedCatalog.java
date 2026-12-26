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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Compile-time allowlist of the backend GET requests {@link BackendApiClient#getCached} may cache,
 * each pinning its request URI, its {@link CacheDomain} and its {@link Fetch} mode; the cache key
 * is the constant and the generation of its domain ({@link CatalogueGenerations}).
 *
 * <p>Every catalogue here is global, never varying by caller, role, active org unit or guest
 * redaction, so a per-principal URI cannot be cached (REQ-DATA-007). A {@link Fetch#PAGE_WALK}
 * constant is walked page by page and cached complete (REQ-ADMIN-003); a {@link Fetch#SINGLE}
 * constant is a non-paged endpoint or a deliberate single-page probe.
 */
@Getter
@RequiredArgsConstructor
public enum CachedCatalog {
  /** The squadron catalogue (sorted) — admin switcher + job-order picker. */
  SQUADRONS("/api/v1/squadrons?size=1000&sort=name,asc", CacheDomain.SQUADRON, Fetch.PAGE_WALK),
  /** The squadron catalogue (unsorted variant used by the mission page). */
  SQUADRONS_UNSORTED("/api/v1/squadrons?size=1000", CacheDomain.SQUADRON, Fetch.PAGE_WALK),
  /** The Spezialkommando catalogue — admin switcher (eviction-gated, REQ-DATA-007). */
  SPECIAL_COMMANDS(
      "/api/v1/special-commands?size=1000&sort=name,asc", CacheDomain.SQUADRON, Fetch.PAGE_WALK),
  /** Active Staffel + SK owner picker (public — the anonymous job-order form uses it). */
  ORG_UNITS_ACTIVE("/api/v1/org-units/active", CacheDomain.ORG_UNIT, Fetch.SINGLE),
  /** Active Staffel + SK + Bereich + OL owner picker (authenticated). */
  ORG_UNITS_ACTIVE_ALL_KINDS(
      "/api/v1/org-units/active-all-kinds", CacheDomain.ORG_UNIT, Fetch.SINGLE),
  /** Mission job-type archetype list. */
  JOB_TYPES_MISSION(
      "/api/v1/job-types?archetype=MISSION&size=1000", CacheDomain.JOB_TYPE, Fetch.PAGE_WALK),
  /** Crew job-type archetype list. */
  JOB_TYPES_CREW(
      "/api/v1/job-types?archetype=CREW&size=1000", CacheDomain.JOB_TYPE, Fetch.PAGE_WALK),
  /** Full material catalogue. */
  MATERIALS("/api/v1/materials?size=1000", CacheDomain.MATERIAL, Fetch.PAGE_WALK),
  /** Job-order material subset (non-paged list endpoint). */
  MATERIALS_JOB_ORDER("/api/v1/materials/job-order", CacheDomain.MATERIAL, Fetch.SINGLE),
  /** Material typeahead lookup projection (non-paged list endpoint). */
  MATERIALS_LOOKUP("/api/v1/materials/lookup", CacheDomain.MATERIAL, Fetch.SINGLE),
  /** The full material &times; terminal price matrix (heavy — 100&nbsp;000-row chunks). */
  MATERIALS_MATRIX("/api/v1/materials/matrix?size=100000", CacheDomain.MATERIAL, Fetch.PAGE_WALK),
  /** Full location catalogue. */
  LOCATIONS("/api/v1/locations?size=1000", CacheDomain.LOCATION, Fetch.PAGE_WALK),
  /** Location typeahead lookup projection (non-paged list endpoint). */
  LOCATIONS_LOOKUP("/api/v1/locations/lookup", CacheDomain.LOCATION, Fetch.SINGLE),
  /** Home-location subset (non-paged list endpoint). */
  LOCATIONS_HOME("/api/v1/locations/home-locations", CacheDomain.LOCATION, Fetch.SINGLE),
  /** Refinery-location subset (non-paged list endpoint). */
  LOCATIONS_REFINERIES("/api/v1/locations/refineries", CacheDomain.LOCATION, Fetch.SINGLE),
  /** Ship-type catalogue: the types the mission pickers offer. */
  SHIP_TYPES("/api/v1/ship-types?size=1000", CacheDomain.SHIP_TYPE, Fetch.PAGE_WALK),
  /** Ship-type catalogue (sorted variant used by the profit calculator). */
  SHIP_TYPES_SORTED(
      "/api/v1/ship-types?size=1000&sort=name,asc", CacheDomain.SHIP_TYPE, Fetch.PAGE_WALK),
  /** The ship types a member may hold, concept ships included: the hangar dialogs' picker. */
  SHIP_TYPES_HOLDABLE(
      "/api/v1/ship-types?holdable=true&size=1000", CacheDomain.SHIP_TYPE, Fetch.PAGE_WALK),
  /** Refining-method catalogue. */
  REFINING_METHODS(
      "/api/v1/refining-methods?size=1000", CacheDomain.REFINING_METHOD, Fetch.PAGE_WALK),
  /** Active frequency-type catalogue (sorted by sort index). */
  FREQUENCY_TYPES_ACTIVE(
      "/api/v1/frequency-types?size=1000&active=true&sort=sortIndex,asc",
      CacheDomain.FREQUENCY_TYPE,
      Fetch.PAGE_WALK),
  /** Terminal catalogue (the large price-matrix source). */
  TERMINALS("/api/v1/terminals?size=10000", CacheDomain.TERMINAL, Fetch.PAGE_WALK),
  /** Manufacturer catalogue. */
  MANUFACTURERS("/api/v1/manufacturers?size=1000", CacheDomain.MANUFACTURER, Fetch.PAGE_WALK),
  /**
   * Orderable-item reference catalogue — a deliberate single-row existence probe for the typeahead,
   * so {@code size=1} is the point, not a truncation (exempt from REQ-ADMIN-003).
   */
  ITEM_CATALOG(
      "/api/v1/game-items?orderable=true&size=1&sort=name,asc",
      CacheDomain.ITEM_CATALOG,
      Fetch.SINGLE),
  /** Every star system of the starmap with its map objects, as one entry (REQ-MAP-013). */
  STARMAP("/api/v1/starmap", CacheDomain.STARMAP, Fetch.SINGLE),
  /** The whole quality-tier catalogue, inactive tiers included (REQ-ORDERS-036). */
  QUALITY_TIERS(
      "/api/v1/quality-tiers?includeInactive=true", CacheDomain.QUALITY_TIER, Fetch.SINGLE),
  /** The dashboard widget catalogue: types, options, defaults and choices (REQ-UI-034). */
  DASHBOARD_WIDGETS(
      "/api/v1/navigation/dashboard-widgets", CacheDomain.DASHBOARD_WIDGET, Fetch.SINGLE),
  /** The typed job-order settings: the yellow and the red ageing threshold. */
  SETTINGS_JOB_ORDER("/api/v1/orders/settings", CacheDomain.SETTINGS, Fetch.SINGLE);

  /**
   * How {@link BackendApiClient#getCached} materialises a catalogue before caching it: one plain
   * GET, or a complete page walk merged into a single cached entry (REQ-ADMIN-003).
   */
  public enum Fetch {
    /** One GET of the pinned URI — non-paged endpoints and deliberate single-page probes. */
    SINGLE,
    /**
     * Walk every page of the pinned URI ({@code &page=0..n} appended per request) through {@code
     * CatalogPages.fetchAll} and cache the merged {@code PageResponse}; the URI's {@code size=} is
     * the chunk size. Only valid for endpoints decoded as {@code PageResponse} via the {@code
     * ParameterizedTypeReference} overload of {@code getCached}.
     */
    PAGE_WALK
  }

  /** The exact backend request URI this catalogue caches. */
  private final String uri;

  /** The invalidation domain (named cache) this catalogue lives in. */
  private final CacheDomain domain;

  /** The fetch mode {@link BackendApiClient#getCached} uses to materialise this catalogue. */
  private final Fetch fetch;

  /**
   * Whether this catalogue is assembled by a complete page walk (see {@link Fetch#PAGE_WALK}).
   *
   * @return {@code true} when {@link BackendApiClient#getCached} must walk and merge all backend
   *     pages of this catalogue instead of issuing one bounded GET
   */
  public boolean isPageWalked() {
    return fetch == Fetch.PAGE_WALK;
  }
}

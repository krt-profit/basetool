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

package de.greluc.krt.profit.basetool.ingest.support;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;

/** Public catalogue properties for tests, keyed with a fixed throwaway pseudonym key. */
public final class PublicCatalogTestProperties {

  /** The throwaway pseudonym key, the one {@code application-test.yml} configures. */
  public static final String KEY = "test-only-public-catalogue-pseudonym-key-0123456789";

  private PublicCatalogTestProperties() {}

  /**
   * Returns the default limits with the given switch.
   *
   * @param enabled the switch
   * @return the properties
   */
  public static ExchangePublicCatalogProperties of(boolean enabled) {
    return limits(enabled, 120, 1200, 50);
  }

  /**
   * Returns a switched-on route with the given limits.
   *
   * @param perIpPerMinute the per-network limit
   * @param globalPerMinute the global budget
   * @param transfersPerDay the daily cap
   * @return the properties
   */
  public static ExchangePublicCatalogProperties limits(
      int perIpPerMinute, int globalPerMinute, int transfersPerDay) {
    return limits(true, perIpPerMinute, globalPerMinute, transfersPerDay);
  }

  /**
   * Returns the properties with every value given.
   *
   * @param enabled the switch
   * @param perIpPerMinute the per-network limit
   * @param globalPerMinute the global budget
   * @param transfersPerDay the daily cap
   * @return the properties
   */
  private static ExchangePublicCatalogProperties limits(
      boolean enabled, int perIpPerMinute, int globalPerMinute, int transfersPerDay) {
    return new ExchangePublicCatalogProperties(
        enabled, KEY, perIpPerMinute, globalPerMinute, transfersPerDay);
  }
}

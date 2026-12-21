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

package de.greluc.krt.profit.basetool.ingest.assembly;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeCatalogAccessProperties;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Refuses to start the gateway under the {@code prod} profile without a pseudonym key of at least
 * {@value ExchangeCatalogAccessProperties#MIN_PSEUDONYM_KEY_LENGTH} characters (REQ-CATX-014):
 * without it the catalogue access log's pseudonyms would change on every restart.
 */
@Component
@RequiredArgsConstructor
public class CatalogPseudonymKeyGuard implements InitializingBean {

  /** The environment whose active profiles decide whether the guard applies. */
  private final @NotNull Environment environment;

  /** Holds the configured pseudonym key. */
  private final @NotNull ExchangeCatalogAccessProperties properties;

  /**
   * Checks the configuration once it is bound.
   *
   * @throws IllegalStateException when production runs without a usable pseudonym key
   */
  @Override
  public void afterPropertiesSet() {
    check();
  }

  /**
   * Refuses a blank or short pseudonym key under {@code prod}.
   *
   * @throws IllegalStateException when production runs without a usable pseudonym key
   */
  void check() {
    if (environment.matchesProfiles("prod") && !properties.hasProductionKey()) {
      throw new IllegalStateException(
          "app.exchange.catalog-access.pseudonym-key is blank or shorter than "
              + ExchangeCatalogAccessProperties.MIN_PSEUDONYM_KEY_LENGTH
              + " characters under the prod profile; set BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY,"
              + " e.g. to the output of openssl rand -hex 32 (REQ-CATX-014).");
    }
  }
}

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

package de.greluc.krt.profit.basetool.ingest.config;

import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The catalogue access log's settings (REQ-CATX-014). {@link #toString()} never shows the key.
 *
 * @param pseudonymKey the secret the member pseudonyms of the catalogue access log are keyed with;
 *     at least {@link #MIN_PSEUDONYM_KEY_LENGTH} characters under the {@code prod} profile, blank
 *     elsewhere for a random key per process
 */
@Validated
@ConfigurationProperties(prefix = "app.exchange.catalog-access")
public record ExchangeCatalogAccessProperties(@DefaultValue("") String pseudonymKey) {

  /** The shortest pseudonym key production accepts, in characters. */
  public static final int MIN_PSEUDONYM_KEY_LENGTH = 32;

  /** Normalises an absent key to blank. */
  public ExchangeCatalogAccessProperties {
    pseudonymKey = pseudonymKey == null ? "" : pseudonymKey;
  }

  /**
   * Tells whether the key is long enough for production.
   *
   * @return {@code true} when the key holds at least {@link #MIN_PSEUDONYM_KEY_LENGTH} non-blank
   *     characters
   */
  public boolean hasProductionKey() {
    return pseudonymKey.strip().length() >= MIN_PSEUDONYM_KEY_LENGTH;
  }

  /**
   * Renders the settings without the key.
   *
   * @return whether a key is set
   */
  @Override
  public @NotNull String toString() {
    return "ExchangeCatalogAccessProperties[pseudonymKey="
        + (pseudonymKey.isBlank() ? "<unset>" : "<set>")
        + "]";
  }
}

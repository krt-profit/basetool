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

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The switch and the limits of the anonymous public catalogue route (REQ-CATX-016, REQ-CATX-017,
 * ADR-0467).
 *
 * @param enabled whether the gateway serves {@code /catalog/**}; off, every path there answers
 *     {@code 404} before any relay
 * @param pseudonymKey the secret the day-salted network pseudonym is keyed with; while the route is
 *     enabled it must hold at least {@value #MIN_KEY_LENGTH} characters
 * @param perIpPerMinute the requests one network may send per minute
 * @param globalPerMinute the requests the whole route admits per minute
 * @param transfersPerDay the entry-point transfers one network may fetch per domain and UTC day
 */
@Validated
@ConfigurationProperties(prefix = "app.exchange.public-catalog")
public record ExchangePublicCatalogProperties(
    @DefaultValue("false") boolean enabled,
    @Nullable String pseudonymKey,
    @Min(1) @Max(MAX_PER_MINUTE) @DefaultValue("120") int perIpPerMinute,
    @Min(1) @Max(MAX_PER_MINUTE) @DefaultValue("1200") int globalPerMinute,
    @Min(1) @Max(MAX_TRANSFERS_PER_DAY) @DefaultValue("50") int transfersPerDay) {

  /** The shortest pseudonym key the route starts with, such as 16 random bytes in hex. */
  public static final int MIN_KEY_LENGTH = 32;

  /** The upper bound of a per-minute limit. */
  static final int MAX_PER_MINUTE = 100_000;

  /** The upper bound of the daily transfer cap. */
  static final int MAX_TRANSFERS_PER_DAY = 10_000;

  /**
   * Whether the pseudonym key is usable: a switched-off route needs none, a switched-on one a key
   * of at least {@value #MIN_KEY_LENGTH} characters.
   *
   * @return {@code true} when the route is off or its key is long enough
   */
  @AssertTrue(
      message =
          "app.exchange.public-catalog.pseudonym-key must hold at least 32 characters while the"
              + " public catalogue is enabled")
  public boolean isPseudonymKeyUsable() {
    return !enabled || (pseudonymKey != null && pseudonymKey.strip().length() >= MIN_KEY_LENGTH);
  }

  /**
   * Describes the properties without the pseudonym key, so a logged instance never carries it.
   *
   * @return the components, the key shown only as redacted or absent
   */
  @Override
  public @NotNull String toString() {
    boolean hasKey = pseudonymKey != null && !pseudonymKey.isBlank();
    return "ExchangePublicCatalogProperties[enabled="
        + enabled
        + ", pseudonymKey="
        + (hasKey ? "<redacted>" : "")
        + ", perIpPerMinute="
        + perIpPerMinute
        + ", globalPerMinute="
        + globalPerMinute
        + ", transfersPerDay="
        + transfersPerDay
        + "]";
  }
}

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

package de.greluc.krt.profit.basetool.ingest.edge;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The day-salted pseudonym of a client network on the public catalogue route (REQ-CATX-017): the
 * first {@value #LENGTH} hex digits of {@code HMAC-SHA256(key, "pubcat|" + yyyymmdd + "|" +
 * network)}. It is stable within one UTC day and cannot be linked across days or back to the
 * address without the key, which only the gateway holds. Only the pseudonym reaches Redis and the
 * log, never the address.
 */
@Component
public class PublicCatalogPseudonyms {

  /** The hex digits of a pseudonym, 64 bits of the MAC. */
  public static final int LENGTH = 16;

  /** The day as it appears in the MAC input and in a counter key. */
  public static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

  /** The MAC algorithm. */
  private static final String ALGORITHM = "HmacSHA256";

  /** The fixed prefix that binds the MAC input to this use. */
  private static final String PURPOSE = "pubcat|";

  /** The key, or {@code null} when none is configured. */
  private final @Nullable SecretKeySpec key;

  /**
   * Creates the pseudonyms from the route's configured key.
   *
   * @param properties the route's properties holding the key
   */
  public PublicCatalogPseudonyms(@NotNull ExchangePublicCatalogProperties properties) {
    String secret = properties.pseudonymKey();
    this.key =
        secret == null || secret.isBlank()
            ? null
            : new SecretKeySpec(secret.strip().getBytes(StandardCharsets.UTF_8), ALGORITHM);
  }

  /**
   * Returns a network's pseudonym for one UTC day.
   *
   * @param day the UTC day
   * @param network the network from {@link ClientNetworks#of(String)}
   * @return {@value #LENGTH} lower-case hex digits
   * @throws IllegalStateException when no key is configured, which a validated, enabled route rules
   *     out
   */
  public @NotNull String of(@NotNull LocalDate day, @NotNull String network) {
    if (key == null) {
      throw new IllegalStateException("The public catalogue has no pseudonym key.");
    }
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      byte[] digest =
          mac.doFinal((PURPOSE + DAY.format(day) + "|" + network).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, LENGTH / 2);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HmacSHA256 is unavailable.", e);
    }
  }

  /**
   * Tells whether a key is configured.
   *
   * @return {@code true} when {@link #of} can compute a pseudonym
   */
  public boolean isKeyed() {
    return key != null;
  }
}

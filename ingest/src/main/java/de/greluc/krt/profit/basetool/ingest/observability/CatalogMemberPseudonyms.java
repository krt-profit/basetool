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

package de.greluc.krt.profit.basetool.ingest.observability;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeCatalogAccessProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Turns a member's {@code sub} into the pseudonym the catalogue access log carries (REQ-CATX-014):
 * the first {@value #LENGTH} hex characters of its HMAC-SHA256 under the configured key. The
 * pseudonym is never a metric label.
 */
@Slf4j
@Component
public class CatalogMemberPseudonyms {

  /** The hex characters a pseudonym keeps. */
  public static final int LENGTH = 16;

  /** The MAC algorithm. */
  private static final String ALGORITHM = "HmacSHA256";

  /** The bytes of a random key drawn when none is configured. */
  private static final int RANDOM_KEY_BYTES = 32;

  /** The source of a random key drawn when none is configured. */
  private static final SecureRandom RANDOM = new SecureRandom();

  private final SecretKeySpec key;

  /**
   * Keys the pseudonyms with the configured secret, or with a random one per process when none is
   * set; the prod profile refuses to start without one.
   *
   * @param properties the catalogue access settings
   */
  public CatalogMemberPseudonyms(@NotNull ExchangeCatalogAccessProperties properties) {
    byte[] secret;
    if (properties.pseudonymKey().isBlank()) {
      log.warn(
          "app.exchange.catalog-access.pseudonym-key is not set; catalogue access pseudonyms use"
              + " a random key per process and change on every restart");
      secret = new byte[RANDOM_KEY_BYTES];
      RANDOM.nextBytes(secret);
    } else {
      secret = properties.pseudonymKey().getBytes(StandardCharsets.UTF_8);
    }
    this.key = new SecretKeySpec(secret, ALGORITHM);
  }

  /**
   * Returns the pseudonym of a member.
   *
   * @param sub the member's subject
   * @return {@value #LENGTH} lower-case hex characters
   */
  public @NotNull String of(@NotNull String sub) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      byte[] digest = mac.doFinal(sub.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, LENGTH / 2);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HmacSHA256 is not available", e);
    }
  }

  /**
   * Renders the pseudonym source without its key.
   *
   * @return a fixed text
   */
  @Override
  public @NotNull String toString() {
    return "CatalogMemberPseudonyms[key=<redacted>]";
  }
}

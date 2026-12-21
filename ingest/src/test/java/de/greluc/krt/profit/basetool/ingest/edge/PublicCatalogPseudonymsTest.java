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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/**
 * The day-salted network pseudonym (REQ-CATX-017): 16 hex digits of the keyed MAC over the day and
 * the network, stable within a day, changing with the day, the network and the key, and never
 * holding the address.
 */
class PublicCatalogPseudonymsTest {

  private static final LocalDate DAY = LocalDate.of(2026, 12, 20);
  private static final String NETWORK = "203.0.113.7";

  private final PublicCatalogPseudonyms pseudonyms =
      new PublicCatalogPseudonyms(PublicCatalogTestProperties.of(true));

  @Test
  void thePseudonymIsTheFirstSixteenHexDigitsOfTheKeyedMac() throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(
        new SecretKeySpec(
            PublicCatalogTestProperties.KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    String expected =
        HexFormat.of()
            .formatHex(mac.doFinal("pubcat|20261220|203.0.113.7".getBytes(StandardCharsets.UTF_8)))
            .substring(0, 16);

    assertThat(pseudonyms.of(DAY, NETWORK)).isEqualTo(expected).matches("^[0-9a-f]{16}$");
  }

  @Test
  void itIsStableWithinADayAndChangesWithTheDayAndTheNetwork() {
    String today = pseudonyms.of(DAY, NETWORK);

    assertThat(pseudonyms.of(DAY, NETWORK)).isEqualTo(today);
    assertThat(pseudonyms.of(DAY.plusDays(1), NETWORK)).isNotEqualTo(today);
    assertThat(pseudonyms.of(DAY, "203.0.113.8")).isNotEqualTo(today);
  }

  @Test
  void anotherKeyGivesAnotherPseudonym() {
    PublicCatalogPseudonyms other =
        new PublicCatalogPseudonyms(
            new ExchangePublicCatalogProperties(
                true, "another-throwaway-pseudonym-key-0123456789", 120, 1200, 50));

    assertThat(other.of(DAY, NETWORK)).isNotEqualTo(pseudonyms.of(DAY, NETWORK));
  }

  @Test
  void withoutAKeyThereIsNoPseudonym() {
    PublicCatalogPseudonyms unkeyed =
        new PublicCatalogPseudonyms(
            new ExchangePublicCatalogProperties(false, "  ", 120, 1200, 50));

    assertThat(unkeyed.isKeyed()).isFalse();
    assertThatThrownBy(() -> unkeyed.of(DAY, NETWORK)).isInstanceOf(IllegalStateException.class);
    assertThat(pseudonyms.isKeyed()).isTrue();
  }
}

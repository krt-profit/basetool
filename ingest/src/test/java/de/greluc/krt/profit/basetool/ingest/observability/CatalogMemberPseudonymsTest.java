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

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeCatalogAccessProperties;
import de.greluc.krt.profit.basetool.ingest.support.LogCapture;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The member pseudonym of the catalogue access log (REQ-CATX-014): the first 16 hex characters of
 * the HMAC-SHA256 of the {@code sub} under the configured key, stable per key, and never showing
 * the key.
 */
class CatalogMemberPseudonymsTest {

  private static final String KEY = "test-key-test-key-test-key-test-key-test";
  private static final String SUB = "2b9f1c3e-0000-4000-8000-abcdefabcdef";

  private static CatalogMemberPseudonyms keyed(String key) {
    return new CatalogMemberPseudonyms(new ExchangeCatalogAccessProperties(key));
  }

  @Test
  void thePseudonymIsTheTruncatedHmacOfTheSubject() {
    assertThat(keyed(KEY).of(SUB)).isEqualTo("9f82a43d5736f06c");
  }

  @Test
  void thePseudonymIsStableForOneKeyAndDiffersBetweenKeys() {
    assertThat(keyed(KEY).of(SUB)).isEqualTo(keyed(KEY).of(SUB));
    assertThat(keyed("another-key-another-key-another-key-xx").of(SUB))
        .isEqualTo("ce60d4d896edb3e4");
  }

  @Test
  void differentMembersGetDifferentPseudonymsThatNeverShowTheSubject() {
    CatalogMemberPseudonyms pseudonyms = keyed(KEY);

    assertThat(pseudonyms.of(SUB))
        .hasSize(CatalogMemberPseudonyms.LENGTH)
        .matches("[0-9a-f]{16}")
        .isNotEqualTo(pseudonyms.of("another-member"))
        .doesNotContain("2b9f1c3e");
  }

  @Test
  void aBlankKeyDrawsARandomKeyPerProcessAndWarns() {
    List<ILoggingEvent> events =
        LogCapture.capture(
            CatalogMemberPseudonyms.class,
            Level.WARN,
            () -> {
              assertThat(keyed("").of(SUB)).isNotEqualTo(keyed("").of(SUB));
            });

    assertThat(events)
        .anySatisfy(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage()).contains("pseudonym-key is not set");
        });
  }

  @Test
  void theStringFormNeverShowsTheKey() {
    assertThat(keyed(KEY).toString()).doesNotContain(KEY).contains("redacted");
    assertThat(new ExchangeCatalogAccessProperties(KEY).toString())
        .doesNotContain(KEY)
        .contains("<set>");
    assertThat(new ExchangeCatalogAccessProperties("").toString()).contains("<unset>");
  }

  @Test
  void onlyAKeyOfThirtyTwoCharactersIsAProductionKey() {
    assertThat(new ExchangeCatalogAccessProperties(KEY).hasProductionKey()).isTrue();
    assertThat(new ExchangeCatalogAccessProperties("x".repeat(31)).hasProductionKey()).isFalse();
    assertThat(new ExchangeCatalogAccessProperties("x".repeat(32)).hasProductionKey()).isTrue();
    assertThat(new ExchangeCatalogAccessProperties(null).hasProductionKey()).isFalse();
  }
}

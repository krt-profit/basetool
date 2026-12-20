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

package de.greluc.krt.profit.basetool.ingest.limits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogPseudonyms;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The public catalogue's daily transfer cap (REQ-CATX-017): it counts under the day, the domain and
 * the network's day pseudonym, never the address, with an expiry one hour past the UTC day; a
 * transfer over the cap is refused until the next UTC day, and one Redis cannot count is refused
 * for 30 seconds.
 */
class PublicCatalogTransferCapTest {

  private static final Instant NOW = Instant.parse("2026-12-20T23:00:00Z");
  private static final String ADDRESS = "203.0.113.7";

  private final ExchangeQuotas quotas = mock(ExchangeQuotas.class);
  private final ExchangePublicCatalogProperties properties =
      PublicCatalogTestProperties.limits(120, 1200, 3);
  private final PublicCatalogPseudonyms pseudonyms = new PublicCatalogPseudonyms(properties);
  private final PublicCatalogTransferCap cap =
      new PublicCatalogTransferCap(
          quotas, pseudonyms, properties, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void aTransferIsCountedUnderTheDayTheDomainAndThePseudonymUntilAnHourPastTheDay() {
    when(quotas.countPublicTransfer(anyString(), anyString(), anyString(), any())).thenReturn(1L);

    PublicCatalogTransferCap.Admission admission = cap.admit(ADDRESS, "items");

    assertThat(admission.verdict()).isEqualTo(PublicCatalogTransferCap.Verdict.ADMITTED);
    ArgumentCaptor<String> pseudonym = ArgumentCaptor.forClass(String.class);
    verify(quotas)
        .countPublicTransfer(
            eq("20261220"), eq("items"), pseudonym.capture(), eq(Duration.ofHours(2)));
    assertThat(pseudonym.getValue())
        .isEqualTo(pseudonyms.of(LocalDate.of(2026, 12, 20), ADDRESS))
        .doesNotContain(ADDRESS);
  }

  @Test
  void theLastTransferWithinTheCapGoesOut() {
    when(quotas.countPublicTransfer(anyString(), anyString(), anyString(), any())).thenReturn(3L);

    assertThat(cap.admit(ADDRESS, "items").verdict())
        .isEqualTo(PublicCatalogTransferCap.Verdict.ADMITTED);
  }

  @Test
  void aTransferOverTheCapIsRefusedUntilTheNextUtcDay() {
    when(quotas.countPublicTransfer(anyString(), anyString(), anyString(), any())).thenReturn(4L);

    PublicCatalogTransferCap.Admission admission = cap.admit(ADDRESS, "items");

    assertThat(admission.verdict()).isEqualTo(PublicCatalogTransferCap.Verdict.EXHAUSTED);
    assertThat(admission.retryAfterSeconds()).isEqualTo(3600L);
  }

  @Test
  void aTransferRedisCannotCountIsRefused() {
    when(quotas.countPublicTransfer(anyString(), anyString(), anyString(), any()))
        .thenThrow(new ExchangeUnavailableException("down", null));

    PublicCatalogTransferCap.Admission admission = cap.admit(ADDRESS, "items");

    assertThat(admission.verdict()).isEqualTo(PublicCatalogTransferCap.Verdict.UNAVAILABLE);
    assertThat(admission.retryAfterSeconds())
        .isEqualTo(PublicCatalogTransferCap.UNAVAILABLE_RETRY_AFTER_SECONDS)
        .isEqualTo(30L);
  }
}

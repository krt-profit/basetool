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

package de.greluc.krt.profit.basetool.ingest.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import de.greluc.krt.profit.basetool.ingest.support.TestLoggingProperties;
import de.greluc.krt.profit.basetool.ingest.support.TestProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.http.HttpStatus;

/** Checks the lifetime of a confirmation digest after budget settlement (REQ-XCH-021). */
@ExtendWith(MockitoExtension.class)
class HeldMassChangesTest {

  @Mock private StringRedisTemplate redis;
  @Mock private ValueOperations<String, String> values;

  @ParameterizedTest
  @CsvSource({"PT1H,30", "PT5M,5"})
  void theDigestSharesTheOriginalHandoffDeadline(String ttl, int minutes) {
    var config = TestProperties.ingest("handoff-ttl", ttl);
    var service = new HandoffStagingService(redis, ExchangeTestSupport.MAPPER, config);
    var context =
        new ExchangeRequestContext(
            "versekit",
            "member",
            "thumbprint",
            Set.of(),
            new ExchangeRegistry.Client(
                "VerseKit", true, Set.of(), null, null, null, null, null, null),
            null);
    when(redis.opsForValue()).thenReturn(values);
    Instant stagedAt = Instant.now().minusSeconds(10);

    var changes =
        new HeldMassChanges(
            service, TestLoggingProperties.defaults(), config, new SimpleMeterRegistry());
    var answer = changes.staged(context, "digest", "handoff", stagedAt, "held");
    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

    var expiry = ArgumentCaptor.forClass(Expiration.class);
    verify(values, only())
        .set(eq("ingest:handoff-digest:mass:versekit:member"), anyString(), expiry.capture());
    assertThat(expiry.getValue().isUnixTimestamp()).isTrue();
    assertThat(expiry.getValue().getExpirationTimeInMilliseconds())
        .isEqualTo(stagedAt.plus(Duration.ofMinutes(minutes)).toEpochMilli());
  }
}

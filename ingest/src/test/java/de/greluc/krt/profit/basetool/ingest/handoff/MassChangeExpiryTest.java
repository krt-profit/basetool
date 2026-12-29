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

package de.greluc.krt.profit.basetool.ingest.handoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.support.TestProperties;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;
import tools.jackson.databind.json.JsonMapper;

/** Checks the deadline Redis receives for an unopened change set (REQ-XCH-021). */
@ExtendWith(MockitoExtension.class)
class MassChangeExpiryTest {

  @Mock private StringRedisTemplate redis;
  @Mock private ValueOperations<String, String> values;
  @Mock private ListOperations<String, String> lists;

  @Test
  void aDelayedReadDoesNotRepeatAnExpiredConfirmationLink() {
    var json = JsonMapper.builder().build();
    var service = new HandoffStagingService(redis, json, TestProperties.ingest());
    var held = new HandoffStagingService.HeldMassChange("digest", "handoff", null);
    var handoff = new StagedHandoff(HandoffKind.MASS_CHANGE, document(Instant.EPOCH));
    when(redis.opsForValue()).thenReturn(values);
    when(values.get(anyString()))
        .thenReturn(json.writeValueAsString(held), json.writeValueAsString(handoff));

    assertThat(service.liveMassChange("versekit", "member", "digest")).isNull();
  }

  @Test
  void aBudgetCheckThatOutlastsTheDeadlineCannotDisplaceAnotherHandoff() {
    var service =
        new HandoffStagingService(redis, JsonMapper.builder().build(), TestProperties.ingest());

    assertThatThrownBy(
            () -> service.stageMassChange("versekit", "member", document(Instant.EPOCH), 4096))
        .isInstanceOf(ExchangeUnavailableException.class);
    verifyNoInteractions(redis);
  }

  @ParameterizedTest
  @CsvSource({"PT1H,30", "PT30M,30", "PT5M,5"})
  void theDeadlineCountsFromStagingEvenWhenTheBudgetCheckTookTime(String ttl, int minutes) {
    when(redis.opsForValue()).thenReturn(values);
    when(redis.opsForList()).thenReturn(lists);
    var service =
        new HandoffStagingService(
            redis, JsonMapper.builder().build(), TestProperties.ingest("handoff-ttl", ttl));
    Instant stagedAt = Instant.now().minusSeconds(10);
    var staged = service.stageMassChange("versekit", "member", document(stagedAt), 4096);

    var expiry = ArgumentCaptor.forClass(Expiration.class);
    verify(values).set(eq(staged.key()), anyString(), expiry.capture());
    assertThat(expiry.getValue().isUnixTimestamp()).isTrue();
    assertThat(expiry.getValue().getExpirationTimeInMilliseconds())
        .isEqualTo(stagedAt.plus(Duration.ofMinutes(minutes)).toEpochMilli());
  }

  private static String document(Instant stagedAt) {
    return "{\"stagedAt\":\"" + stagedAt + "\",\"resource\":\"loadout-notes\"}";
  }
}

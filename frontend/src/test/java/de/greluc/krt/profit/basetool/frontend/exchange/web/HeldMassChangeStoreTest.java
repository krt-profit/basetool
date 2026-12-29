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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;
import tools.jackson.databind.json.JsonMapper;

/** Checks the staging deadline when a Redis operation is delayed (REQ-XCH-021). */
@ExtendWith(MockitoExtension.class)
class HeldMassChangeStoreTest {

  private static final String MEMBER = "member";
  private static final String HANDOFF = "handoff";
  private static final Instant STAGED = Instant.parse("2026-01-01T10:00:00.123Z");
  private static final Instant DEADLINE = Instant.parse("2026-01-01T10:30:00.123Z");
  private static final ConnectedAppMassChangeRequestDto REQUEST =
      new ConnectedAppMassChangeRequestDto(
          "versekit", "key-1", "loadout-notes", "{\"ops\":[]}", STAGED, null);
  private final JsonMapper json = JsonMapper.builder().build();
  @Mock private StringRedisTemplate redis;
  @Mock private ValueOperations<String, String> values;
  @Mock private Clock clock;
  private HeldMassChangeStore store;
  private Instant now = DEADLINE.minusMillis(1);

  @BeforeEach
  void connect() {
    when(redis.opsForValue())
        .thenAnswer(_ -> {
          now = DEADLINE;
          return values;
        });
    when(clock.instant()).thenAnswer(_ -> now);
    try (var clocks = mockStatic(Clock.class)) {
      clocks.when(Clock::systemUTC).thenReturn(clock);
      store = new HeldMassChangeStore(redis, json, "basetool:session");
    }
  }

  @Test
  void aReplyThatArrivesAtExpiryAllowsNeitherPreviewNorConfirmation() {
    String key = store.key(MEMBER, HANDOFF);
    String expired = json.writeValueAsString(REQUEST);
    when(values.get(key)).thenReturn(expired);
    when(values.getAndDelete(key)).thenReturn(expired);

    assertThat(store.read(MEMBER, HANDOFF)).isNull();
    assertThat(store.take(MEMBER, HANDOFF)).isNull();
  }

  @Test
  void aWriteFinishingAtTheStagingDeadlineCannotExtendItOrAllowAPreview() {
    assertThat(store.keep(MEMBER, HANDOFF, REQUEST)).isFalse();

    var expiry = ArgumentCaptor.forClass(Expiration.class);
    verify(values).set(anyString(), anyString(), expiry.capture());
    assertThat(expiry.getValue().isUnixTimestamp()).isTrue();
    assertThat(expiry.getValue().getExpirationTimeInMilliseconds())
        .isEqualTo(DEADLINE.toEpochMilli());
  }
}

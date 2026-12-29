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

import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Keeps the change sets members have yet to confirm in the session Redis, one key per member and
 * handoff that ends with the lifetime counted from the gateway's staging (REQ-XCH-021).
 */
@Component
class HeldMassChangeStore {

  /** How long after the gateway staged a change set it can still be previewed or confirmed. */
  static final Duration STAGING_LIFETIME = Duration.ofMinutes(30);

  private final StringRedisTemplate redis;
  private final ObjectMapper json;
  private final String prefix;
  private final Clock clock = Clock.systemUTC();

  /**
   * Wires the store.
   *
   * @param redis the session Redis
   * @param json the mapper of the stored change sets
   * @param namespace the session namespace, under which the frontend's Redis user may write
   */
  HeldMassChangeStore(
      @NotNull StringRedisTemplate redis,
      @NotNull ObjectMapper json,
      @Value("${spring.session.redis.namespace:basetool:session}") @NotNull String namespace) {
    this.redis = redis;
    this.json = json;
    this.prefix = namespace + ":mass-change:";
  }

  /**
   * Keeps a change set for what is left of its staging lifetime.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @param request the change set
   * @return whether it is kept; {@code false} when its lifetime has run out
   */
  boolean keep(
      @NotNull String member,
      @NotNull String handoffId,
      @NotNull ConnectedAppMassChangeRequestDto request) {
    Instant deadline = expiresAt(request);
    if (!deadline.isAfter(clock.instant())) {
      return false;
    }
    redis
        .opsForValue()
        .set(
            key(member, handoffId),
            json.writeValueAsString(request),
            Expiration.unixTimestamp(deadline.toEpochMilli(), TimeUnit.MILLISECONDS));
    return deadline.isAfter(clock.instant());
  }

  /**
   * Reads a kept change set.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @return the change set, or {@code null} if absent or expired
   */
  @Nullable
  ConnectedAppMassChangeRequestDto read(@NotNull String member, @NotNull String handoffId) {
    return parseLive(redis.opsForValue().get(key(member, handoffId)));
  }

  /**
   * Takes a kept change set out, so that of two requests at once only one gets it.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @return the change set, or {@code null} if absent or expired
   */
  @Nullable
  ConnectedAppMassChangeRequestDto take(@NotNull String member, @NotNull String handoffId) {
    return parseLive(redis.opsForValue().getAndDelete(key(member, handoffId)));
  }

  /**
   * Names the key of a kept change set.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @return the key
   */
  @NotNull
  String key(@NotNull String member, @NotNull String handoffId) {
    return prefix + member + ":" + handoffId;
  }

  private static @NotNull Instant expiresAt(@NotNull ConnectedAppMassChangeRequestDto request) {
    return request.stagedAt().plus(STAGING_LIFETIME).truncatedTo(ChronoUnit.MILLIS);
  }

  private @Nullable ConnectedAppMassChangeRequestDto parseLive(@Nullable String stored) {
    if (stored == null) {
      return null;
    }
    var request = json.readValue(stored, ConnectedAppMassChangeRequestDto.class);
    return request != null && expiresAt(request).isAfter(clock.instant()) ? request : null;
  }
}

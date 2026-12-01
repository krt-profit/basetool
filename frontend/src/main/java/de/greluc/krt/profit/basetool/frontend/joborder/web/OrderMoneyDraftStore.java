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

package de.greluc.krt.profit.basetool.frontend.joborder.web;

import de.greluc.krt.profit.basetool.frontend.joborder.model.OrderMoneyDraft;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Keeps one immutable, expiring draft per account, session and order in the session Redis. */
@Service
class OrderMoneyDraftStore {

  static final Duration LIFETIME = Duration.ofHours(1);
  private static final int MAX_BYTES = 64 * 1024;

  private final StringRedisTemplate redis;
  private final ObjectMapper json;
  private final String prefix;

  OrderMoneyDraftStore(
      StringRedisTemplate redis,
      ObjectMapper json,
      @Value("${spring.session.redis.namespace:basetool:session}") String namespace) {
    this.redis = redis;
    this.json = json;
    this.prefix = namespace + ":order-money:";
  }

  String key(String session, String subject, UUID order) {
    return prefix + session + ":" + subject + ":" + order;
  }

  boolean stage(String key, OrderMoneyDraft draft) {
    String value = json.writeValueAsString(draft);
    if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
    }
    return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, value, LIFETIME));
  }

  @Nullable
  OrderMoneyDraft read(String key) {
    String stored = redis.opsForValue().get(key);
    return stored == null ? null : json.readValue(stored, OrderMoneyDraft.class);
  }

  boolean forget(String key, @NotNull UUID reference) {
    String stored = redis.opsForValue().get(key);
    return stored != null
        && reference.equals(json.readValue(stored, OrderMoneyDraft.class).reference())
        && Boolean.TRUE.equals(redis.compareAndDelete(key, stored));
  }
}

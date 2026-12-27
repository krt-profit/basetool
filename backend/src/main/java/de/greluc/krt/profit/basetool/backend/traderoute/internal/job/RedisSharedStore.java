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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Keeps the values in Redis, where every replica of the same version sees them. An update finds
 * nothing an earlier version wrote.
 */
@RequiredArgsConstructor
class RedisSharedStore implements SharedStore {

  private static final String ROOT = "traderoute:";

  private final StringRedisTemplate redis;

  /** The application's version. */
  private final String version;

  @NotNull
  private String full(@NotNull String key) {
    return ROOT + version + ":" + key;
  }

  @NotNull
  @Override
  public Optional<String> read(@NotNull String key) {
    return ask(() -> Optional.ofNullable(redis.opsForValue().get(full(key))));
  }

  @Override
  public void write(@NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    tell(() -> redis.opsForValue().set(full(key), value, lifetime));
  }

  @Override
  public boolean claim(@NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    return ask(
        () -> Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(full(key), value, lifetime)));
  }

  @NotNull
  @Override
  public Optional<String> swap(
      @NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    return ask(() -> Optional.ofNullable(redis.opsForValue().setGet(full(key), value, lifetime)));
  }

  @Override
  public boolean prolong(@NotNull String key, @NotNull Duration lifetime) {
    return ask(() -> Boolean.TRUE.equals(redis.expire(full(key), lifetime)));
  }

  @Override
  public void remove(@NotNull String key) {
    tell(() -> redis.delete(full(key)));
  }

  @Override
  public void add(@NotNull String key, @NotNull String member, @NotNull Duration lifetime) {
    tell(() -> {
      redis.opsForSet().add(full(key), member);
      redis.expire(full(key), lifetime);
    });
  }

  @Override
  public void take(@NotNull String key, @NotNull String member) {
    tell(() -> redis.opsForSet().remove(full(key), member));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<String> members(@NotNull String key) {
    Set<String> members = ask(() -> redis.opsForSet().members(full(key)));
    return members == null ? Set.of() : Set.copyOf(members);
  }

  @Override
  public long count(@NotNull String key, @NotNull Duration lifetime) {
    claim(key, "0", lifetime);
    return Objects.requireNonNull(ask(() -> redis.opsForValue().increment(full(key))));
  }

  private static <T> T ask(@NotNull Supplier<T> question) {
    try {
      return question.get();
    } catch (DataAccessException e) {
      throw new RouteJobsUnavailableException(e);
    }
  }

  private static void tell(@NotNull Runnable command) {
    try {
      command.run();
    } catch (DataAccessException e) {
      throw new RouteJobsUnavailableException(e);
    }
  }
}

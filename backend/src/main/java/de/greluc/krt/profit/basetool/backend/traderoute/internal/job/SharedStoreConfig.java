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

import java.time.Clock;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Chooses where the route jobs live: in Redis when {@code traderoute.jobs.redis-enabled} is set,
 * otherwise in this replica's memory, so that the backend also starts without Redis.
 */
@Configuration
class SharedStoreConfig {

  /** What a build without a version counts as. */
  private static final String UNVERSIONED = "dev";

  /**
   * The store every replica shares.
   *
   * @param redis the string template
   * @param build the version and its build time, absent in a build without them
   * @return the store
   */
  @NotNull
  @Bean
  @ConditionalOnProperty(prefix = "traderoute.jobs", name = "redis-enabled", havingValue = "true")
  SharedStore redisSharedStore(StringRedisTemplate redis, ObjectProvider<BuildProperties> build) {
    return new RedisSharedStore(
        redis,
        build.stream()
            .findFirst()
            .map(known -> known.getVersion() + "@" + known.getTime())
            .orElse(UNVERSIONED));
  }

  /**
   * The store of a single replica.
   *
   * @param clock tells when a lifetime is over
   * @return the store
   */
  @NotNull
  @Bean
  @ConditionalOnProperty(
      prefix = "traderoute.jobs",
      name = "redis-enabled",
      havingValue = "false",
      matchIfMissing = true)
  SharedStore localSharedStore(Clock clock) {
    return new LocalSharedStore(clock);
  }
}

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import de.greluc.krt.profit.basetool.backend.platform.internal.RedisClientLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** The shipped limits of the Redis client against a Redis that accepts and never answers. */
class SilentRedisTest {

  private static final int WAITING = 50;

  private final ApplicationContextRunner application =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class))
          .withUserConfiguration(Limits.class);

  @Test
  void aRedisThatNeverAnswersIsGivenUpInTime() throws IOException {
    try (ServerSocket silent = new ServerSocket(0, WAITING, InetAddress.getLoopbackAddress())) {
      application
          .withPropertyValues(
              "spring.data.redis.host=" + silent.getInetAddress().getHostAddress(),
              "spring.data.redis.port=" + silent.getLocalPort(),
              "spring.data.redis.ssl.enabled=false")
          .run(context -> {
            SharedStore store =
                new RedisSharedStore(context.getBean(StringRedisTemplate.class), "1.2.3");
            assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () ->
                    assertThatThrownBy(() -> store.read("any"))
                        .isInstanceOf(RouteJobsUnavailableException.class));
          });
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"0s", "99ms", "11s"})
  void aLimitOutOfRangeStopsTheStart(String limit) {
    application
        .withPropertyValues("spring.data.redis.timeout=" + limit)
        .run(context -> assertThat(context).hasFailed());
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(RedisClientLimits.class)
  static class Limits {}
}

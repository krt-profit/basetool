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

import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** The store in Redis, under the rights the backend has there (REQ-SEC-068). */
@Testcontainers
class RedisSharedStoreIntegrationTest extends SharedStoreContract {

  private static final int PORT = 6379;

  @Container
  private static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(PORT)
          .withCopyToContainer(
              Transferable.of(RedisAclTemplate.renderShared(passwords())), "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private static LettuceConnectionFactory connections;
  private static StringRedisTemplate redis;
  private static SharedStore store;

  @BeforeAll
  static void connect() {
    RedisStandaloneConfiguration configuration =
        new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(PORT));
    configuration.setUsername(RedisAclTemplate.BACKEND_USER);
    configuration.setPassword(RedisAclTemplate.E2E_PASSWORDS.get("REDIS_BACKEND_PASSWORD"));
    connections = new LettuceConnectionFactory(configuration);
    connections.afterPropertiesSet();
    connections.start();
    redis = new StringRedisTemplate(connections);
    store = new RedisSharedStore(redis, "1.2.3");
  }

  @AfterAll
  static void disconnect() {
    connections.destroy();
  }

  @Test
  void anotherVersionFindsNothing() {
    store.write("shared", "old", Duration.ofMinutes(1));

    assertThat(new RedisSharedStore(redis, "1.2.4").read("shared")).isEmpty();
    assertThat(new RedisSharedStore(redis, "1.2.3").read("shared")).contains("old");
  }

  @Override
  SharedStore store() {
    return store;
  }

  @Override
  void outlive() {
    // The lifetime passes by itself; the assertions wait for it.
  }

  @Override
  Duration shortLife() {
    return Duration.ofMillis(500);
  }

  private static Map<String, String> passwords() {
    Map<String, String> values = new HashMap<>(RedisAclTemplate.E2E_PASSWORDS);
    values.put("REDIS_DEFAULT_USER", "off");
    return values;
  }
}

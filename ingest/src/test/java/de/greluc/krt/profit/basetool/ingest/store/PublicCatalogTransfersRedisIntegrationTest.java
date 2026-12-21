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

package de.greluc.krt.profit.basetool.ingest.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.DefaultClientResources;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.ssl.DefaultSslBundleRegistry;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * The public catalogue's transfer counter against a real Redis under the ingest ACL user
 * (REQ-CATX-017): the commands it runs are ones the ACL allows, it counts per day, domain and
 * pseudonym under {@code ingest:pubcat:}, every count leaves the counter with its expiry, and a
 * Redis that cannot be reached is an {@link ExchangeUnavailableException}.
 */
@Testcontainers
class PublicCatalogTransfersRedisIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyToContainer(
              Transferable.of(RedisAclTemplate.renderShared(values())), "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private static final String PSEUDONYM = "0123456789abcdef";
  private static final Duration TTL = Duration.ofHours(13);

  private ClientResources clientResources;
  private LettuceConnectionFactory ingest;
  private LettuceConnectionFactory admin;
  private StringRedisTemplate observer;
  private ExchangeQuotas quotas;

  @BeforeEach
  void setUp() {
    admin = connect();
    try (RedisConnection connection = admin.getConnection()) {
      connection.serverCommands().flushAll();
    }
    observer = new StringRedisTemplate(admin);
    observer.afterPropertiesSet();
    clientResources = DefaultClientResources.create();
    ingest = gatewayConnection(clientResources);
    StringRedisTemplate template = new StringRedisTemplate(ingest);
    template.afterPropertiesSet();
    quotas =
        new ExchangeQuotas(
            template, mock(OptimisticTransactions.class), mock(ExchangeBudget.class));
  }

  @AfterEach
  void tearDown() {
    ingest.destroy();
    admin.destroy();
    clientResources.shutdown();
  }

  @Test
  void eachTransferIsCountedUnderItsDayDomainAndPseudonymWithItsExpiry() {
    assertThat(quotas.countPublicTransfer("20261220", "items", PSEUDONYM, TTL)).isEqualTo(1L);
    assertThat(quotas.countPublicTransfer("20261220", "items", PSEUDONYM, TTL)).isEqualTo(2L);
    assertThat(quotas.countPublicTransfer("20261220", "manufacturers", PSEUDONYM, TTL))
        .isEqualTo(1L);
    assertThat(quotas.countPublicTransfer("20261221", "items", PSEUDONYM, TTL)).isEqualTo(1L);

    String key = "ingest:pubcat:20261220:items:" + PSEUDONYM;
    assertThat(observer.opsForValue().get(key)).isEqualTo("2");
    assertThat(observer.getExpire(key, TimeUnit.SECONDS))
        .isBetween(TTL.toSeconds() - 5, TTL.toSeconds());
    assertThat(observer.keys("*"))
        .isEqualTo(
            Set.of(
                key,
                "ingest:pubcat:20261220:manufacturers:" + PSEUDONYM,
                "ingest:pubcat:20261221:items:" + PSEUDONYM));
  }

  @Test
  void aCounterThatLostItsExpiryGetsItBackWithTheNextCount() {
    String key = "ingest:pubcat:20261220:items:" + PSEUDONYM;
    observer.opsForValue().set(key, "7");

    assertThat(quotas.countPublicTransfer("20261220", "items", PSEUDONYM, TTL)).isEqualTo(8L);
    assertThat(observer.getExpire(key, TimeUnit.SECONDS)).isPositive();
  }

  @Test
  void aRedisThatCannotBeReachedIsUnavailable() {
    DataRedisProperties closed = new DataRedisProperties();
    closed.setHost(REDIS.getHost());
    closed.setPort(1);
    LettuceConnectionFactory unreachable =
        RedisClientConfig.connectionFactory(
            closed, clientResources, new DefaultSslBundleRegistry());
    unreachable.afterPropertiesSet();
    unreachable.start();
    StringRedisTemplate template = new StringRedisTemplate(unreachable);
    template.afterPropertiesSet();
    ExchangeQuotas down =
        new ExchangeQuotas(
            template, mock(OptimisticTransactions.class), mock(ExchangeBudget.class));

    try {
      assertThatThrownBy(() -> down.countPublicTransfer("20261220", "items", PSEUDONYM, TTL))
          .isInstanceOf(ExchangeUnavailableException.class);
    } finally {
      unreachable.destroy();
    }
  }

  /**
   * Connects as the gateway does, under the ingest ACL user.
   *
   * @param resources the Lettuce client resources
   * @return the started factory
   */
  private static LettuceConnectionFactory gatewayConnection(ClientResources resources) {
    DataRedisProperties redis = new DataRedisProperties();
    redis.setHost(REDIS.getHost());
    redis.setPort(REDIS.getMappedPort(6379));
    redis.setUsername(RedisAclTemplate.INGEST_USER);
    redis.setPassword(RedisAclTemplate.E2E_PASSWORDS.get("REDIS_INGEST_PASSWORD"));
    LettuceConnectionFactory factory =
        RedisClientConfig.connectionFactory(redis, resources, new DefaultSslBundleRegistry());
    factory.afterPropertiesSet();
    factory.start();
    return factory;
  }

  /**
   * Connects as the admin user, to observe and reset the store.
   *
   * @return the started factory
   */
  private static LettuceConnectionFactory connect() {
    RedisStandaloneConfiguration config =
        new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379));
    config.setUsername(RedisAclTemplate.ADMIN_USER);
    config.setPassword(RedisAclTemplate.E2E_PASSWORDS.get("REDIS_PASSWORD"));
    LettuceConnectionFactory factory = new LettuceConnectionFactory(config);
    factory.afterPropertiesSet();
    factory.start();
    return factory;
  }

  /**
   * Returns the E2E passwords the ACL is rendered with.
   *
   * @return the values
   */
  private static Map<String, String> values() {
    Map<String, String> values = new HashMap<>(RedisAclTemplate.E2E_PASSWORDS);
    values.put("REDIS_DEFAULT_USER", "off");
    return values;
  }
}

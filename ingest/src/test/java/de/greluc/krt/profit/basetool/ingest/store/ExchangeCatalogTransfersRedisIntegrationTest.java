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

import de.greluc.krt.profit.basetool.ingest.config.ExchangeStoreProperties;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers.Admission;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers.Scope;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.redis.RedisAclTemplate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * The daily catalogue transfer cap against a real Redis under the ingest ACL user (REQ-CATX-014):
 * the first read of a version counts once a day, re-reads are free, the cap refuses the transfer
 * past it, a refund gives a transfer back once, parallel reads never overshoot the cap, and every
 * key expires at the end of the next UTC day.
 */
@Testcontainers
class ExchangeCatalogTransfersRedisIntegrationTest {

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse(TestImages.REDIS))
          .withExposedPorts(6379)
          .withCopyToContainer(
              Transferable.of(RedisAclTemplate.renderShared(values())), "/etc/redis/users.acl")
          .withCommand("redis-server", "--aclfile", "/etc/redis/users.acl");

  private static final ExchangeStoreProperties STORE =
      new ExchangeStoreProperties(
          4_194_304L,
          67_108_864L,
          134_217_728L,
          32768,
          Duration.ofHours(1),
          Duration.ofMinutes(2),
          524_288L,
          10);

  private static final Scope ITEMS = new Scope("versekit", "member-1", "items", "member");

  private static final int THREADS = 16;

  private final AtomicReference<Instant> now =
      new AtomicReference<>(Instant.parse("2026-09-27T12:00:00Z"));
  private LettuceConnectionFactory ingest;
  private LettuceConnectionFactory admin;
  private StringRedisTemplate observer;
  private ExchangeCatalogTransfers transfers;

  @BeforeEach
  void setUp() {
    admin = connect(RedisAclTemplate.ADMIN_USER, "REDIS_PASSWORD");
    try (RedisConnection connection = admin.getConnection()) {
      connection.serverCommands().flushAll();
    }
    observer = new StringRedisTemplate(admin);
    observer.afterPropertiesSet();
    ingest = connect(RedisAclTemplate.INGEST_USER, "REDIS_INGEST_PASSWORD");
    StringRedisTemplate template = new StringRedisTemplate(ingest);
    template.afterPropertiesSet();
    Clock clock = new MovableClock(now);
    OptimisticTransactions transactions =
        new OptimisticTransactions(template, new SimpleMeterRegistry());
    ExchangeBudget budget =
        new ExchangeBudget(template, transactions, STORE, new SimpleMeterRegistry(), clock);
    transfers = new ExchangeCatalogTransfers(template, transactions, budget, clock);
  }

  @AfterEach
  void tearDown() {
    ingest.destroy();
    admin.destroy();
  }

  @Test
  void firstReadOfAVersionCountsAndEveryReReadThatDayIsFree() {
    MockHttpServletRequest first = new MockHttpServletRequest();
    MockHttpServletRequest again = new MockHttpServletRequest();

    assertThat(transfers.admitVersion(first, ITEMS, "7", 10)).isEqualTo(Admission.COUNTED);
    assertThat(transfers.admitVersion(again, ITEMS, "7", 10)).isEqualTo(Admission.FREE);

    assertThat(counter()).isEqualTo("1");
    assertThat(first.getAttribute(ExchangeCatalogTransfers.COUNTED)).isNotNull();
    assertThat(again.getAttribute(ExchangeCatalogTransfers.COUNTED)).isNull();
  }

  @Test
  void capRefusesTheTransferPastItButStillServesCountedVersions() {
    for (int version = 1; version <= 3; version++) {
      String name = Integer.toString(version);
      assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, name, 3))
          .isEqualTo(Admission.COUNTED);
    }

    assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "4", 3))
        .isEqualTo(Admission.EXHAUSTED);
    assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "2", 3))
        .isEqualTo(Admission.FREE);
    assertThat(counter()).isEqualTo("3");
  }

  @Test
  void eachDomainVariantAndMemberHasItsOwnCap() {
    transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "1", 1);

    Scope manufacturers = new Scope("versekit", "member-1", "manufacturers", "member");
    Scope otherMember = new Scope("versekit", "member-2", "items", "member");
    assertThat(transfers.admitVersion(new MockHttpServletRequest(), manufacturers, "1", 1))
        .isEqualTo(Admission.COUNTED);
    assertThat(transfers.admitVersion(new MockHttpServletRequest(), otherMember, "1", 1))
        .isEqualTo(Admission.COUNTED);
    assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "2", 1))
        .isEqualTo(Admission.EXHAUSTED);
  }

  @Test
  void theNextUtcDayStartsAFreshCapAndCountsAVersionAgain() {
    transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "1", 1);

    now.set(Instant.parse("2026-09-28T00:00:01Z"));

    assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "1", 1))
        .isEqualTo(Admission.COUNTED);
  }

  @Test
  void refundGivesTheTransferBackOnceAndTheVersionCountsAgain() {
    MockHttpServletRequest failed = new MockHttpServletRequest();
    transfers.admitVersion(failed, ITEMS, "7", 10);

    transfers.refund(failed);
    transfers.refund(failed);

    assertThat(counter()).isEqualTo("0");
    assertThat(observer.hasKey(mark("7"))).isFalse();
    assertThat(transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "7", 10))
        .isEqualTo(Admission.COUNTED);
    assertThat(counter()).isEqualTo("1");
  }

  @Test
  void refundOfARequestThatCountedNothingChangesNothing() {
    transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "7", 10);
    MockHttpServletRequest free = new MockHttpServletRequest();
    transfers.admitVersion(free, ITEMS, "7", 10);

    transfers.refund(free);

    assertThat(counter()).isEqualTo("1");
    assertThat(observer.hasKey(mark("7"))).isTrue();
  }

  @Test
  void resolveCountsItsTransfersAndIsRefusedWhenTheyDoNotAllFit() {
    MockHttpServletRequest resolve = new MockHttpServletRequest();
    assertThat(transfers.admitResolve(resolve, ITEMS, 2, 3)).isEqualTo(Admission.COUNTED);

    assertThat(transfers.admitResolve(new MockHttpServletRequest(), ITEMS, 2, 3))
        .isEqualTo(Admission.EXHAUSTED);
    assertThat(counter()).isEqualTo("2");

    transfers.refund(resolve);
    assertThat(counter()).isEqualTo("0");
  }

  @Test
  void keysExpireAtTheEndOfTheNextUtcDay() {
    transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "7", 10);

    long expected = Duration.ofHours(36).toSeconds();
    assertThat(observer.getExpire(counterKey())).isBetween(expected - 5, expected);
    assertThat(observer.getExpire(mark("7"))).isBetween(expected - 5, expected);
  }

  @Test
  void parallelFirstReadsNeverOvershootTheCap() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Admission>> admissions = new ArrayList<>();
    try {
      for (int i = 0; i < THREADS; i++) {
        String version = Integer.toString(i + 1);
        admissions.add(
            pool.submit(() -> {
              start.await();
              return transfers.admitVersion(new MockHttpServletRequest(), ITEMS, version, 5);
            }));
      }
      start.countDown();
      long counted = 0;
      for (Future<Admission> admission : admissions) {
        if (admission.get(30, TimeUnit.SECONDS) == Admission.COUNTED) {
          counted++;
        }
      }
      assertThat(counted).isEqualTo(5);
      assertThat(counter()).isEqualTo("5");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aRedisFailureIsUnavailableAndARefundFailureIsSwallowed() {
    MockHttpServletRequest counted = new MockHttpServletRequest();
    transfers.admitVersion(counted, ITEMS, "7", 10);
    ingest.destroy();

    assertThatThrownBy(() -> transfers.admitVersion(new MockHttpServletRequest(), ITEMS, "8", 10))
        .isInstanceOf(ExchangeUnavailableException.class);
    assertThatThrownBy(() -> transfers.admitResolve(new MockHttpServletRequest(), ITEMS, 1, 10))
        .isInstanceOf(ExchangeUnavailableException.class);
    transfers.refund(counted);
    assertThat(counted.getAttribute(ExchangeCatalogTransfers.COUNTED)).isNull();
    ingest = connect(RedisAclTemplate.INGEST_USER, "REDIS_INGEST_PASSWORD");
  }

  /**
   * Reads the scope's counter of the clock's day as the admin.
   *
   * @return the stored counter
   */
  private String counter() {
    return observer.opsForValue().get(counterKey());
  }

  /**
   * Returns the key of the scope's counter on the clock's day.
   *
   * @return the key
   */
  private @NotNull String counterKey() {
    return ExchangeCatalogTransfers.counterKey(ITEMS, today());
  }

  /**
   * Returns the key of a version's mark on the clock's day.
   *
   * @param version the snapshot version
   * @return the key
   */
  private @NotNull String mark(@NotNull String version) {
    return ExchangeCatalogTransfers.markKey(ITEMS, version, today());
  }

  /**
   * Returns the clock's UTC day.
   *
   * @return the day
   */
  private @NotNull LocalDate today() {
    return LocalDate.ofInstant(now.get(), ZoneOffset.UTC);
  }

  /**
   * Connects as one ACL user.
   *
   * @param user the user
   * @param passwordVariable the variable naming its E2E password
   * @return the started factory
   */
  private static LettuceConnectionFactory connect(String user, String passwordVariable) {
    RedisStandaloneConfiguration config =
        new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379));
    config.setUsername(user);
    config.setPassword(RedisAclTemplate.E2E_PASSWORDS.get(passwordVariable));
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

  /** A UTC clock the test moves. */
  private static final class MovableClock extends Clock {

    private final AtomicReference<Instant> now;

    /**
     * Creates the clock.
     *
     * @param now the instant it reads
     */
    MovableClock(AtomicReference<Instant> now) {
      this.now = now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now.get();
    }
  }
}

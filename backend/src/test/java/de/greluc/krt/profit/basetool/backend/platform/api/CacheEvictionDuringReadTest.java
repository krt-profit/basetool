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

package de.greluc.krt.profit.basetool.backend.platform.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** An eviction leaves no value in a cache that was read before the change was committed. */
class CacheEvictionDuringReadTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  @AutoClose
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext(Caches.class);

  private final Catalogue catalogue = context.getBean(Catalogue.class);
  private final OneRow row = context.getBean(OneRow.class);

  @Test
  void aValueReadBeforeTheEvictionIsNotKept() throws Exception {
    row.hold = new CountDownLatch(1);
    CompletableFuture<String> early = CompletableFuture.supplyAsync(catalogue::read);
    assertThat(row.reading.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

    new TransactionTemplate(row).executeWithoutResult(status -> catalogue.change("new"));
    row.hold.countDown();

    assertThat(early).succeedsWithin(LIMIT).isEqualTo("old");
    assertThat(catalogue.read()).isEqualTo("new");
  }

  @Test
  void aValueReadBetweenTheEvictionAndTheCommitIsNotKept() {
    new TransactionTemplate(row)
        .executeWithoutResult(status -> {
          catalogue.change("new");
          assertThat(CompletableFuture.supplyAsync(catalogue::read))
              .succeedsWithin(LIMIT)
              .isEqualTo("old");
        });

    assertThat(catalogue.read()).isEqualTo("new");
  }

  @Test
  void aValueReadInARolledBackTransactionIsNotKept() {
    new TransactionTemplate(row)
        .executeWithoutResult(status -> {
          catalogue.change("new");
          assertThat(catalogue.read()).isEqualTo("new");
          status.setRollbackOnly();
        });

    assertThat(catalogue.read()).isEqualTo("old");
  }

  @Test
  void aValueReadByTheWriterIsNotSharedBeforeTheCommit() {
    new TransactionTemplate(row)
        .executeWithoutResult(status -> {
          catalogue.change("new");
          assertThat(catalogue.read()).isEqualTo("new");
          assertThat(CompletableFuture.supplyAsync(catalogue::read))
              .succeedsWithin(LIMIT)
              .isEqualTo("old");
        });

    assertThat(catalogue.read()).isEqualTo("new");
  }

  @Test
  void aValueReadBeforeTheEvictionIsNotPutIfAbsentEither() {
    EvictionGuardedCache cache =
        (EvictionGuardedCache)
            context.getBean(CacheManager.class).getCache(CacheConfig.CITIES_CACHE);
    Cache early = cache.forOneRead();
    cache.clear();

    assertThat(early.putIfAbsent("key", "old")).isNull();
    assertThat(cache.get("key")).isNull();

    assertThat(cache.forOneRead().putIfAbsent("key", "new")).isNull();
    assertThat(cache.get("key", String.class)).isEqualTo("new");
  }

  @Test
  void aValueIsReadOnceBetweenTwoEvictions() {
    catalogue.read();
    catalogue.read();
    assertThat(row.reads).hasValue(1);

    new TransactionTemplate(row).executeWithoutResult(status -> catalogue.change("new"));
    catalogue.read();
    catalogue.read();
    assertThat(row.reads).hasValue(2);
  }

  @Test
  void aSynchronizedReadIsRefused() {
    assertThatIllegalStateException()
        .isThrownBy(catalogue::readSynchronized)
        .withMessageContaining("readSynchronized");
  }

  @Test
  void aCachePutIsRefused() {
    assertThatIllegalStateException()
        .isThrownBy(catalogue::readAndPut)
        .withMessageContaining("readAndPut");
  }

  /** A cached read and an evicting write of the row. */
  static class Catalogue {

    private final OneRow row;

    Catalogue(OneRow row) {
      this.row = row;
    }

    @Cacheable(cacheNames = CacheConfig.CITIES_CACHE, key = "'all'")
    public String read() {
      return row.read();
    }

    @Cacheable(cacheNames = CacheConfig.CITIES_CACHE, key = "'sync'", sync = true)
    public String readSynchronized() {
      return row.read();
    }

    @CachePut(cacheNames = CacheConfig.CITIES_CACHE, key = "'put'")
    public String readAndPut() {
      return row.read();
    }

    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void change(String value) {
      row.pending = value;
    }
  }

  /** One row whose change only its own transaction sees before the commit. */
  static class OneRow extends AbstractPlatformTransactionManager {

    private final AtomicInteger reads = new AtomicInteger();
    private final CountDownLatch reading = new CountDownLatch(1);
    private volatile CountDownLatch hold = new CountDownLatch(0);
    private volatile String committed = "old";
    private volatile String pending = "old";

    private String read() {
      reads.incrementAndGet();
      String value =
          TransactionSynchronizationManager.isActualTransactionActive() ? pending : committed;
      reading.countDown();
      try {
        if (!hold.await(LIMIT.toSeconds(), TimeUnit.SECONDS)) {
          throw new IllegalStateException("The read was never released");
        }
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(interrupted);
      }
      return value;
    }

    @Override
    protected Object doGetTransaction() {
      return new Object();
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
      pending = committed;
    }

    @Override
    protected void doCommit(DefaultTransactionStatus status) {
      committed = pending;
    }

    @Override
    protected void doRollback(DefaultTransactionStatus status) {
      pending = committed;
    }
  }

  /** The production caches around the row. */
  @Configuration
  @Import(CacheConfig.class)
  static class Caches {

    @Bean
    OneRow oneRow() {
      return new OneRow();
    }

    @Bean
    Catalogue catalogue(OneRow row) {
      return new Catalogue(row);
    }
  }
}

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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** An eviction also covers a catalogue read that is under way (REQ-DATA-007). */
class CatalogueEvictionDuringReadTest {

  private static final Duration LIMIT = Duration.ofSeconds(25);

  @AutoClose
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext(Caches.class);

  private final BackendApiClient client = context.getBean(BackendApiClient.class);
  private final HeldBackend backend = context.getBean(HeldBackend.class);
  private final CacheManager cacheManager = context.getBean(CacheManager.class);

  @ParameterizedTest
  @EnumSource(names = {"MATERIALS_LOOKUP", "STARMAP"})
  void anAnswerFromBeforeTheEvictionIsNotKept(CachedCatalog catalog) throws Exception {
    evictDuringTheFirstRead(catalog);

    assertThat(read(catalog)).as("the read after the eviction").isEqualTo("answer 2");
    assertThat(read(catalog)).as("the kept answer").isEqualTo("answer 2");
  }

  @Test
  void aLateAnswerLeavesTheCacheWithTheNextEviction() throws Exception {
    evictDuringTheFirstRead(CachedCatalog.MATERIALS_LOOKUP);
    assertThat(keptAnswers()).isEqualTo(1);

    client.evict(CacheDomain.MATERIAL);

    assertThat(keptAnswers()).isZero();
  }

  @Test
  void anEvictionOfAnotherDomainKeepsTheAnswer() {
    backend.release.countDown();
    assertThat(read(CachedCatalog.MATERIALS_LOOKUP)).isEqualTo("answer 1");

    client.evict(CacheDomain.SQUADRON);

    assertThat(read(CachedCatalog.MATERIALS_LOOKUP)).isEqualTo("answer 1");
  }

  private void evictDuringTheFirstRead(CachedCatalog catalog) throws InterruptedException {
    CompletableFuture<String> early = CompletableFuture.supplyAsync(() -> read(catalog));
    assertThat(backend.reading.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

    client.evict(catalog.getDomain());
    assertThat(early).as("the eviction does not wait for the read").isNotDone();
    backend.release.countDown();

    assertThat(early).succeedsWithin(LIMIT).isEqualTo("answer 1");
  }

  private int keptAnswers() {
    CaffeineCache cache =
        (CaffeineCache) cacheManager.getCache(CacheDomain.MATERIAL.getCacheName());
    return cache.getNativeCache().asMap().size();
  }

  private String read(CachedCatalog catalog) {
    return client.getCached(catalog, String.class);
  }

  /** Numbers its answers and holds the first one until it is released. */
  static class HeldBackend {

    private final AtomicInteger requests = new AtomicInteger();
    private final CountDownLatch reading = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    private ClientResponse answer() throws InterruptedException {
      int number = requests.incrementAndGet();
      reading.countDown();
      if (!release.await(LIMIT.toSeconds(), TimeUnit.SECONDS)) {
        throw new IllegalStateException("The answer was never released");
      }
      return ClientResponse.create(HttpStatus.OK).body("answer " + number).build();
    }
  }

  /** The production caches and resolver around a client of the held backend. */
  @Configuration
  @EnableCaching(proxyTargetClass = true)
  @Import({CacheConfig.class, CatalogCacheResolver.class})
  static class Caches {

    @Bean
    HeldBackend heldBackend() {
      return new HeldBackend();
    }

    @Bean
    BackendApiClient backendApiClient(HeldBackend backend, CacheManager cacheManager) {
      WebClient webClient =
          WebClient.builder()
              .exchangeFunction(request ->
                  Mono.fromCallable(backend::answer).subscribeOn(Schedulers.boundedElastic()))
              .build();
      return new BackendApiClient(
          webClient,
          webClient,
          new SimpleMeterRegistry(),
          cacheManager,
          BackendCallPolicyFixture.create());
    }
  }
}

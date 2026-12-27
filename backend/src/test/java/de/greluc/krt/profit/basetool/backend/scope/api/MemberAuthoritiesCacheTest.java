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

package de.greluc.krt.profit.basetool.backend.scope.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import de.greluc.krt.profit.basetool.backend.scope.api.CustomJwtGrantedAuthoritiesConverter.MemberAuthoritiesCache;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** An eviction leaves no moment in which authorities from before it can be read (REQ-SEC-088). */
class MemberAuthoritiesCacheTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000b001");

  private static final String KEY = MEMBER + "|session-1";

  private static final Collection<GrantedAuthority> OLD =
      List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));

  private final Cache<String, Collection<GrantedAuthority>> entries = Caffeine.newBuilder().build();

  @Test
  @DisplayName("authorities assembled without an eviction are stored")
  void storesWhatNoEvictionTouched() {
    MemberAuthoritiesCache cache = new MemberAuthoritiesCache(entries);

    cache.storeUnlessEvictedSince(cache.evictions(), KEY, OLD);

    assertThat(cache.find(KEY)).isEqualTo(OLD);
  }

  @Test
  @DisplayName("an eviction removes the entries of its member alone")
  void evictsOneMember() {
    MemberAuthoritiesCache cache = new MemberAuthoritiesCache(entries);
    String another = "00000000-0000-0000-0000-00000000b002|session-1";
    cache.storeUnlessEvictedSince(cache.evictions(), KEY, OLD);
    cache.storeUnlessEvictedSince(cache.evictions(), another, OLD);

    cache.evict(MEMBER);

    assertThat(cache.find(KEY)).isNull();
    assertThat(cache.find(another)).isEqualTo(OLD);
  }

  @Test
  @DisplayName("authorities assembled across an eviction are not stored")
  void storesNothingFromBeforeAnEviction() {
    MemberAuthoritiesCache cache = new MemberAuthoritiesCache(entries);
    long before = cache.evictions();

    cache.evict(MEMBER);
    cache.storeUnlessEvictedSince(before, KEY, OLD);

    assertThat(cache.find(KEY)).isNull();
  }

  @Test
  @DisplayName("an eviction that meets a store returns only when the old authorities are gone")
  void anEvictionDuringAStoreLeavesNothingToRead() throws InterruptedException {
    Cache<String, Collection<GrantedAuthority>> held = mock(delegatesTo(entries));
    MemberAuthoritiesCache cache = new MemberAuthoritiesCache(held);
    Thread eviction = Thread.ofPlatform().unstarted(() -> cache.evict(MEMBER));
    AtomicBoolean oldAfterEviction = new AtomicBoolean();
    doAnswer(
            _ -> {
              eviction.start();
              await().atMost(LIMIT).until(() -> hasReturned(eviction) || isHeldOff(eviction));
              entries.put(KEY, OLD);
              oldAfterEviction.set(hasReturned(eviction) && cache.find(KEY) != null);
              return null;
            })
        .when(held)
        .put(any(), any());

    cache.storeUnlessEvictedSince(cache.evictions(), KEY, OLD);

    assertThat(eviction.join(LIMIT)).as("the eviction has returned").isTrue();
    assertThat(oldAfterEviction).as("old authorities read after the eviction").isFalse();
    assertThat(cache.find(KEY)).isNull();
  }

  private static boolean hasReturned(Thread thread) {
    return thread.getState() == Thread.State.TERMINATED;
  }

  private static boolean isHeldOff(Thread thread) {
    return thread.getState() == Thread.State.BLOCKED;
  }
}

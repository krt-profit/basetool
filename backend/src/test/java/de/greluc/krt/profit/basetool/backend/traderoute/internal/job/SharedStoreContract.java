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
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What every store promises the route jobs. */
abstract class SharedStoreContract {

  private static final Duration LONG = Duration.ofMinutes(1);
  private final String key = "traderoute:test:" + UUID.randomUUID();

  abstract SharedStore store();

  /** Lets a lifetime of {@link #shortLife} pass. */
  abstract void outlive();

  abstract Duration shortLife();

  @Test
  void aValueIsReadUntilItsLifetimeIsOver() {
    assertThat(store().read(key)).isEmpty();

    store().write(key, "first", LONG);
    store().write(key, "second", shortLife());

    assertThat(store().read(key)).contains("second");
    outlive();
    await().untilAsserted(() -> assertThat(store().read(key)).isEmpty());
  }

  @Test
  void onlyTheFirstClaimHoldsAndAnExpiredOneCanBeClaimedAgain() {
    assertThat(store().claim(key, "mine", shortLife())).isTrue();
    assertThat(store().claim(key, "yours", LONG)).isFalse();
    assertThat(store().read(key)).contains("mine");

    outlive();
    await().until(() -> store().claim(key, "yours", LONG));
    assertThat(store().read(key)).contains("yours");
  }

  @Test
  void aProlongedValueOutlivesItsFirstLifetime() {
    store().write(key, "kept", shortLife());
    store().write(key + ":other", "gone", shortLife());

    assertThat(store().prolong(key, LONG)).isTrue();

    outlive();
    await().untilAsserted(() -> assertThat(store().read(key + ":other")).isEmpty());
    assertThat(store().read(key)).contains("kept");
    assertThat(store().prolong(key + ":other", LONG)).isFalse();
  }

  @Test
  void aSwapHandsOutWhatItReplaces() {
    assertThat(store().swap(key, "first", LONG)).isEmpty();
    assertThat(store().swap(key, "second", LONG)).contains("first");
    assertThat(store().read(key)).contains("second");
  }

  @Test
  void aRemovedValueIsGone() {
    store().write(key, "value", LONG);

    store().remove(key);

    assertThat(store().read(key)).isEmpty();
  }

  @Test
  void aSetHoldsEachMemberOnceUntilItIsTakenOut() {
    store().add(key, "a", LONG);
    store().add(key, "b", LONG);
    store().add(key, "a", LONG);
    assertThat(store().members(key)).containsExactlyInAnyOrder("a", "b");

    store().take(key, "a");
    assertThat(store().members(key)).containsExactly("b");

    store().take(key, "b");
    assertThat(store().members(key)).isEmpty();
  }

  @Test
  void aCounterStartsAgainAfterTheLifetimeOfItsFirstCount() {
    assertThat(store().count(key, shortLife())).isEqualTo(1);
    assertThat(store().count(key, LONG)).isEqualTo(2);

    outlive();
    await().untilAsserted(() -> assertThat(store().read(key)).isEmpty());
    assertThat(store().count(key, LONG)).isEqualTo(1);
  }
}

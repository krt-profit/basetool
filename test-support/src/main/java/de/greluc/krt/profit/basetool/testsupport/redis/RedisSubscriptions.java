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

package de.greluc.krt.profit.basetool.testsupport.redis;

import static org.awaitility.Awaitility.await;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Waits until a Redis server counts the subscriptions a test made, so that a message the test
 * publishes next reaches them. A listener container that reports itself listening may not have
 * every subscription registered on the server yet.
 */
public final class RedisSubscriptions {

  /** How long the subscriptions may take to go live on the server. */
  private static final Duration WAIT = Duration.ofSeconds(5);

  /** How often the server is asked. */
  private static final Duration POLL = Duration.ofMillis(50);

  private RedisSubscriptions() {}

  /**
   * Waits until the server counts a subscriber on every channel and at least {@code patterns}
   * pattern subscriptions, and fails the test when that takes longer than five seconds.
   *
   * @param server the server, with the credentials of a user that may run {@code PUBSUB}
   * @param channels the channels that must have a subscriber
   * @param patterns the least number of pattern subscriptions the server must count
   */
  public static void awaitLive(
      @NotNull RedisURI server, @NotNull List<String> channels, long patterns) {
    String[] names = channels.toArray(String[]::new);
    RedisClient client = RedisClient.create(server);
    try (StatefulRedisConnection<String, String> connection = client.connect()) {
      RedisCommands<String, String> redis = connection.sync();
      await("the server counts the subscriptions to " + channels)
          .pollDelay(Duration.ZERO)
          .pollInterval(POLL)
          .atMost(WAIT)
          .until(() ->
              redis.pubsubNumpat() >= patterns
                  && redis.pubsubNumsub(names).values().stream()
                      .allMatch(subscribers -> subscribers > 0));
    } finally {
      client.shutdown();
    }
  }
}

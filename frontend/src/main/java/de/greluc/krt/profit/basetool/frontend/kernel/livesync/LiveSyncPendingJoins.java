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

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

/**
 * The subscribes of one socket whose access check still runs, with what the page said about the age
 * of its state (REQ-FE-015). A page that leaves a room and asks for it again meanwhile gets one
 * answer, for the older of its two states.
 */
final class LiveSyncPendingJoins {

  private static final String ATTRIBUTE = "livesync.pendingJoins";

  private final Map<String, Since> sinceByTopic = new HashMap<>();

  /**
   * Finds a socket's pending joins.
   *
   * @param session the socket
   * @return its pending joins
   */
  @NotNull
  static LiveSyncPendingJoins of(@NotNull WebSocketSession session) {
    return (LiveSyncPendingJoins)
        session.getAttributes().computeIfAbsent(ATTRIBUTE, _ -> new LiveSyncPendingJoins());
  }

  /**
   * Notes a subscribe whose access check starts.
   *
   * @param topic the room
   * @param since the age of the page's state
   */
  synchronized void begin(@NotNull LiveSyncTopic topic, @NotNull Since since) {
    sinceByTopic.put(topic.canonical(), since);
  }

  /**
   * Adds a second subscribe to one whose access check still runs.
   *
   * @param topic the room
   * @param since the age of the state the second one names
   * @return {@code false} when no check runs for the room
   */
  synchronized boolean widen(@NotNull LiveSyncTopic topic, @NotNull Since since) {
    return sinceByTopic.computeIfPresent(topic.canonical(), (_, first) -> first.older(since))
        != null;
  }

  /**
   * Drops a subscribe that ends without a join.
   *
   * @param topic the room
   */
  synchronized void abandon(@NotNull LiveSyncTopic topic) {
    sinceByTopic.remove(topic.canonical());
  }

  /**
   * Joins the room of an allowed subscribe. A second subscribe is either part of it or finds the
   * room held.
   *
   * @param topic the room
   * @param join joins the room with the mark of the page's state, {@code null} when unknown
   * @return the age the page named and the room's answer to it
   */
  @NotNull
  synchronized Joined complete(
      @NotNull LiveSyncTopic topic,
      @NotNull Function<@Nullable LiveSyncMark, LiveSyncChangeMemory.Answer> join) {
    Since since = sinceByTopic.getOrDefault(topic.canonical(), Since.UNNAMED);
    LiveSyncChangeMemory.Answer answer = join.apply(since.mark());
    sinceByTopic.remove(topic.canonical());
    return new Joined(since, answer);
  }

  /**
   * A finished join.
   *
   * @param since the age the page named
   * @param answer the room's answer to it
   */
  record Joined(@NotNull Since since, LiveSyncChangeMemory.@NotNull Answer answer) {}

  /**
   * What a page says about the age of its state.
   *
   * @param firstJoin whether the page joins the room for the first time; it reads everything again
   *     after any later join
   * @param mark the mark, or {@code null} when it named none or an unreadable one
   */
  record Since(boolean firstJoin, @Nullable LiveSyncMark mark) {

    /** A page that said nothing. */
    static final Since UNNAMED = new Since(false, null);

    /**
     * Reads a subscribe frame's fields.
     *
     * @param firstJoin the frame's {@code first} field
     * @param raw the frame's {@code since} field, or {@code null} when absent
     * @return what the page said
     */
    @NotNull
    static Since of(boolean firstJoin, @Nullable String raw) {
      return new Since(firstJoin, raw == null ? null : LiveSyncMark.parse(raw));
    }

    /**
     * Joins two statements of one page into the one that is true for both.
     *
     * @param other the other statement
     * @return the older mark, or none when the two cannot be compared
     */
    @NotNull
    Since older(@NotNull Since other) {
      boolean comparable =
          mark != null && other.mark != null && mark.instance().equals(other.mark.instance());
      LiveSyncMark older = null;
      if (comparable) {
        older = mark.ticks() <= other.mark.ticks() ? mark : other.mark;
      }
      return new Since(firstJoin || other.firstJoin, older);
    }
  }
}

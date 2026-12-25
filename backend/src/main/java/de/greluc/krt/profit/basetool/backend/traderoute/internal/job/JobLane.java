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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jetbrains.annotations.NotNull;

/**
 * Runs route jobs on its own threads, at most one per slot, and holds back the ones beyond its
 * slots until its queue is full (REQ-TRADE-042).
 */
final class JobLane {

  private final Rules rules;
  private final ExecutorService threads;
  private final Set<Place> present = new HashSet<>();
  private final List<Place> waiting = new ArrayList<>();
  private int running;
  private int runningOfExchange;

  /**
   * Creates a lane.
   *
   * @param name what its threads are called
   * @param rules whom it takes on and in which order
   */
  JobLane(@NotNull String name, @NotNull Rules rules) {
    this.rules = rules;
    this.threads =
        Executors.newFixedThreadPool(
            rules.slots(), Thread.ofPlatform().daemon().name(name + "-", 1).factory());
  }

  /**
   * Whom a lane takes on and in which order it runs them.
   *
   * @param slots how many jobs run at once
   * @param queue how many wait beside them
   * @param ofExchange how many jobs of the exchange it holds at once
   * @param webFirst whether a waiting job of the web runs before every waiting one of the exchange
   * @param oneEach whether an owner has one job at a time, so that a new one may take the older
   *     one's place before that one is gone
   * @param ofMember how many jobs of a member it holds at once, on every channel together
   */
  record Rules(
      int slots, int queue, int ofExchange, boolean webFirst, boolean oneEach, int ofMember) {}

  /**
   * Takes a job on.
   *
   * @param owner whose job it is
   * @return the job's place, or why it gets none
   */
  @NotNull
  synchronized Answer take(@NotNull JobOwner owner) {
    boolean replaces =
        rules.oneEach() && present.stream().anyMatch(place -> place.owner.equals(owner));
    boolean full = present.size() >= rules.slots() + rules.queue();
    boolean shareUsed =
        owner.channel().isExchange()
            && present.stream().filter(Place::isOfExchange).count() >= rules.ofExchange();
    if (threads.isShutdown()) {
      return Refusal.CLOSED;
    }
    if (!replaces && full) {
      return Refusal.FULL;
    }
    if (!replaces && shareUsed) {
      return Refusal.EXCHANGE_SHARE_USED;
    }
    Place place = new Place(owner);
    present.add(place);
    return place;
  }

  /**
   * Whether a member has as many jobs here as a member may have.
   *
   * @param memberId the member
   * @return {@code true} when the lane takes no further one of the member
   */
  synchronized boolean isMemberAtLimit(@NotNull UUID memberId) {
    return present.stream().filter(place -> place.owner.memberId().equals(memberId)).count()
        >= rules.ofMember();
  }

  /** Interrupts what runs, drops what waits and takes nothing on any more. */
  synchronized void close() {
    waiting.clear();
    present.clear();
    threads.shutdownNow();
  }

  private synchronized void enqueue(@NotNull Place place) {
    waiting.add(positionFor(place), place);
    dispatch();
  }

  private int positionFor(@NotNull Place place) {
    int position = waiting.size();
    if (rules.webFirst() && !place.isOfExchange()) {
      while (position > 0 && waiting.get(position - 1).isOfExchange()) {
        position--;
      }
    }
    return position;
  }

  private synchronized boolean leave(@NotNull Place place) {
    boolean waited = waiting.remove(place);
    if (waited || !place.started) {
      present.remove(place);
    }
    return waited;
  }

  private synchronized int aheadOf(@NotNull Place place) {
    if (place.started) {
      return 0;
    }
    int waits = waiting.indexOf(place);
    return running + (waits < 0 ? positionFor(place) : waits);
  }

  private void dispatch() {
    while (!threads.isShutdown() && running < rules.slots()) {
      Optional<Place> next = waiting.stream().filter(this::hasSlotFor).findFirst();
      if (next.isEmpty()) {
        return;
      }
      Place place = next.get();
      waiting.remove(place);
      place.started = true;
      running++;
      runningOfExchange += place.isOfExchange() ? 1 : 0;
      threads.execute(() -> run(place));
    }
  }

  private boolean hasSlotFor(@NotNull Place place) {
    return !place.isOfExchange() || runningOfExchange < rules.ofExchange();
  }

  private void run(@NotNull Place place) {
    try {
      place.job.run();
    } finally {
      finished(place);
    }
  }

  private synchronized void finished(@NotNull Place place) {
    present.remove(place);
    running--;
    runningOfExchange -= place.isOfExchange() ? 1 : 0;
    dispatch();
  }

  /** What a lane answers to a new job. */
  sealed interface Answer {}

  /** Why a lane takes a job not on. */
  enum Refusal implements Answer {
    /** Every slot and every place to wait is taken. */
    FULL,
    /** The exchange holds as many jobs as it may, although the lane has room for the web. */
    EXCHANGE_SHARE_USED,
    /** The replica shuts down. */
    CLOSED
  }

  /** A job's place in the lane. Its state is guarded by the lane. */
  final class Place implements Answer {

    private final JobOwner owner;
    private Runnable job = () -> {};
    private boolean started;

    private Place(@NotNull JobOwner owner) {
      this.owner = owner;
    }

    /**
     * Runs the job as soon as it is its turn.
     *
     * @param work the job
     */
    void start(@NotNull Runnable work) {
      synchronized (JobLane.this) {
        job = work;
        enqueue(this);
      }
    }

    /**
     * Gives the place up unless its job already runs.
     *
     * @return whether a waiting job was dropped
     */
    boolean giveUp() {
      return leave(this);
    }

    /**
     * Counts the jobs that run or wait before this one.
     *
     * @return their number, 0 once the job has begun
     */
    int ahead() {
      return aheadOf(this);
    }

    private boolean isOfExchange() {
      return owner.channel().isExchange();
    }
  }
}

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

package de.greluc.krt.profit.basetool.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Plays two transactions on PostgreSQL against each other: the first runs a step and stays open,
 * the second starts once the step returned and is seen waiting for a lock before the first commits.
 *
 * <p>Every piece of work runs on its own worker thread, as a signed-in member when a {@link Caller}
 * is given. Close the race after the test.
 */
public final class LockRace implements AutoCloseable {

  /** How long a step may take to reach its lock wait or its end. */
  private static final Duration STEP_TIMEOUT = Duration.ofSeconds(30);

  /**
   * How long a write that waits for a lock may take to be refused: more than a member's write waits
   * even on a slow machine, and less than any general bound.
   */
  private static final Duration REFUSED_WITHIN = Duration.ofSeconds(10);

  /** How often the lock-wait probe asks which sessions are blocked. */
  private static final Duration PROBE_INTERVAL = Duration.ofMillis(20);

  /** The database sessions of the transactions all races hold open, by their process ids. */
  private static final Set<Integer> HELD_SESSIONS = ConcurrentHashMap.newKeySet();

  /** Counts the sessions a held one blocks, directly or through another blocked session. */
  private static final String SESSIONS_BEHIND_THE_HELD_ONES =
      """
      WITH RECURSIVE behind (pid) AS (
        SELECT pid FROM pg_stat_activity
         WHERE datname = current_database() AND pg_blocking_pids(pid) && CAST(? AS int[])
        UNION
        SELECT waiting.pid FROM behind
          JOIN pg_stat_activity waiting ON behind.pid = ANY (pg_blocking_pids(waiting.pid))
      )
      SELECT count(*) FROM behind
      """;

  private final TransactionTemplate transactions;
  private final JdbcTemplate jdbc;
  private final ExecutorService workers = Executors.newFixedThreadPool(2);

  /**
   * Creates a race over the test's transaction manager and database.
   *
   * @param transactions the template that opens the held transaction
   * @param jdbc the template that reads which session blocks which
   */
  public LockRace(@NotNull TransactionTemplate transactions, @NotNull JdbcTemplate jdbc) {
    this.transactions = transactions;
    this.jdbc = jdbc;
  }

  /**
   * A member a piece of work runs as, inside a request that may pin an org unit.
   *
   * @param userId the member's user id, the token's subject
   * @param role the member's role code
   * @param activeUnit the org unit the request pins, or {@code null}
   */
  public record Caller(@NotNull UUID userId, @NotNull String role, @Nullable UUID activeUnit) {

    /**
     * A member whose request pins no org unit.
     *
     * @param userId the member's user id
     * @param role the member's role code
     * @return the caller
     */
    public static @NotNull Caller of(@NotNull UUID userId, @NotNull String role) {
      return new Caller(userId, role, null);
    }
  }

  /**
   * A transaction whose step returned and that waits for {@link #commit()}.
   *
   * @param <T> the step's result
   */
  public static final class Held<T> {

    private final CountDownLatch commit;
    private final Future<T> result;

    private Held(@NotNull CountDownLatch commit, @NotNull Future<T> result) {
      this.commit = commit;
      this.result = result;
    }

    /**
     * Lets the held transaction end and waits for it: it commits, or rolls back when it was held
     * with {@link LockRace#holdRolledBack}.
     *
     * @return the step's result
     * @throws Exception when the step or the commit failed, or did not end in time
     */
    public T commit() throws Exception {
      commit.countDown();
      return finish(result);
    }
  }

  /**
   * Runs a step in a transaction on a worker thread and returns once the step returned, with the
   * transaction still open.
   *
   * @param caller the member the step runs as, or {@code null} for none
   * @param step the step
   * @param <T> the step's result
   * @return the held transaction
   * @throws Exception when the step failed or did not return in time
   */
  public <T> @NotNull Held<T> hold(@Nullable Caller caller, @NotNull Supplier<T> step)
      throws Exception {
    return hold(caller, step, false);
  }

  /**
   * Runs a step in a transaction on a worker thread and returns once the step returned, with the
   * transaction still open; it rolls back once released, so a step that writes shared data, such as
   * a whole P4K APPLY, leaves nothing behind.
   *
   * @param caller the member the step runs as, or {@code null} for none
   * @param step the step
   * @param <T> the step's result
   * @return the held transaction
   * @throws Exception when the step failed or did not return in time
   */
  public <T> @NotNull Held<T> holdRolledBack(@Nullable Caller caller, @NotNull Supplier<T> step)
      throws Exception {
    return hold(caller, step, true);
  }

  /**
   * Runs a step in a held transaction that commits or rolls back once released.
   *
   * @param caller the member the step runs as, or {@code null} for none
   * @param step the step
   * @param rollBack whether the transaction rolls back instead of committing
   * @param <T> the step's result
   * @return the held transaction
   * @throws Exception when the step failed or did not return in time
   */
  private <T> @NotNull Held<T> hold(
      @Nullable Caller caller, @NotNull Supplier<T> step, boolean rollBack) throws Exception {
    CountDownLatch returned = new CountDownLatch(1);
    CountDownLatch commit = new CountDownLatch(1);
    Future<T> result =
        submit(
            caller,
            () ->
                transactions.execute(status -> {
                  Integer session = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
                  HELD_SESSIONS.add(session);
                  try {
                    T value;
                    try {
                      value = step.get();
                    } finally {
                      returned.countDown();
                    }
                    await(commit);
                    if (rollBack) {
                      status.setRollbackOnly();
                    }
                    return value;
                  } finally {
                    HELD_SESSIONS.remove(session);
                  }
                }));
    await(returned);
    if (result.isDone()) {
      finish(result);
    }
    return new Held<>(commit, result);
  }

  /**
   * Starts work on a worker thread.
   *
   * @param caller the member the work runs as, or {@code null} for none
   * @param work the work, which opens its own transaction
   * @param <T> the work's result
   * @return the pending result
   */
  public <T> @NotNull Future<T> start(@Nullable Caller caller, @NotNull Supplier<T> work) {
    return submit(caller, work);
  }

  /**
   * Starts work on a worker thread and returns once one more session than before waits for a held
   * transaction, directly or behind another waiting one; fails the test when the work ends first or
   * no session waits within the step timeout.
   *
   * @param caller the member the work runs as, or {@code null} for none
   * @param work the work, which opens its own transaction
   * @param <T> the work's result
   * @return the pending result
   */
  public <T> @NotNull Future<T> startWaiting(@Nullable Caller caller, @NotNull Supplier<T> work) {
    int waitingBefore = lockWaiters();
    Future<T> result = submit(caller, work);
    Awaitility.await("the second transaction waits for the held one")
        .pollDelay(Duration.ZERO)
        .pollInterval(PROBE_INTERVAL)
        .atMost(STEP_TIMEOUT)
        .until(() -> lockWaiters() > waitingBefore || result.isDone());
    assertThat(result.isDone()).as("the second transaction ended without waiting").isFalse();
    assertThat(lockWaiters())
        .as("the second transaction waits for the held one")
        .isGreaterThan(waitingBefore);
    return result;
  }

  /**
   * Plays two writes against each other that both lock a ship: the first one's transaction locks
   * the ship, the second starts and is seen waiting, then the first runs, commits and lets the
   * second end. Two writes that take their ships in different orders deadlock here.
   *
   * @param ship the ship both need, the first one in id order
   * @param holder the member the first write runs as, or {@code null} for none
   * @param write the write whose transaction holds the ship already
   * @param waiter the member the second write runs as, or {@code null} for none
   * @param other the write that waits, which opens its own transaction
   * @param <T> the second write's result
   * @return the second write's result
   * @throws Exception when a write failed or did not end in time
   */
  public <T> T whileShipIsAwaited(
      @NotNull UUID ship,
      @Nullable Caller holder,
      @NotNull Supplier<?> write,
      @Nullable Caller waiter,
      @NotNull Supplier<T> other)
      throws Exception {
    return whileLockIsAwaited(
        () -> jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", ship),
        holder,
        write,
        waiter,
        other);
  }

  /**
   * Plays two writes against each other that both lock the same row: the first one's transaction
   * takes the lock, the second starts and is seen waiting, then the first runs, commits and lets
   * the second end. Two writes that take their rows in different orders deadlock here.
   *
   * @param lock takes the lock both need, the first one in the order of all writers
   * @param holder the member the first write runs as, or {@code null} for none
   * @param write the write whose transaction holds the lock already
   * @param waiter the member the second write runs as, or {@code null} for none
   * @param other the write that waits, which opens its own transaction
   * @param <T> the second write's result
   * @return the second write's result
   * @throws Exception when a write failed or did not end in time
   */
  public <T> T whileLockIsAwaited(
      @NotNull Runnable lock,
      @Nullable Caller holder,
      @NotNull Supplier<?> write,
      @Nullable Caller waiter,
      @NotNull Supplier<T> other)
      throws Exception {
    Held<Future<T>> held =
        hold(
            holder,
            () -> {
              lock.run();
              Future<T> waiting = startWaiting(waiter, other);
              write.get();
              return waiting;
            });
    return finish(held.commit());
  }

  /**
   * Sends a write while another transaction holds a lock and waits for its answer. Then it frees
   * the lock and lets a write that still waits end, so the test sees what it stored.
   *
   * @param lock takes the lock
   * @param caller the caller the write runs as, or {@code null} for none
   * @param write the write, which opens its own transaction
   * @return the refusal, a timeout when there was no answer in time, or {@code null} when the write
   *     did not wait
   * @throws Exception when the lock could not be held
   */
  public @Nullable Throwable refusalWhileLocked(
      @NotNull Runnable lock, @Nullable Caller caller, @NotNull Supplier<?> write)
      throws Exception {
    Held<Boolean> holder =
        hold(
            null,
            () -> {
              lock.run();
              return true;
            });
    Future<?> sent = start(caller, write);
    Throwable refusal =
        catchThrowable(() -> sent.get(REFUSED_WITHIN.toSeconds(), TimeUnit.SECONDS));
    holder.commit();
    catchThrowable(() -> finish(sent));
    return refusal;
  }

  /**
   * Waits for a worker's result.
   *
   * @param future the worker
   * @param <T> the result
   * @return the result
   * @throws ExecutionException when the worker failed; its cause is the worker's exception
   * @throws InterruptedException when the wait is interrupted
   * @throws TimeoutException when the worker did not finish in time
   */
  public static <T> T finish(@NotNull Future<T> future)
      throws ExecutionException, InterruptedException, TimeoutException {
    return future.get(STEP_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
  }

  /**
   * Makes a random id PostgreSQL sorts before every {@link #highId()}, while Java, which compares
   * ids as signed numbers, sorts it after them.
   *
   * @return the id, its first hexadecimal digit from 0 to 7
   */
  public static @NotNull UUID lowId() {
    UUID random = UUID.randomUUID();
    return new UUID(
        random.getMostSignificantBits() & Long.MAX_VALUE, random.getLeastSignificantBits());
  }

  /**
   * Makes a random id PostgreSQL sorts after every {@link #lowId()}.
   *
   * @return the id, its first hexadecimal digit from 8 to f
   */
  public static @NotNull UUID highId() {
    UUID random = UUID.randomUUID();
    return new UUID(
        random.getMostSignificantBits() | Long.MIN_VALUE, random.getLeastSignificantBits());
  }

  @Override
  public void close() {
    workers.shutdownNow();
  }

  /**
   * Submits work to a worker thread, signed in as the caller.
   *
   * @param caller the member, or {@code null} for none
   * @param work the work
   * @param <T> the result
   * @return the pending result
   */
  private <T> @NotNull Future<T> submit(@Nullable Caller caller, @NotNull Supplier<T> work) {
    return workers.submit(() -> {
      if (caller == null) {
        return work.get();
      }
      MockHttpServletRequest request = new MockHttpServletRequest();
      if (caller.activeUnit() != null) {
        request.addHeader(
            RequestScopeResolver.ACTIVE_ORG_UNIT_HEADER, caller.activeUnit().toString());
      }
      RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
      SecurityContextHolder.getContext()
          .setAuthentication(
              new JwtAuthenticationToken(
                  Jwt.withTokenValue("lock-race")
                      .header("alg", "none")
                      .subject(caller.userId().toString())
                      .build(),
                  List.of(new SimpleGrantedAuthority(Roles.authority(caller.role())))));
      try {
        return work.get();
      } finally {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
      }
    });
  }

  /**
   * Counts the sessions that wait for a transaction a race holds open, so an unrelated session of
   * the test context that waits for a lock does not count.
   *
   * @return the waiting sessions
   */
  private int lockWaiters() {
    String held =
        HELD_SESSIONS.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    Integer count = jdbc.queryForObject(SESSIONS_BEHIND_THE_HELD_ONES, Integer.class, held);
    return count == null ? 0 : count;
  }

  /**
   * Waits for a latch, failing the test when it is not counted down in time.
   *
   * @param latch the latch
   */
  private static void await(@NotNull CountDownLatch latch) {
    try {
      assertThat(latch.await(STEP_TIMEOUT.toSeconds(), TimeUnit.SECONDS))
          .as("step reached in time")
          .isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}

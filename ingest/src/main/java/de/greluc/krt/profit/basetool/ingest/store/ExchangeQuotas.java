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

import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Counts each member's daily exchange writes per client in Redis, under {@code
 * ingest:xch:quota:<client>:<member>:<UTC day>} (REQ-XCH-023). A counter is created with its expiry
 * in one command and lives until the end of the UTC day after its own, so it outlasts its day
 * wherever the gateway's clock stands; every write registers it in the byte budget under that same
 * expiry, which counts it once. A write the byte budget refuses gives its count back. It also
 * counts the public catalogue's daily transfers per network pseudonym (REQ-CATX-017).
 */
@Slf4j
@Component
public class ExchangeQuotas {

  /** The key prefix of a daily counter. */
  static final String PREFIX = "ingest:xch:quota:";

  /** The key prefix of the trade-route job counters. */
  static final String TRADE_ROUTE_PREFIX = "ingest:xch:trq:";

  /** The key prefix of a public catalogue transfer counter. */
  static final String PUBLIC_PREFIX = "ingest:pubcat:";

  /** How long after the start of its day a counter lives. */
  static final Duration TTL = Duration.ofDays(2);

  /**
   * The request attribute holding the counter key a write was counted under, so a refusal that
   * gives the count back takes it from the same day's counter.
   */
  public static final String COUNTED = ExchangeQuotas.class.getName() + ".counted";

  /**
   * The request attribute holding the counts a write added for its further ops beyond the one the
   * limit filter counted, so a refusal that gives the count back gives all of them back.
   */
  public static final String COUNTED_OPS = ExchangeQuotas.class.getName() + ".countedOps";

  /** The answer of {@link #add} when there is no counter to add to. */
  private static final long NO_COUNTER = -1L;

  /** The bytes a counter is budgeted with: its key plus a long's decimal digits. */
  static final int VALUE_BYTES = 20;

  /** The step name of adding to a counter on the conflict counter. */
  static final String STEP_ADD = "quota-add";

  /** The step name of giving counts back on the conflict counter. */
  static final String STEP_TAKE = "quota-take";

  private final StringRedisTemplate redisTemplate;
  private final OptimisticTransactions transactions;
  private final ExchangeBudget budget;
  private final Clock clock;

  /**
   * Creates the quotas on the system clock.
   *
   * @param redisTemplate the Redis access
   * @param transactions runs the counters' read-check-write steps
   * @param budget the byte budget a new counter is registered in
   */
  @Autowired
  public ExchangeQuotas(
      @NotNull StringRedisTemplate redisTemplate,
      @NotNull OptimisticTransactions transactions,
      @NotNull ExchangeBudget budget) {
    this(redisTemplate, transactions, budget, Clock.systemUTC());
  }

  /**
   * Creates the quotas on the given clock.
   *
   * @param redisTemplate the Redis access
   * @param transactions runs the counters' read-check-write steps
   * @param budget the byte budget a new counter is registered in
   * @param clock the time source
   */
  ExchangeQuotas(
      @NotNull StringRedisTemplate redisTemplate,
      @NotNull OptimisticTransactions transactions,
      @NotNull ExchangeBudget budget,
      @NotNull Clock clock) {
    this.redisTemplate = redisTemplate;
    this.transactions = transactions;
    this.budget = budget;
    this.clock = clock;
  }

  /**
   * Counts one write and returns the counter it was counted on and the day's count so far.
   *
   * @param clientId the client
   * @param member the member
   * @return the counter's key and the count including this write
   * @throws ExchangeUnavailableException if Redis cannot count
   */
  public @NotNull Counted countWrite(@NotNull String clientId, @NotNull String member) {
    return countToday(PREFIX, clientId, member, "The write quota cannot be counted.");
  }

  /**
   * Counts one start of a trade-route job of a client for a member (REQ-TXCH-009).
   *
   * @param clientId the client
   * @param member the member
   * @return how many jobs the client started for the member this UTC day, this one included
   * @throws ExchangeUnavailableException when the counter cannot be written
   */
  public long countTradeRouteJob(@NotNull String clientId, @NotNull String member) {
    return countToday(
            TRADE_ROUTE_PREFIX, clientId, member, "The trade-route job cap cannot be counted.")
        .count();
  }

  @NotNull
  private Counted countToday(
      @NotNull String prefix,
      @NotNull String clientId,
      @NotNull String member,
      @NotNull String failure) {
    LocalDate day = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    String key = prefix + clientId + ":" + member + ":" + day;
    Duration ttl = Duration.between(clock.instant(), day.atStartOfDay(ZoneOffset.UTC).plus(TTL));
    try {
      budget.record(clientId, member, key, key.length() + (long) VALUE_BYTES, ttl);
      redisTemplate.opsForValue().setIfAbsent(key, "0", ttl);
      Long count = redisTemplate.opsForValue().increment(key);
      if (count == null) {
        throw new ExchangeUnavailableException(failure, null);
      }
      return new Counted(key, count);
    } catch (ExchangeUnavailableException e) {
      throw e;
    } catch (RuntimeException e) {
      log.warn("Exchange quota count failed: {}", e.getClass().getSimpleName());
      throw new ExchangeUnavailableException(failure, e);
    }
  }

  /**
   * Counts one public catalogue transfer on its day counter, {@code
   * ingest:pubcat:<yyyymmdd>:<domain>:<pseudonym>} (REQ-CATX-017), with {@code INCR} and then
   * {@code EXPIRE}, both on every count, so the counter never outlives its expiry even when a count
   * fails between the two.
   *
   * @param day the UTC day as {@code yyyymmdd}
   * @param domain the catalogue domain
   * @param pseudonym the network's day pseudonym, never an address
   * @param ttl how long the counter lives from now
   * @return the day's count including this transfer
   * @throws ExchangeUnavailableException if Redis cannot count
   */
  public long countPublicTransfer(
      @NotNull String day,
      @NotNull String domain,
      @NotNull String pseudonym,
      @NotNull Duration ttl) {
    String key = PUBLIC_PREFIX + day + ":" + domain + ":" + pseudonym;
    try {
      Long count = redisTemplate.opsForValue().increment(key);
      redisTemplate.expire(key, ttl);
      if (count == null) {
        throw new ExchangeUnavailableException("The public transfer cap cannot be counted.", null);
      }
      return count;
    } catch (ExchangeUnavailableException e) {
      throw e;
    } catch (RuntimeException e) {
      log.warn("Public catalogue transfer count failed: {}", e.getClass().getSimpleName());
      throw new ExchangeUnavailableException("The public transfer cap cannot be counted.", e);
    }
  }

  /**
   * Gives back the count a write was counted with, once: the counter noted on the request as {@link
   * #COUNTED} is decremented and the note removed; a request with no note is left alone.
   *
   * @param request the refused write
   */
  public void refundCounted(@NotNull HttpServletRequest request) {
    if (request.getAttribute(COUNTED) instanceof String key) {
      long ops = request.getAttribute(COUNTED_OPS) instanceof Long extra ? extra : 0L;
      request.removeAttribute(COUNTED);
      request.removeAttribute(COUNTED_OPS);
      refund(key, 1 + ops);
    }
  }

  /**
   * Counts the further ops of a write whose every op counts (REQ-XCH-045) on the counter the limit
   * filter counted the write on, and notes them on the request as {@link #COUNTED_OPS}.
   *
   * @param request the write, counted once by the limit filter
   * @param ops how many further ops to count
   * @return the day's count including them, or {@code -1} when the write was not counted
   * @throws ExchangeUnavailableException if Redis cannot count
   */
  public long countFurtherOps(@NotNull HttpServletRequest request, long ops) {
    if (!(request.getAttribute(COUNTED) instanceof String key)) {
      return -1;
    }
    try {
      long count = add(key, ops);
      if (count == NO_COUNTER) {
        throw new ExchangeUnavailableException("The write quota cannot be counted.", null);
      }
      long noted = request.getAttribute(COUNTED_OPS) instanceof Long extra ? extra : 0L;
      request.setAttribute(COUNTED_OPS, noted + ops);
      return count;
    } catch (ExchangeUnavailableException e) {
      throw e;
    } catch (RuntimeException e) {
      log.warn("Exchange quota count failed: {}", e.getClass().getSimpleName());
      throw new ExchangeUnavailableException("The write quota cannot be counted.", e);
    }
  }

  /**
   * Gives the further ops of a write back, keeping the count of the write itself; best effort.
   *
   * @param request the write whose further ops were counted with {@link #countFurtherOps}
   */
  public void refundFurtherOps(@NotNull HttpServletRequest request) {
    if (request.getAttribute(COUNTED) instanceof String key
        && request.getAttribute(COUNTED_OPS) instanceof Long ops) {
      request.removeAttribute(COUNTED_OPS);
      refund(key, ops);
    }
  }

  /**
   * Gives one write back to the counter it was counted on, for a write refused before it could run;
   * best effort, a failure is logged and the count stays.
   *
   * @param key the counter's key, from {@link Counted#key()}
   */
  public void refund(@NotNull String key) {
    refund(key, 1);
  }

  /**
   * Gives counts back to the counter they were counted on, never below zero; best effort, a failure
   * is logged and the count stays.
   *
   * @param key the counter's key, from {@link Counted#key()}
   * @param counts how many counts to give back
   */
  private void refund(@NotNull String key, long counts) {
    try {
      take(key, counts);
    } catch (RuntimeException e) {
      log.warn("Exchange quota refund failed: {}", e.getClass().getSimpleName());
    }
  }

  /**
   * Adds counts to an existing counter, keeping its expiry, as one optimistic transaction.
   *
   * @param key the counter's key
   * @param counts how many counts to add
   * @return the new count, or {@link #NO_COUNTER} when there is no counter, which is not created
   */
  private long add(@NotNull String key, long counts) {
    return transactions.run(
        STEP_ADD,
        List.of(key),
        () -> {
          Long count = StoredNumbers.parse(redisTemplate.opsForValue().get(key));
          return count == null
              ? OptimisticTransactions.Plan.read(NO_COUNTER)
              : OptimisticTransactions.Plan.write(
                  count + counts, () -> redisTemplate.opsForValue().increment(key, counts));
        });
  }

  /**
   * Takes up to the given counts back from a counter that holds at least one, keeping its expiry
   * and never going below zero, as one optimistic transaction; a missing counter is not created.
   *
   * @param key the counter's key
   * @param counts how many counts to take back
   */
  private void take(@NotNull String key, long counts) {
    transactions.run(
        STEP_TAKE,
        List.of(key),
        () -> {
          Long count = StoredNumbers.parse(redisTemplate.opsForValue().get(key));
          if (count == null || count < 1) {
            return OptimisticTransactions.Plan.read(Boolean.FALSE);
          }
          long taken = Math.min(count, counts);
          return OptimisticTransactions.Plan.write(
              Boolean.TRUE, () -> redisTemplate.opsForValue().decrement(key, taken));
        });
  }

  /**
   * Returns the seconds until the next UTC day, when every daily counter starts over.
   *
   * @return at least one
   */
  public long secondsUntilTomorrow() {
    LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    long tomorrow = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond();
    return Math.max(1L, tomorrow - clock.instant().getEpochSecond());
  }

  /**
   * One counted write.
   *
   * @param key the counter it was counted on
   * @param count the day's count including it
   */
  public record Counted(@NotNull String key, long count) {}
}

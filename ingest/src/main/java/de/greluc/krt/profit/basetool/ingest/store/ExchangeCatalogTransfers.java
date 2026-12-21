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
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Counts each member's daily catalogue transfers per client, domain and variant in Redis
 * (REQ-CATX-014): the first read of a snapshot version on a UTC day is one transfer, every further
 * read of that version that day is free, and a {@code resolve} counts its transfers directly.
 *
 * <p>With {@code <scope>} for {@code <client>:<member>:<domain>:<variant>}, the counter lives under
 * {@code ingest:xch:catq:<scope>:<UTC day>} and the mark of a counted version under {@code
 * ingest:xch:catv:<scope>:<version>:<UTC day>}; both live until the end of the UTC day after their
 * own and are registered in the byte budget. Each count checks the cap and writes in one optimistic
 * transaction, so parallel reads never overshoot it. A counted request is noted on the request as
 * {@link #COUNTED}, and {@link #refund} gives the count back when its answer is not a {@code 200}.
 */
@Slf4j
@Component
public class ExchangeCatalogTransfers {

  /** The key prefix of a daily transfer counter. */
  static final String COUNTER_PREFIX = "ingest:xch:catq:";

  /** The key prefix of the mark of a version counted today. */
  static final String MARK_PREFIX = "ingest:xch:catv:";

  /** How long after the start of its day a counter or a mark lives. */
  static final Duration TTL = Duration.ofDays(2);

  /** The bytes a counter or a mark is budgeted with beyond its key: a long's decimal digits. */
  static final int VALUE_BYTES = 20;

  /** The request attribute holding the {@link Counted} transfers of a request. */
  public static final String COUNTED = ExchangeCatalogTransfers.class.getName() + ".counted";

  /** The value of a version mark. */
  private static final String MARKED = "1";

  /** The step name of counting a version on the conflict counter. */
  static final String STEP_VERSION = "catalog-version";

  /** The step name of counting a resolve on the conflict counter. */
  static final String STEP_RESOLVE = "catalog-resolve";

  /** The step name of giving transfers back on the conflict counter. */
  static final String STEP_REFUND = "catalog-refund";

  private final StringRedisTemplate redisTemplate;
  private final OptimisticTransactions transactions;
  private final ExchangeBudget budget;
  private final Clock clock;

  /**
   * Creates the counters on the system clock.
   *
   * @param redisTemplate the Redis access
   * @param transactions runs the counters' read-check-write steps
   * @param budget the byte budget the counters and marks are registered in
   */
  @Autowired
  public ExchangeCatalogTransfers(
      @NotNull StringRedisTemplate redisTemplate,
      @NotNull OptimisticTransactions transactions,
      @NotNull ExchangeBudget budget) {
    this(redisTemplate, transactions, budget, Clock.systemUTC());
  }

  /**
   * Creates the counters on the given clock.
   *
   * @param redisTemplate the Redis access
   * @param transactions runs the counters' read-check-write steps
   * @param budget the byte budget the counters and marks are registered in
   * @param clock the time source
   */
  ExchangeCatalogTransfers(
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
   * Admits the read of one page of a snapshot version: free when the version was already counted
   * today, counted as one transfer when the cap allows it, and refused otherwise.
   *
   * @param request the read, on which a counted transfer is noted
   * @param scope the client, member, domain and variant counted
   * @param version the snapshot version the page belongs to
   * @param limit the most transfers per day
   * @return {@link Admission#FREE}, {@link Admission#COUNTED} or {@link Admission#EXHAUSTED}
   * @throws ExchangeUnavailableException if Redis cannot count
   */
  public @NotNull Admission admitVersion(
      @NotNull HttpServletRequest request,
      @NotNull Scope scope,
      @NotNull String version,
      int limit) {
    Day day = today();
    String counter = counterKey(scope, day.date());
    String mark = markKey(scope, version, day.date());
    try {
      budget.record(scope.clientId(), scope.member(), counter, bytes(counter), day.ttl());
      Admission admission =
          transactions.run(
              STEP_VERSION,
              List.of(counter, mark),
              () -> planVersion(counter, mark, limit, day.ttl()));
      if (admission == Admission.COUNTED) {
        request.setAttribute(COUNTED, new Counted(scope, counter, mark, 1L));
        budget.record(scope.clientId(), scope.member(), mark, bytes(mark), day.ttl());
      }
      return admission;
    } catch (ExchangeUnavailableException e) {
      throw e;
    } catch (RuntimeException e) {
      log.warn("Exchange catalogue transfer count failed: {}", e.getClass().getSimpleName());
      throw new ExchangeUnavailableException("The catalogue transfers cannot be counted.", e);
    }
  }

  /**
   * Admits a {@code resolve} that counts as the given transfers: counted when they all fit the cap,
   * refused otherwise.
   *
   * @param request the resolve, on which the counted transfers are noted
   * @param scope the client, member, domain and variant counted
   * @param transfers how many transfers the resolve counts as, at least one
   * @param limit the most transfers per day
   * @return {@link Admission#COUNTED} or {@link Admission#EXHAUSTED}
   * @throws ExchangeUnavailableException if Redis cannot count
   */
  public @NotNull Admission admitResolve(
      @NotNull HttpServletRequest request, @NotNull Scope scope, long transfers, int limit) {
    Day day = today();
    String counter = counterKey(scope, day.date());
    try {
      budget.record(scope.clientId(), scope.member(), counter, bytes(counter), day.ttl());
      Admission admission =
          transactions.run(
              STEP_RESOLVE,
              List.of(counter),
              () -> planResolve(counter, transfers, limit, day.ttl()));
      if (admission == Admission.COUNTED) {
        request.setAttribute(COUNTED, new Counted(scope, counter, null, transfers));
      }
      return admission;
    } catch (ExchangeUnavailableException e) {
      throw e;
    } catch (RuntimeException e) {
      log.warn("Exchange catalogue transfer count failed: {}", e.getClass().getSimpleName());
      throw new ExchangeUnavailableException("The catalogue transfers cannot be counted.", e);
    }
  }

  /**
   * Gives back the transfers noted on the request as {@link #COUNTED}, once: the counter is lowered
   * by them, never below zero, and a version's mark is removed, so the next read of the version
   * counts again; best effort, a failure is logged and the count stays.
   *
   * @param request the request whose answer was not a {@code 200}
   */
  public void refund(@NotNull HttpServletRequest request) {
    if (!(request.getAttribute(COUNTED) instanceof Counted counted)) {
      return;
    }
    request.removeAttribute(COUNTED);
    try {
      List<String> keys = new ArrayList<>(List.of(counted.counter()));
      if (counted.mark() != null) {
        keys.add(counted.mark());
      }
      Boolean marked = transactions.run(STEP_REFUND, keys, () -> planRefund(counted));
      if (counted.mark() != null && marked) {
        budget.release(
            counted.scope().clientId(),
            counted.scope().member(),
            counted.mark(),
            bytes(counted.mark()));
      }
    } catch (RuntimeException e) {
      log.warn("Exchange catalogue transfer refund failed: {}", e.getClass().getSimpleName());
    }
  }

  /**
   * Returns the transfers a request counted and still holds, that is, that no refund gave back.
   *
   * @param request the request
   * @return the counted transfers, or {@code null} when the request counted none
   */
  public static @Nullable Counted counted(@NotNull HttpServletRequest request) {
    return request.getAttribute(COUNTED) instanceof Counted counted ? counted : null;
  }

  /**
   * Plans the count of a version read, under the watch of its counter and mark.
   *
   * @param counter the day's counter
   * @param mark the version's mark
   * @param limit the most transfers per day
   * @param ttl the lifetime of a new counter or mark
   * @return the admission and, for a counted one, the writes of the mark and the counter
   */
  private OptimisticTransactions.@NotNull Plan<Admission> planVersion(
      @NotNull String counter, @NotNull String mark, int limit, @NotNull Duration ttl) {
    if (redisTemplate.opsForValue().get(mark) != null) {
      return OptimisticTransactions.Plan.read(Admission.FREE);
    }
    Long count = StoredNumbers.parse(redisTemplate.opsForValue().get(counter));
    if ((count == null ? 0L : count) + 1L > limit) {
      return OptimisticTransactions.Plan.read(Admission.EXHAUSTED);
    }
    return OptimisticTransactions.Plan.write(
        Admission.COUNTED,
        () -> {
          redisTemplate.opsForValue().set(mark, MARKED, ttl);
          add(counter, count, 1L, ttl);
        });
  }

  /**
   * Plans the count of a resolve, under the watch of its counter.
   *
   * @param counter the day's counter
   * @param transfers how many transfers the resolve counts as
   * @param limit the most transfers per day
   * @param ttl the lifetime of a new counter
   * @return the admission and, for a counted one, the write of the counter
   */
  private OptimisticTransactions.@NotNull Plan<Admission> planResolve(
      @NotNull String counter, long transfers, int limit, @NotNull Duration ttl) {
    Long count = StoredNumbers.parse(redisTemplate.opsForValue().get(counter));
    if ((count == null ? 0L : count) + transfers > limit) {
      return OptimisticTransactions.Plan.read(Admission.EXHAUSTED);
    }
    return OptimisticTransactions.Plan.write(
        Admission.COUNTED, () -> add(counter, count, transfers, ttl));
  }

  /**
   * Plans the refund of counted transfers, under the watch of the counter and the mark.
   *
   * @param counted the transfers to give back
   * @return whether a version's mark was removed, and the writes; nothing is written when a
   *     version's mark is gone or the counter holds nothing
   */
  private OptimisticTransactions.@NotNull Plan<Boolean> planRefund(@NotNull Counted counted) {
    String mark = counted.mark();
    if (mark != null && redisTemplate.opsForValue().get(mark) == null) {
      return OptimisticTransactions.Plan.read(Boolean.FALSE);
    }
    Long count = StoredNumbers.parse(redisTemplate.opsForValue().get(counted.counter()));
    long taken = count == null ? 0L : Math.min(count, counted.transfers());
    if (taken < 1 && mark == null) {
      return OptimisticTransactions.Plan.read(Boolean.FALSE);
    }
    return OptimisticTransactions.Plan.write(
        mark != null,
        () -> {
          if (mark != null) {
            redisTemplate.delete(mark);
          }
          if (taken > 0) {
            redisTemplate.opsForValue().decrement(counted.counter(), taken);
          }
        });
  }

  /**
   * Queues the raise of a counter: a missing counter is created with its expiry, an existing one is
   * raised and keeps its expiry.
   *
   * @param counter the counter's key
   * @param count the counter as read, or {@code null} when it is missing or not a number
   * @param transfers how much to add
   * @param ttl the lifetime of a new counter
   */
  private void add(
      @NotNull String counter, @Nullable Long count, long transfers, @NotNull Duration ttl) {
    if (count == null) {
      redisTemplate.opsForValue().set(counter, Long.toString(transfers), ttl);
    } else {
      redisTemplate.opsForValue().increment(counter, transfers);
    }
  }

  /**
   * Returns the current UTC day and how long a key written now lives: until the end of the next UTC
   * day.
   *
   * @return the day and the lifetime
   */
  private @NotNull Day today() {
    LocalDate date = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    return new Day(
        date, Duration.between(clock.instant(), date.atStartOfDay(ZoneOffset.UTC).plus(TTL)));
  }

  /**
   * Returns the key of a day's counter.
   *
   * @param scope the client, member, domain and variant
   * @param date the UTC day
   * @return the key
   */
  static @NotNull String counterKey(@NotNull Scope scope, @NotNull LocalDate date) {
    return COUNTER_PREFIX + scope.path() + ":" + date;
  }

  /**
   * Returns the key of a version's mark on a day.
   *
   * @param scope the client, member, domain and variant
   * @param version the snapshot version
   * @param date the UTC day
   * @return the key
   */
  static @NotNull String markKey(
      @NotNull Scope scope, @NotNull String version, @NotNull LocalDate date) {
    return MARK_PREFIX + scope.path() + ":" + version + ":" + date;
  }

  /**
   * Returns the bytes a counter or a mark is budgeted with.
   *
   * @param key the key
   * @return its length plus {@link #VALUE_BYTES}
   */
  private static long bytes(@NotNull String key) {
    return key.length() + (long) VALUE_BYTES;
  }

  /** How a catalogue request was admitted against the daily transfer cap. */
  public enum Admission {

    /** The version was already counted today; the read costs nothing. */
    FREE,

    /** The request was counted and is noted on the request for a refund. */
    COUNTED,

    /** The request would exceed the cap and was not counted. */
    EXHAUSTED
  }

  /**
   * What a transfer is counted per.
   *
   * @param clientId the registry client id
   * @param member the member's subject
   * @param domain the catalogue domain, such as {@code items}
   * @param variant the snapshot variant, such as {@code member}
   */
  public record Scope(
      @NotNull String clientId,
      @NotNull String member,
      @NotNull String domain,
      @NotNull String variant) {

    /**
     * Returns the scope's part of a key.
     *
     * @return {@code <client>:<member>:<domain>:<variant>}
     */
    @NotNull
    String path() {
      return clientId + ":" + member + ":" + domain + ":" + variant;
    }
  }

  /**
   * Transfers counted for one request.
   *
   * @param scope what they were counted per
   * @param counter the counter they were counted on
   * @param mark the mark of the counted version, or {@code null} for a resolve
   * @param transfers how many were counted
   */
  public record Counted(
      @NotNull Scope scope, @NotNull String counter, @Nullable String mark, long transfers) {}

  /**
   * A UTC day and the lifetime of a key written on it.
   *
   * @param date the day
   * @param ttl how long a key written now lives
   */
  private record Day(@NotNull LocalDate date, @NotNull Duration ttl) {}
}

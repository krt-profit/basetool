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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs a client write that adds something without a natural key once per idempotency key: a repeat
 * gets the first result and writes nothing (REQ-XCH-045, ADR-0503).
 */
@Component
@RequiredArgsConstructor
public class ExchangeKeyedWrites {

  private final ExchangeKeyedWriteRepository repository;
  private final ObjectMapper objectMapper;
  private final Clock clock = Clock.systemUTC();

  /**
   * One write under a key.
   *
   * @param key the client's idempotency key
   * @param operation the operation, part of what the key stands for
   * @param content the parsed request a repeat must equal
   * @param keptType the type of what is kept
   * @param keep reduces a result to what a repeat needs, or to {@code null} to keep nothing
   * @param restore rebuilds the result from what was kept
   * @param <R> the result
   * @param <K> what is kept of it
   */
  record KeyedRequest<R, K>(
      @NotNull String key,
      @NotNull String operation,
      @NotNull Object content,
      @NotNull Class<K> keptType,
      @NotNull Function<R, @Nullable K> keep,
      @NotNull Function<K, R> restore) {}

  /**
   * Runs a write unless the caller's client already ran it under this key for the member. A repeat
   * that arrives while the write still runs waits for it. What is kept commits or rolls back with
   * the write.
   *
   * @param caller the client and member
   * @param request the key and what it stands for
   * @param write the write
   * @param <R> the result
   * @param <K> what is kept of it
   * @return the write's result, or the first one for a repeat
   * @throws ExchangeProblemException {@code 422 IDEMPOTENCY_KEY_REUSED} when the key stands for
   *     another request
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public <R, K> @NotNull R once(
      @NotNull ExchangeCaller caller,
      @NotNull KeyedRequest<R, K> request,
      @NotNull Supplier<@NotNull R> write) {
    repository.lockKey(caller.member(), caller.clientId(), request.key());
    String hash = hashOf(request);
    Optional<ExchangeKeyedWrite> first =
        repository.findByUserIdAndClientIdAndIdempotencyKey(
            caller.member(), caller.clientId(), request.key());
    if (first.isPresent()) {
      if (!first.get().getContentHash().equals(hash)) {
        throw ExchangeProblemException.idempotencyKeyReused();
      }
      return request
          .restore()
          .apply(objectMapper.readValue(first.get().getResult(), request.keptType()));
    }
    R result = write.get();
    K kept = request.keep().apply(result);
    if (kept != null) {
      repository.save(
          ExchangeKeyedWrite.builder()
              .id(UUID.randomUUID())
              .userId(caller.member())
              .clientId(caller.clientId())
              .idempotencyKey(request.key())
              .contentHash(hash)
              .result(objectMapper.writeValueAsString(kept))
              .recordedAt(clock.instant())
              .build());
    }
    return result;
  }

  /**
   * Deletes the writes past their retention.
   *
   * @param cutoff the oldest write still kept
   * @return the number of writes deleted
   */
  @Transactional
  public int purgeRecordedBefore(@NotNull Instant cutoff) {
    return repository.deleteRecordedBefore(cutoff);
  }

  /**
   * Hashes what a key stands for.
   *
   * @param request the request
   * @return the SHA-256 of its operation and content, in lower-case hex
   */
  private @NotNull String hashOf(@NotNull KeyedRequest<?, ?> request) {
    String text = request.operation() + '\n' + objectMapper.writeValueAsString(request.content());
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}

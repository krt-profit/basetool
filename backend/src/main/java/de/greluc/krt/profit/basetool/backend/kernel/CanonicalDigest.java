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

package de.greluc.krt.profit.basetool.backend.kernel;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes the SHA-256 of a value's canonical encoding, the digest a module stores to tell whether
 * a value changed since it last looked (ADR-0447).
 *
 * <p>Every value starts with a one-byte type tag, and every text and list carries its length, so no
 * two different values share an encoding. A record encodes its components in declaration order, so
 * each component enters the digest by construction; a {@link Double} or {@link BigDecimal} is
 * encoded as its plain decimal text without trailing zeros. Numbers are big-endian, texts UTF-8.
 * The encoding is a stored format: changing any byte of it changes every digest stored with it.
 */
public final class CanonicalDigest {

  /** Tags {@code null}. */
  private static final byte NULL = 0;

  /** Tags {@link Boolean#FALSE}. */
  private static final byte FALSE = 1;

  /** Tags {@link Boolean#TRUE}. */
  private static final byte TRUE = 2;

  /** Tags an {@link Integer}, followed by its four bytes. */
  private static final byte INTEGER = 3;

  /** Tags a {@link Long}, followed by its eight bytes. */
  private static final byte LONG = 4;

  /** Tags a {@link Double}, followed by its decimal text. */
  private static final byte DOUBLE = 5;

  /** Tags a {@link BigDecimal}, followed by its decimal text. */
  private static final byte DECIMAL = 6;

  /** Tags a {@link String}, followed by its text. */
  private static final byte TEXT = 7;

  /** Tags a {@link UUID}, followed by its most and least significant eight bytes. */
  private static final byte IDENTIFIER = 8;

  /** Tags an {@link Instant}, followed by its epoch second's eight bytes and its nano's four. */
  private static final byte INSTANT = 9;

  /** Tags an enum constant, followed by its name as text. */
  private static final byte CONSTANT = 10;

  /** Tags a {@link List}, followed by its size's four bytes and its elements in order. */
  private static final byte LIST = 11;

  /** Tags a record, followed by its component count's four bytes and its components in order. */
  private static final byte RECORD = 12;

  /** Tags a {@link Set}, followed by its size's four bytes and its elements' digests, sorted. */
  private static final byte SET = 13;

  /** Tags a {@link Map}, followed by its size's four bytes and its entries' digests, sorted. */
  private static final byte MAP = 14;

  /** Tags a {@link Duration}, followed by its seconds' eight bytes and its nanos' four. */
  private static final byte DURATION = 15;

  /** The accessors of each record type's components in declaration order, resolved once a type. */
  private static final ClassValue<List<Method>> ACCESSORS =
      new ClassValue<>() {
        @Override
        protected List<Method> computeValue(@NotNull Class<?> type) {
          return Arrays.stream(type.getRecordComponents())
              .map(RecordComponent::getAccessor)
              .toList();
        }
      };

  /** The digest the encoding feeds. */
  private final MessageDigest sha256 = sha256();

  /** The big-endian bytes of the number written last. */
  private final ByteBuffer number = ByteBuffer.allocate(Long.BYTES);

  /** Starts an empty encoding. */
  private CanonicalDigest() {}

  /**
   * Computes the digest of a value.
   *
   * <p>The value and everything it holds are {@code null}, a {@link Boolean}, {@link Integer},
   * {@link Long}, {@link Double}, {@link BigDecimal}, {@link String}, {@link UUID}, {@link
   * Instant}, {@link Duration}, an enum constant, a {@link List}, {@link Set} or {@link Map} of
   * these or a public record of these.
   *
   * @param value the value
   * @return the 32-byte SHA-256 digest of its canonical encoding
   * @throws IllegalStateException when the value holds a type the encoding does not know or a
   *     record whose components cannot be read
   * @throws NumberFormatException when the value holds a {@link Double} that is not finite
   */
  public static byte @NotNull [] of(@Nullable Object value) {
    CanonicalDigest encoding = new CanonicalDigest();
    encoding.value(value);
    return encoding.sha256.digest();
  }

  /**
   * Encodes one value with its type tag.
   *
   * @param value the value
   * @throws IllegalStateException when the value holds a type the encoding does not know
   */
  private void value(@Nullable Object value) {
    switch (value) {
      case null -> sha256.update(NULL);
      case Boolean flag -> sha256.update(flag ? TRUE : FALSE);
      case Integer integer -> {
        sha256.update(INTEGER);
        int32(integer);
      }
      case Long longInteger -> {
        sha256.update(LONG);
        int64(longInteger);
      }
      case Double floating -> {
        sha256.update(DOUBLE);
        decimal(BigDecimal.valueOf(floating));
      }
      case BigDecimal decimal -> {
        sha256.update(DECIMAL);
        decimal(decimal);
      }
      case String text -> {
        sha256.update(TEXT);
        text(text);
      }
      case UUID id -> {
        sha256.update(IDENTIFIER);
        int64(id.getMostSignificantBits());
        int64(id.getLeastSignificantBits());
      }
      case Instant instant -> {
        sha256.update(INSTANT);
        int64(instant.getEpochSecond());
        int32(instant.getNano());
      }
      case Duration duration -> {
        sha256.update(DURATION);
        int64(duration.getSeconds());
        int32(duration.getNano());
      }
      case Enum<?> constant -> {
        sha256.update(CONSTANT);
        text(constant.name());
      }
      case List<?> list -> {
        sha256.update(LIST);
        int32(list.size());
        list.forEach(this::value);
      }
      case Set<?> set -> {
        sha256.update(SET);
        unordered(set.stream());
      }
      case Map<?, ?> map -> {
        sha256.update(MAP);
        unordered(
            map.entrySet().stream().map(entry -> Arrays.asList(entry.getKey(), entry.getValue())));
      }
      case Record record -> record(record);
      default ->
          throw new IllegalStateException(
              "No canonical encoding for " + value.getClass().getName());
    }
  }

  /**
   * Encodes values without an order as their count and their digests in ascending order.
   *
   * @param values the values
   */
  private void unordered(@NotNull Stream<?> values) {
    List<byte[]> digests = values.map(CanonicalDigest::of).sorted(Arrays::compareUnsigned).toList();
    int32(digests.size());
    digests.forEach(sha256::update);
  }

  /**
   * Encodes a record as its component count and its components in declaration order.
   *
   * @param record the record
   * @throws IllegalStateException when a component cannot be read, for example of a record that is
   *     not public
   */
  private void record(@NotNull Record record) {
    List<Method> accessors = ACCESSORS.get(record.getClass());
    sha256.update(RECORD);
    int32(accessors.size());
    for (Method accessor : accessors) {
      value(component(accessor, record));
    }
  }

  /**
   * Reads one component of a record.
   *
   * @param accessor the component's accessor
   * @param record the record
   * @return the component's value
   * @throws IllegalStateException when the accessor cannot be called
   */
  private static @Nullable Object component(@NotNull Method accessor, @NotNull Record record) {
    try {
      return accessor.invoke(record);
    } catch (IllegalAccessException | InvocationTargetException e) {
      throw new IllegalStateException("Cannot read " + accessor.getName(), e);
    }
  }

  /**
   * Encodes a decimal as its plain text without trailing zeros.
   *
   * @param decimal the decimal
   */
  private void decimal(@NotNull BigDecimal decimal) {
    text(decimal.stripTrailingZeros().toPlainString());
  }

  /**
   * Encodes a text as its UTF-8 length and bytes.
   *
   * @param text the text
   */
  private void text(@NotNull String text) {
    byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
    int32(utf8.length);
    sha256.update(utf8);
  }

  /**
   * Encodes a number as four big-endian bytes.
   *
   * @param value the number
   */
  private void int32(int value) {
    number.clear();
    number.putInt(value);
    sha256.update(number.array(), 0, Integer.BYTES);
  }

  /**
   * Encodes a number as eight big-endian bytes.
   *
   * @param value the number
   */
  private void int64(long value) {
    number.clear();
    number.putLong(value);
    sha256.update(number.array(), 0, Long.BYTES);
  }

  /**
   * Returns a fresh SHA-256 digest.
   *
   * @return the digest
   * @throws IllegalStateException when the platform lacks SHA-256, which every Java platform
   *     provides
   */
  private static @NotNull MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}

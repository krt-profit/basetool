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

package de.greluc.krt.profit.basetool.technical;

import java.text.Normalizer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shared normalization primitives for inbound free-text fields, used by both the JSON and the
 * form-binding path so identical text reaches the database identically: the length cap, NFC
 * normalization, the full {@link #normalize(String, int, boolean) pipeline} and the {@link
 * #blankToNull(String)} / {@link #trimToNull(String)} collapses.
 */
public final class StringNormalization {

  /**
   * The default free-text length cap of the JSON deserializer and the form editor; a field that
   * declares a larger maximum is capped at that maximum instead ({@link #capFor(int)}).
   */
  public static final int MAX_FREE_TEXT_LENGTH = 8000;

  /** Non-instantiable holder of static normalization helpers. */
  private StringNormalization() {}

  /**
   * The length cap of a field that declares at most {@code declaredMax} characters.
   *
   * @param declaredMax the field's declared maximum length, {@code 0} when it declares none
   * @return {@code declaredMax} when it exceeds {@link #MAX_FREE_TEXT_LENGTH}, else {@link
   *     #MAX_FREE_TEXT_LENGTH}
   */
  @Contract(pure = true)
  public static int capFor(int declaredMax) {
    return Math.max(MAX_FREE_TEXT_LENGTH, declaredMax);
  }

  /**
   * NFC-normalizes an already-trimmed, non-null {@code value} and enforces {@code maxLength}.
   *
   * @param value the already-trimmed, non-null value to canonicalize
   * @param maxLength the inclusive maximum allowed length after normalization
   * @return the NFC-normalized value
   * @throws IllegalArgumentException when the normalized value exceeds {@code maxLength} (HTTP 400)
   */
  public static String normalizeAndCap(String value, int maxLength) {
    String normalized = Normalizer.normalize(value, Normalizer.Form.NFC);
    if (normalized.length() > maxLength) {
      throw new IllegalArgumentException("String exceeds maximum allowed length of " + maxLength);
    }
    return normalized;
  }

  /**
   * Collapses a {@code null} or {@link String#isBlank() blank} string to {@code null}, otherwise
   * returns it unstripped.
   *
   * @param value the candidate value, may be {@code null}
   * @return {@code null} when {@code value} is {@code null} or blank, otherwise {@code value}
   *     unchanged
   */
  @Contract(value = "null -> null", pure = true)
  public static @Nullable String blankToNull(@Nullable String value) {
    return (value == null || value.isBlank()) ? null : value;
  }

  /**
   * Strips leading and trailing Unicode whitespace and collapses a {@code null} or blank result to
   * {@code null}.
   *
   * @param value the candidate value, may be {@code null}
   * @return the stripped value, or {@code null} when {@code value} is {@code null} or blank
   */
  @Contract(value = "null -> null", pure = true)
  public static @Nullable String trimToNull(@Nullable String value) {
    return (value == null || value.isBlank()) ? null : value.strip();
  }

  /**
   * Normalizes an inbound key while preserving an exact optional prefix (REQ-API-024).
   *
   * @param value the raw key
   * @param prefix the literal prefix to recognize before trimming
   * @return the prefixed or ordinary key, or {@code null} for a missing or blank name
   * @throws IllegalArgumentException if the normalized key exceeds the free-text limit
   */
  @Contract(value = "null, _ -> null", pure = true)
  public static @Nullable String normalizePrefixedKey(
      @Nullable String value, @NotNull String prefix) {
    if (value == null) {
      return null;
    }
    int offset = value.startsWith(prefix) ? prefix.length() : 0;
    String name = normalize(value.substring(offset), MAX_FREE_TEXT_LENGTH - offset, true);
    if (name == null || name.isBlank()) {
      return null;
    }
    return offset == 0 ? name : prefix + name;
  }

  /**
   * Full inbound-string pipeline: {@link String#trim()}, optionally ASCII-empty to {@code null},
   * then {@link #normalizeAndCap(String, int)}. A {@code null} input stays {@code null}.
   *
   * @param value the raw inbound value, may be {@code null}
   * @param maxLength the inclusive maximum length enforced after normalization
   * @param emptyAsNull whether a trimmed-empty value collapses to {@code null}
   * @return the trimmed, NFC-normalized, length-checked value, or {@code null}
   * @throws IllegalArgumentException when the normalized value exceeds {@code maxLength} (HTTP 400)
   */
  @Contract(value = "null, _, _ -> null", pure = true)
  public static @Nullable String normalize(
      @Nullable String value, int maxLength, boolean emptyAsNull) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    if (emptyAsNull && trimmed.isEmpty()) {
      return null;
    }
    return normalizeAndCap(trimmed, maxLength);
  }
}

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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.io.InputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

/** Opens a catalogue as a stream of JSON tokens and translates the parser's failures. */
public final class P4kJsonStreams {

  /** Non-instantiable holder of static helpers. */
  private P4kJsonStreams() {}

  /**
   * Opens a parser positioned on the root object.
   *
   * @param objectMapper the mapper whose settings the parser takes
   * @param in the decompressed catalogue
   * @return the parser after {@code START_OBJECT}
   * @throws P4kCatalogueFormatException when the root is not an object
   */
  @NotNull
  public static JsonParser openObject(@NotNull ObjectMapper objectMapper, @NotNull InputStream in) {
    JsonParser parser = objectMapper.createParser(in);
    if (parser.nextToken() != JsonToken.START_OBJECT) {
      parser.close();
      throw new P4kCatalogueFormatException(
          "The upload is not a JSON object.", new IllegalArgumentException("root"));
    }
    return parser;
  }

  /**
   * Binds the value the parser stands on, leaving the parser on its last token; fields the type
   * ignores are skipped without being read into memory.
   *
   * @param objectMapper the mapper that binds the value
   * @param parser the parser on the value's first token
   * @param type the value type
   * @param <T> the value type
   * @return the value, or {@code null} for a JSON {@code null}
   */
  @Nullable
  public static <T> T bind(
      @NotNull ObjectMapper objectMapper, @NotNull JsonParser parser, @NotNull Class<T> type) {
    return objectMapper
        .readerFor(type)
        .without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .readValue(parser);
  }

  /**
   * Translates a Jackson failure. Jackson wraps an exception the stream throws while it binds a
   * record, so the decompressed limit reached mid-record arrives as a cause, not on its own.
   *
   * @param e the failure
   * @return the limit's {@link P4kContentTooLargeException} when it caused the failure, else a
   *     {@link P4kCatalogueFormatException}
   */
  @NotNull
  public static RuntimeException notCatalogue(@NotNull JacksonException e) {
    for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
      if (cause instanceof P4kContentTooLargeException tooLarge) {
        return tooLarge;
      }
    }
    return new P4kCatalogueFormatException("The upload is not catalogue JSON.", e);
  }
}

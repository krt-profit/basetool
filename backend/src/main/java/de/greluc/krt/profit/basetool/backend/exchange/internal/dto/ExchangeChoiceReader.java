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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * Reads a text, an explicit JSON {@code null} and an absent field apart: the first two are a
 * choice, the last is a Java {@code null}.
 *
 * @param <T> the choice, which holds the text or {@code null}
 */
abstract class ExchangeChoiceReader<T> extends StdDeserializer<T> {

  private final Class<T> type;
  private final transient Function<@Nullable String, T> choice;

  /**
   * Creates the reader.
   *
   * @param type the choice's type
   * @param choice builds the choice of a text or of {@code null}
   */
  ExchangeChoiceReader(@NotNull Class<T> type, @NotNull Function<@Nullable String, T> choice) {
    super(type);
    this.type = type;
    this.choice = choice;
  }

  @Override
  public @NotNull T deserialize(
      @NotNull JsonParser parser, @NotNull DeserializationContext context) {
    return parser.hasToken(JsonToken.VALUE_STRING)
        ? choice.apply(parser.getString())
        : type.cast(context.handleUnexpectedToken(type, parser));
  }

  @Override
  public @NotNull T getNullValue(DeserializationContext context) {
    return choice.apply(null);
  }

  @Override
  public @Nullable Object getAbsentValue(DeserializationContext context) {
    return null;
  }
}

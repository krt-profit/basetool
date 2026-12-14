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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.lang.reflect.Type;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Converts the values a correction stores between JSON and the types of the parsed P4K records
 * (REQ-P4K-089): a value is stored in the canonical JSON form of its type, so two equal values
 * have equal text.
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionValues {

  private final ObjectMapper objectMapper;

  /**
   * Resolves what an address reaches in its kind's record class.
   *
   * @param kind a correctable kind
   * @param path the path
   * @param index the list entry, or {@code null}
   * @return the target
   * @throws IllegalArgumentException when the kind is not correctable or the path or index reach
   *     no correctable value
   */
  @NotNull
  P4kRecordPaths.Target target(
      @NotNull P4kKind kind, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    return P4kRecordPaths.target(P4kCorrectableKinds.recordClass(kind), path, index);
  }

  /**
   * Writes a value as JSON.
   *
   * @param value the value, or {@code null}
   * @return the JSON text
   */
  @NotNull
  String write(@Nullable Object value) {
    return objectMapper.writeValueAsString(value);
  }

  /**
   * Reads a value of a type from JSON.
   *
   * @param json the JSON text
   * @param type the type
   * @return the value, {@code null} for JSON {@code null}
   * @throws IllegalArgumentException when the text is no JSON value of the type
   */
  @Nullable
  Object read(@NotNull String json, @NotNull Type type) {
    try {
      return objectMapper.readValue(json, objectMapper.getTypeFactory().constructType(type));
    } catch (JacksonException e) {
      throw new IllegalArgumentException("The value is no JSON value of the field's type.", e);
    }
  }

  /**
   * Brings a JSON value into the canonical form of its type.
   *
   * @param json the JSON text
   * @param type the type
   * @return the canonical JSON text
   * @throws IllegalArgumentException when the text is no JSON value of the type
   */
  @NotNull
  String canonical(@NotNull String json, @NotNull Type type) {
    return write(read(json, type));
  }
}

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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Converts the values a correction stores between JSON and the types of the parsed P4K records
 * (REQ-P4K-091): a value is stored in the canonical JSON form of its type, so two equal values have
 * equal text.
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionValues {

  private final ObjectMapper objectMapper;
  private final Validator validator;

  /**
   * Resolves what an address reaches in its kind's record class.
   *
   * @param kind a correctable kind
   * @param path the path
   * @param index the list entry, or {@code null}
   * @return the target
   * @throws IllegalArgumentException when the kind is not correctable or the path or index reach no
   *     correctable value
   */
  @NotNull
  P4kRecordPaths.Target target(
      @NotNull P4kKind kind, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    return P4kRecordPaths.target(P4kCorrectableKinds.recordClass(kind), path, index);
  }

  /**
   * Reads the value an address reaches in a parsed record, as canonical JSON.
   *
   * @param kind a correctable kind
   * @param record a record of the kind as the export lists it
   * @param path the path
   * @param index the list entry, or {@code null}
   * @return the JSON text, {@code null} when the address reaches nothing in the record
   * @throws IllegalArgumentException when the kind is not correctable or the path or index reach no
   *     correctable value of the kind's records
   */
  @Nullable
  public String readRaw(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index) {
    target(kind, path, index);
    P4kRecordPaths.Located located = P4kRecordPaths.read((Record) record, path, index);
    return located == null ? null : write(located.value());
  }

  /**
   * Brings a value into the canonical JSON of the field an address reaches. A list entry is removed
   * by its index alone, so a path that ends at an entry takes no {@code null}.
   *
   * @param kind a correctable kind
   * @param path the path
   * @param index the list entry, or {@code null}
   * @param json the value as JSON
   * @return the canonical JSON text
   * @throws IllegalArgumentException when the address reaches no correctable value, the text is no
   *     JSON value of the field's type, it is {@code null} at the end of a path to a list entry, or
   *     the import could not store the value, with the field named
   */
  @NotNull
  public String canonicalAt(
      @NotNull P4kKind kind,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index,
      @NotNull String json) {
    P4kRecordPaths.Target target = target(kind, path, index);
    Object value = read(json, target.type());
    if (value == null && index == null && path.endsAtEntry()) {
      throw new IllegalArgumentException("A list entry is removed by its index: " + path.text());
    }
    requireStorable(target, value);
    return write(value);
  }

  /**
   * Checks a value against the constraints of its field and, for a record, of its own fields.
   *
   * @param target what the address reaches
   * @param value the value, or {@code null}
   * @throws IllegalArgumentException when it breaks one, with the field named
   */
  private void requireStorable(P4kRecordPaths.@NotNull Target target, @Nullable Object value) {
    Set<ConstraintViolation<?>> broken = new HashSet<>();
    if (!target.entry()) {
      broken.addAll(validator.validateValue(target.holder(), target.component(), value));
    }
    if (value instanceof Record) {
      broken.addAll(validator.validate(value));
    }
    if (!broken.isEmpty()) {
      throw new IllegalArgumentException(
          broken.stream()
              .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
              .sorted()
              .collect(Collectors.joining("; ")));
    }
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
   * @throws IllegalArgumentException when the text is no JSON value of the type or holds a number
   *     that is not finite, which no column stores
   */
  @Nullable
  Object read(@NotNull String json, @NotNull Type type) {
    Object value;
    try {
      value = objectMapper.readValue(json, objectMapper.getTypeFactory().constructType(type));
    } catch (JacksonException e) {
      throw new IllegalArgumentException("The value is no JSON value of the field's type.", e);
    }
    if (!isFinite(value)) {
      throw new IllegalArgumentException("The value holds a number that is not finite.");
    }
    return value;
  }

  private static boolean isFinite(@Nullable Object value) {
    return switch (value) {
      case Double number -> Double.isFinite(number);
      case List<?> list -> list.stream().allMatch(P4kCorrectionValues::isFinite);
      case Record part ->
          Stream.of(part.getClass().getRecordComponents())
              .allMatch(component -> isFinite(P4kRecordPaths.get(part, component)));
      case null, default -> true;
    };
  }
}

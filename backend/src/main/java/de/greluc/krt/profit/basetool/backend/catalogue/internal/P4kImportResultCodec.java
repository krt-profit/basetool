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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.logging.ParseFailures;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Stores a finished run's result on its job as plain JSON text and reads it back. */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kImportResultCodec {

  private final ObjectMapper objectMapper;

  /**
   * Encodes a result.
   *
   * @param result the result
   * @return its JSON
   */
  @NotNull
  public String encode(@NotNull P4kImportResultDto result) {
    return objectMapper.writeValueAsString(result);
  }

  /**
   * Decodes a stored result; an unparseable one is logged without its content.
   *
   * @param stored the stored JSON, or {@code null}
   * @return the result, or {@code null} for a blank or unparseable value
   */
  @Nullable
  public P4kImportResultDto decode(@Nullable String stored) {
    if (stored == null || stored.isBlank()) {
      return null;
    }
    try {
      return objectMapper.readValue(stored, P4kImportResultDto.class);
    } catch (JacksonException e) {
      log.warn(
          "P4K import job: stored result_json could not be parsed ({})", ParseFailures.describe(e));
      return null;
    }
  }
}

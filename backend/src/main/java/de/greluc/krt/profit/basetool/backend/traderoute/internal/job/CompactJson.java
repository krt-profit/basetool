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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Writes a value as compressed JSON text and reads it back. */
@Slf4j
final class CompactJson {

  private CompactJson() {}

  /**
   * Writes a value.
   *
   * @param json the mapper
   * @param value the value
   * @return its compressed JSON in Base64
   */
  @NotNull
  static String write(@NotNull JsonMapper json, @NotNull Object value) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (GZIPOutputStream compressed = new GZIPOutputStream(bytes)) {
      compressed.write(json.writeValueAsBytes(value));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return Base64.getEncoder().encodeToString(bytes.toByteArray());
  }

  /**
   * Reads a value.
   *
   * @param json the mapper
   * @param text what {@link #write} returned
   * @param type the value's type
   * @param <T> the value's type
   * @return the value, or nothing when the text holds none
   */
  @NotNull
  static <T> Optional<T> read(
      @NotNull JsonMapper json, @NotNull String text, @NotNull Class<T> type) {
    try (GZIPInputStream compressed =
        new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(text)))) {
      return Optional.of(json.readValue(compressed, type));
    } catch (IOException | IllegalArgumentException | JacksonException e) {
      log.warn("A stored {} cannot be read and counts as gone.", type.getSimpleName(), e);
      return Optional.empty();
    }
  }
}

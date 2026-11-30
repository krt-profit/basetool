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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses;
import java.io.IOException;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Admits an uploaded blueprint export to a backend import preview, for the member's own import and
 * the admin's import on a member's behalf alike: an empty or oversized upload is refused before a
 * byte of it is read.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BlueprintExportUploadGate {

  /**
   * Inclusive upper bound on a relayed blueprint-export upload, matching the backend parser's own
   * cap ({@code BlueprintExportParser#MAX_IMPORT_BYTES}). A real export is well under 1 MB.
   */
  static final long MAX_EXPORT_BYTES = 8L * 1024 * 1024;

  /** The message of an empty upload. */
  static final String EMPTY_KEY = "personalInventory.blueprints.import.error.empty";

  /** The message of an upload above {@link #MAX_EXPORT_BYTES}. */
  static final String TOO_LARGE_KEY = "personalInventory.blueprints.import.error.tooLarge";

  /** The problem code of an empty upload, as the frontend answers any {@code 400}. */
  private static final String CODE_VALIDATION_FAILED = "VALIDATION_FAILED";

  /** The problem code of an oversized upload, as the frontend answers any {@code 413}. */
  private static final String CODE_UPLOAD_TOO_LARGE = "UPLOAD_TOO_LARGE";

  /** The file name relayed when the browser sent none. */
  private static final String DEFAULT_FILENAME = "blueprints.json";

  /** Resolves the localised refusals this gate decides itself. */
  private final MessageSource messageSource;

  /**
   * Relays an uploaded blueprint export to a backend import preview and returns its answer.
   *
   * <p>An empty upload ({@code 400}) and one above {@link #MAX_EXPORT_BYTES} ({@code 413}) are
   * refused unread as {@code application/problem+json} with a localised {@code detail}; a backend
   * refusal is relayed with its status, code and detail.
   *
   * @param file the uploaded blueprint export JSON
   * @param operation names the relay in the log
   * @param preview sends the file name and the bytes to the backend preview endpoint
   * @return the preview, or the refusal
   * @throws ResponseStatusException 500 when the upload cannot be read
   */
  public @NotNull ResponseEntity<Object> relayPreview(
      @NotNull MultipartFile file, String operation, BiFunction<String, byte[], Object> preview) {
    if (file.isEmpty()) {
      return BackendErrorResponses.problem(
          HttpStatus.BAD_REQUEST, CODE_VALIDATION_FAILED, message(EMPTY_KEY));
    }
    if (file.getSize() > MAX_EXPORT_BYTES) {
      log.warn(
          "{}: upload of {} bytes refused, the cap is {} bytes",
          operation,
          file.getSize(),
          MAX_EXPORT_BYTES);
      return BackendErrorResponses.problem(
          HttpStatus.CONTENT_TOO_LARGE, CODE_UPLOAD_TOO_LARGE, message(TOO_LARGE_KEY));
    }
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      log.error("{}: the upload could not be read", operation, e);
      throw new ResponseStatusException(
          HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred during import preview.");
    }
    String filename =
        file.getOriginalFilename() != null ? file.getOriginalFilename() : DEFAULT_FILENAME;
    return BackendErrorResponses.relay(
        log, operation, () -> ResponseEntity.ok(preview.apply(filename, bytes)));
  }

  /**
   * Resolves a message of this gate in the caller's locale.
   *
   * @param key the message key
   * @return the localised text, or the key when it is missing
   */
  private @NotNull String message(@NotNull String key) {
    return messageSource.getMessage(key, null, key, LocaleContextHolder.getLocale());
  }
}

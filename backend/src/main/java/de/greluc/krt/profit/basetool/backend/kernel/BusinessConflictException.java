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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Thrown when a request collides with the current system state in a way that is neither a duplicate
 * ({@link DuplicateEntityException}) nor a referential-integrity block ({@link
 * EntityInUseException}).
 *
 * <p>Mapped to HTTP {@code 409} with the code {@code BUSINESS_CONFLICT}.
 */
public final class BusinessConflictException extends AppException {

  private final @Unmodifiable List<String> messageArguments;

  /**
   * Creates a {@code BusinessConflictException} with a human-readable description of the conflict.
   * The message is forwarded verbatim as the RFC&nbsp;7807 {@code detail}.
   *
   * @param message description of the conflicting state, suitable for the client response
   */
  public BusinessConflictException(String message) {
    this(message, List.of());
  }

  /**
   * Creates a {@code BusinessConflictException} whose localized text names values.
   *
   * @param messageKey the i18n key of the text
   * @param messageArguments the values in the order of the text's placeholders
   */
  public BusinessConflictException(
      @NotNull String messageKey, @NotNull List<String> messageArguments) {
    super(AppExceptionKind.BUSINESS_CONFLICT, messageKey);
    this.messageArguments = List.copyOf(messageArguments);
  }

  /**
   * Creates a {@code BusinessConflictException} that wraps a lower-level cause. The {@code cause}
   * is preserved for server-side logging; only {@code message} reaches the client.
   *
   * @param message description of the conflicting state, suitable for the client response
   * @param cause underlying failure that surfaced the conflict
   */
  public BusinessConflictException(String message, Throwable cause) {
    super(AppExceptionKind.BUSINESS_CONFLICT, message, cause);
    this.messageArguments = List.of();
  }

  @Override
  public @NotNull @Unmodifiable List<String> messageArguments() {
    return messageArguments;
  }
}

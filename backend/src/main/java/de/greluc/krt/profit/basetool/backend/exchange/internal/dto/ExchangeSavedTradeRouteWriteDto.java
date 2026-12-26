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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** The bodies and answers of the saved-route writes of a client (REQ-TXCH-017). */
public final class ExchangeSavedTradeRouteWriteDto {

  private static final int MAX_NAME = 80;
  private static final int MAX_NOTE = 500;

  private ExchangeSavedTradeRouteWriteDto() {}

  /**
   * Saves a route a job of the client found.
   *
   * @param jobId the job
   * @param routeIndex the route's index in its result
   * @param name the name
   * @param note the note, or {@code null}
   */
  public record ExchangeSavedTradeRouteCreateDto(
      @NotNull UUID jobId,
      @NotNull @Min(0) Integer routeIndex,
      @NotBlank @Size(max = MAX_NAME) String name,
      @Nullable @Size(max = MAX_NOTE) String note) {}

  /**
   * Replaces the name and the note.
   *
   * @param name the new name
   * @param note the new note, or {@code null} for none
   * @param labelVersion the counter the client last read
   */
  public record ExchangeSavedTradeRouteLabelDto(
      @NotBlank @Size(max = MAX_NAME) String name,
      @Nullable @Size(max = MAX_NOTE) String note,
      @NotNull @Min(0) Long labelVersion) {}

  /**
   * Replaces the content by a route a job of the client found.
   *
   * @param jobId the job
   * @param routeIndex the route's index in its result
   * @param contentVersion the counter the client last read
   */
  public record ExchangeSavedTradeRouteContentDto(
      @NotNull UUID jobId,
      @NotNull @Min(0) Integer routeIndex,
      @NotNull @Min(0) Long contentVersion) {}

  /**
   * Deletes a saved route.
   *
   * @param contentVersion the counter the client last read
   */
  public record ExchangeSavedTradeRouteDeleteDto(@NotNull @Min(0) Long contentVersion) {}

  /**
   * A saved route after a write.
   *
   * @param id its id
   * @param labelVersion the counter of name and note
   * @param contentVersion the counter of its content
   */
  public record ExchangeSavedTradeRouteWrittenDto(
      @NotNull UUID id, long labelVersion, long contentVersion) {}

  /**
   * A deleted saved route.
   *
   * @param id the id it had
   */
  public record ExchangeSavedTradeRouteDeletedDto(@NotNull UUID id) {}
}

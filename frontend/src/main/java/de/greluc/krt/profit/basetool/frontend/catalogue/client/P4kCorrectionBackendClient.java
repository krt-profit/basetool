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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionChangeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionCreateRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the P4K corrections (REQ-P4K-093) over {@link BackendApiClient}: lists,
 * reads, creates, changes and lifts them.
 */
@Service
@RequiredArgsConstructor
public class P4kCorrectionBackendClient {

  /** The corrections base path. */
  private static final String BASE = "/api/v1/catalog/admin/import/p4k/corrections";

  /** The filter and paging query of the list; an empty filter matches everything. */
  private static final String LIST_QUERY =
      "?lifted={lifted}&source={source}&kind={kind}&recordGuid={recordGuid}"
          + "&fieldPath={fieldPath}&page={page}&size={size}";

  private static final ParameterizedTypeReference<PageResponse<P4kCorrectionDto>> PAGE =
      new ParameterizedTypeReference<>() {};

  private final BackendApiClient backendApiClient;

  /**
   * The filters of the corrections list.
   *
   * @param lifted {@code true} for the lifted corrections, else the live ones
   * @param source {@code CURATOR}, {@code SCMDB} or {@code null} for both
   * @param kind the kind, or {@code null} for every kind
   * @param recordGuid the record GUID, or {@code null} for every record
   * @param fieldPath the exact field path, or {@code null} for every path
   */
  public record Filter(
      boolean lifted,
      @Nullable String source,
      @Nullable String kind,
      @Nullable UUID recordGuid,
      @Nullable String fieldPath) {}

  /**
   * Reads one page of the corrections that match a filter.
   *
   * @param filter the filter
   * @param page zero-based page index
   * @param size page size
   * @return the page, or {@code null} when the backend sent no body
   */
  @Nullable
  public PageResponse<P4kCorrectionDto> page(@NotNull Filter filter, int page, int size) {
    return backendApiClient.get(
        BASE + LIST_QUERY,
        PAGE,
        filter.lifted(),
        orEmpty(filter.source()),
        orEmpty(filter.kind()),
        filter.recordGuid() == null ? "" : filter.recordGuid().toString(),
        orEmpty(filter.fieldPath()),
        page,
        size);
  }

  /**
   * Reads one correction with its reason history.
   *
   * @param id the correction
   * @return the correction, or {@code null} when the backend sent no body
   */
  @Nullable
  public P4kCorrectionDto get(@NotNull UUID id) {
    return backendApiClient.get(BASE + "/{id}", P4kCorrectionDto.class, id);
  }

  /**
   * Creates a curator's correction.
   *
   * @param request the address, value, reasons and evidence
   * @return the new correction, or {@code null} when the backend sent no body
   */
  @Nullable
  public P4kCorrectionDto create(@NotNull P4kCorrectionCreateRequest request) {
    return backendApiClient.post(BASE, request, P4kCorrectionDto.class);
  }

  /**
   * Changes a live curator's correction.
   *
   * @param id the correction
   * @param request the new value, reasons and evidence and the version the curator saw
   * @return the changed correction, or {@code null} when the backend sent no body
   */
  @Nullable
  public P4kCorrectionDto change(@NotNull UUID id, @NotNull P4kCorrectionChangeRequest request) {
    return backendApiClient.put(BASE + "/{id}", request, P4kCorrectionDto.class, id);
  }

  /**
   * Lifts a live curator's correction.
   *
   * @param id the correction
   * @param version the version the curator saw
   * @return the lifted correction, or {@code null} when the backend sent no body
   */
  @Nullable
  public P4kCorrectionDto lift(@NotNull UUID id, long version) {
    return backendApiClient.delete(
        BASE + "/{id}?version={version}", P4kCorrectionDto.class, id, version);
  }

  private static String orEmpty(@Nullable String value) {
    return Objects.requireNonNullElse(value, "");
  }
}

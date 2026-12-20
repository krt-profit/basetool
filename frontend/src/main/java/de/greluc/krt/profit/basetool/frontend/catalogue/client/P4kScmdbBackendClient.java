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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbDisableDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbDisableRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbStateDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the scmdb correction sync of the P4K corrections page (REQ-P4K-097,
 * REQ-P4K-099) over {@link BackendApiClient}.
 */
@Service
@RequiredArgsConstructor
public class P4kScmdbBackendClient {

  /** The scmdb base path. */
  private static final String BASE = "/api/v1/catalog/admin/import/p4k/scmdb";

  private final BackendApiClient backendApiClient;

  /**
   * Reads the applied scmdb set, the last read, the live scmdb corrections and the disables.
   *
   * @return the state, or {@code null} when the backend sent no body
   */
  @Nullable
  public ScmdbStateDto state() {
    return backendApiClient.get(BASE, ScmdbStateDto.class);
  }

  /**
   * Reads scmdb's correction set for the build of the last applied P4K import now.
   *
   * @return the state after the read, or {@code null} when the backend sent no body
   */
  @Nullable
  public ScmdbStateDto read() {
    return backendApiClient.post(BASE + "/read", null, ScmdbStateDto.class);
  }

  /**
   * Disables the address of a live scmdb correction, which lifts the correction at once.
   *
   * @param request the correction, the version the curator saw and the reason
   * @return the new disable, or {@code null} when the backend sent no body
   */
  @Nullable
  public ScmdbDisableDto disable(@NotNull ScmdbDisableRequest request) {
    return backendApiClient.post(BASE + "/disables", request, ScmdbDisableDto.class);
  }

  /**
   * Enables a disabled scmdb address again, so the next APPLY remakes its correction.
   *
   * @param disableId the disable
   * @param version the disable version the curator saw
   */
  public void enable(@NotNull UUID disableId, long version) {
    backendApiClient.delete(
        BASE + "/disables/{id}?version={version}", Void.class, disableId, version);
  }
}

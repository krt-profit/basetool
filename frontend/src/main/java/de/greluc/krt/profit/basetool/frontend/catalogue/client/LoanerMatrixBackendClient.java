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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the page „Loaner-Matrix": the reads and revisions of the RSI loaner
 * article and "read now" (REQ-HANGAR-025, REQ-HANGAR-026).
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixBackendClient {

  private static final String LOANER_MATRIX_URI = "/api/v1/catalog/admin/loaner-matrix";

  /** The backend seam every loaner matrix call goes through. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads the last read, the next scheduled read and the kept revisions.
   *
   * @return the tab „Revisionen", or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixOverviewDto overview() {
    return backendApiClient.get(LOANER_MATRIX_URI, LoanerMatrixOverviewDto.class);
  }

  /**
   * Reads the RSI loaner article at once; the backend answers {@code 409} while a sync runs.
   *
   * @return what the read came to, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixReadResultDto readNow() {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/read", null, LoanerMatrixReadResultDto.class);
  }
}

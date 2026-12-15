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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * A curator's disable of the address of a live scmdb correction (REQ-P4K-099), relayed to the
 * backend.
 *
 * @param correctionId the live scmdb correction
 * @param version the correction version the curator saw
 * @param reason why the address is disabled, one line of at most {@value #REASON_MAX_LENGTH}
 *     characters
 */
@DtoMirror
public record ScmdbDisableRequest(
    @NotNull UUID correctionId,
    @NotNull Long version,
    @NotBlank @Size(max = ScmdbDisableRequest.REASON_MAX_LENGTH) String reason) {

  /** The longest disable reason in characters, as the backend accepts it. */
  public static final int REASON_MAX_LENGTH = 300;
}

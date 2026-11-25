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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of what one "read now" of the RSI loaner article came to (REQ-HANGAR-025).
 *
 * @param outcome {@code NEW_REVISION}, {@code UNCHANGED}, {@code RESHAPED} or {@code FAILED}
 * @param revisionId the revision the read kept or confirmed, or {@code null}
 * @param stamp that revision's "Last Updated" line, or {@code null}
 * @param rows that revision's row count, {@code 0} without a revision
 */
@DtoMirror
public record LoanerMatrixReadResultDto(
    @BackendEnumAsString String outcome,
    @Nullable UUID revisionId,
    @Nullable String stamp,
    int rows) {}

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
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of one kept revision of the RSI loaner article (REQ-HANGAR-026).
 *
 * @param id the revision
 * @param stamp the "Last Updated" line as plain text, or {@code null}
 * @param articleUpdatedAt the article's {@code updated_at} when the revision was first read
 * @param firstReadAt when a read first returned the revision's content
 * @param lastReadAt when a read last confirmed it
 * @param rowCount the number of table rows below the header
 */
@DtoMirror
public record LoanerMatrixRevisionDto(
    UUID id,
    @Nullable String stamp,
    Instant articleUpdatedAt,
    Instant firstReadAt,
    Instant lastReadAt,
    int rowCount) {}

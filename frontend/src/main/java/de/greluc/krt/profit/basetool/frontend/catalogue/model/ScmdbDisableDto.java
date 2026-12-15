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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the backend {@code ScmdbDisableDto}: one disabled scmdb address (REQ-P4K-099).
 * Ids, enums and timestamps are carried as strings.
 *
 * @param id the disable id
 * @param version the version an enable echoes
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path
 * @param expectedValue the value scmdb named when the address was disabled, as JSON
 * @param reason why the address is disabled
 * @param disabledAt ISO-8601 instant it was disabled
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record ScmdbDisableDto(
    String id,
    long version,
    @BackendEnumAsString String kind,
    String recordGuid,
    String fieldPath,
    String expectedValue,
    String reason,
    String disabledAt) {}

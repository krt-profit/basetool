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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The address, latest raw value and explanation of a member-visible correction.
 *
 * @param exportPath the p4kx field path
 * @param index the list position, or null for a field
 * @param raw the scalar value as text, with JSON null written as {@code null}
 * @param reasonDe the curator's German reason, absent for scmdb
 * @param reasonEn the English reason or scmdb note, absent when scmdb supplies none
 * @param source the origin of the correction
 * @param blueprintId the local recipe id for blueprint markers, otherwise null
 */
public record CatalogueCorrectionMarkerDto(
    @NotNull String exportPath,
    @Nullable Integer index,
    @NotNull String raw,
    @Nullable String reasonDe,
    @Nullable String reasonEn,
    @NotNull CatalogueCorrection.Source source,
    @Nullable UUID blueprintId) {}

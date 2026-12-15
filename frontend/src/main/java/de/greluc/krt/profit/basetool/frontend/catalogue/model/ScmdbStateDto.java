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
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code ScmdbStateDto}: the scmdb panel of the P4K import page
 * (REQ-P4K-097, REQ-P4K-099). Enums and timestamps are carried as strings.
 *
 * @param setVersion the applied set's build as scmdb names it, {@code null} before the first set
 * @param setReadAt ISO-8601 instant the applied set was read, or {@code null}
 * @param blueprintRecords the applied set's blueprint entries
 * @param blueprintPools the applied set's pool entries, counted only
 * @param entities the applied set's entity entries
 * @param contracts the applied set's contract entries, counted only
 * @param buildChangeNumber the P4 change number the last read looked for, or {@code null}
 * @param lastAttemptAt ISO-8601 instant the last read ran, or {@code null}
 * @param lastOutcome {@code READ}, {@code UNCHANGED}, {@code NO_FILE_FOR_BUILD}, {@code FAILED} or
 *     {@code null} before the first read
 * @param lastSuccessAt ISO-8601 instant a read last reached scmdb and decoded its file, or {@code
 *     null}
 * @param mismatchSince ISO-8601 instant since which the applied set is not the build's, {@code
 *     null} while it is
 * @param corrections the live scmdb corrections, oldest first
 * @param disables the disabled addresses, oldest first
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record ScmdbStateDto(
    @Nullable String setVersion,
    @Nullable String setReadAt,
    int blueprintRecords,
    int blueprintPools,
    int entities,
    int contracts,
    @Nullable Long buildChangeNumber,
    @Nullable String lastAttemptAt,
    @Nullable @BackendEnumAsString String lastOutcome,
    @Nullable String lastSuccessAt,
    @Nullable String mismatchSince,
    List<P4kCorrectionDto> corrections,
    List<ScmdbDisableDto> disables) {}

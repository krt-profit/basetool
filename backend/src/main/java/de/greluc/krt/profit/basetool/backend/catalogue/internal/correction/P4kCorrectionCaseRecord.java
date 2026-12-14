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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The record of a correction's review case and its report row (REQ-P4K-094): the corrected record
 * under the case GUID, so the review list finds the row by the case's GUID.
 *
 * @param caseGuid the case GUID
 * @param corrected the record the correction addresses
 */
record P4kCorrectionCaseRecord(@NotNull UUID caseGuid, @NotNull P4kRecord corrected)
    implements P4kRecord {

  @Override
  public @NotNull String guid() {
    return caseGuid.toString();
  }

  @Override
  public @Nullable String className() {
    return corrected.className();
  }

  @Override
  public @Nullable String recordPath() {
    return corrected.recordPath();
  }

  @Override
  public @NotNull P4kValueOrigin identityOrigin() {
    return corrected.identityOrigin();
  }

  @Override
  public @Nullable P4kLocalisedText name() {
    return corrected.name();
  }

  @Override
  public @Nullable String reportName() {
    return corrected.reportName();
  }
}

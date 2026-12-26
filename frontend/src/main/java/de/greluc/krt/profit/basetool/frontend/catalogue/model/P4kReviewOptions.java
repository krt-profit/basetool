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
import java.util.List;

/**
 * Evaluated candidates for an open P4K review case.
 *
 * @param readiness whether the case offers a change or needs more evidence
 * @param contextPath the display path of the subject within its catalogue
 * @param candidates the available targets and their evidence
 * @param storagePlace the storage place of the subject, or {@code null}
 */
@DtoMirror
public record P4kReviewOptions(
    @BackendEnumAsString String readiness,
    String contextPath,
    List<P4kReviewCandidate> candidates,
    P4kReviewStoragePlace storagePlace) {}

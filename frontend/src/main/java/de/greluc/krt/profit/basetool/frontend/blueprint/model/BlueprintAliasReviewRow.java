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

package de.greluc.krt.profit.basetool.frontend.blueprint.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One pending proposal for an import name.
 *
 * @param id proposal identifier
 * @param version displayed decision version
 * @param externalName spelling found in the import
 * @param productKey proposed catalogue key
 * @param productName proposed product's display name
 * @param proposerId proposer's account, when known
 * @param proposerHandle proposer's display handle, when available
 * @param memberCount members using the proposed mapping
 */
@DtoMirror
public record BlueprintAliasReviewRow(
    UUID id,
    long version,
    String externalName,
    String productKey,
    String productName,
    @Nullable UUID proposerId,
    @Nullable String proposerHandle,
    long memberCount) {}

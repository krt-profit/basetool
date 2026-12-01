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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One pending personal mapping in the catalogue review queue.
 *
 * @param id proposal identifier
 * @param version optimistic lock for the decision
 * @param externalName imported spelling
 * @param productKey proposed catalogue key
 * @param productName proposed product display name
 * @param proposerId account that made the choice, if available
 * @param proposerHandle proposer's display handle, if available
 * @param memberCount number of members with this personal name and product pair
 */
public record BlueprintAliasReviewRow(
    UUID id,
    long version,
    String externalName,
    String productKey,
    String productName,
    @Nullable UUID proposerId,
    @Nullable String proposerHandle,
    long memberCount) {}

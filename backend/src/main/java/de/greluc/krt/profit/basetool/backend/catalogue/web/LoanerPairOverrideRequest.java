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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairSetting;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * An administrator's setting of one loaner pair (REQ-HANGAR-038).
 *
 * @param shipTypeId the granting type
 * @param loanerTypeId the loaner type
 * @param setting the setting; {@code AUTOMATIC} clears the override
 * @param version the pair's counter the administrator last saw, {@code null} for a pair the page
 *     showed as never set
 */
public record LoanerPairOverrideRequest(
    @NotNull UUID shipTypeId,
    @NotNull UUID loanerTypeId,
    @NotNull LoanerPairSetting setting,
    @Nullable Long version) {}

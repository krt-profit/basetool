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
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of a pair override after a write (REQ-HANGAR-038, REQ-HANGAR-040).
 *
 * @param shipTypeId the granting type
 * @param loanerTypeId the loaner type
 * @param setting the pair's setting now
 * @param version the pair's counter now, {@code null} for a pair never set
 * @param effect what the write did to the members' loaners
 */
@DtoMirror
public record LoanerPairWriteResultDto(
    UUID shipTypeId,
    UUID loanerTypeId,
    LoanerPairSetting setting,
    @Nullable Long version,
    LoanerEffectDto effect) {}

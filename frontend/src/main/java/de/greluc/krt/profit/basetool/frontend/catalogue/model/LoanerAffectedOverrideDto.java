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

/**
 * Frontend mirror of a pair override a row of the waiting revision's diff box affects
 * (REQ-HANGAR-033, REQ-HANGAR-038).
 *
 * @param shipType the granting type of the overridden pair
 * @param loanerType the loaner type of the overridden pair
 * @param setting the override: a *Grant* an added row covers or a *Do not grant* a dropped row
 *     takes with it
 */
@DtoMirror
public record LoanerAffectedOverrideDto(
    LoanerTypeDto shipType, LoanerTypeDto loanerType, LoanerPairSetting setting) {}

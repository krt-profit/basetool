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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import org.jetbrains.annotations.NotNull;

/**
 * The layered rules of a contract (REQ-CATX-021).
 *
 * @param canBeShared whether the contract can be shared
 * @param illegal whether the contract is illegal
 * @param onceOnly whether it can be completed once only
 * @param maxPlayersPerInstance the most players per instance
 * @param availableInPrison whether the contract is offered in prison
 * @param canReacceptAfterAbandoning whether it can be accepted again after abandoning
 * @param canReacceptAfterFailing whether it can be accepted again after failing
 * @param hideInMobiGlas whether the contract is hidden in the mobiGlas
 */
public record ExchangeCatalogContractRulesDto(
    @NotNull ExchangeCatalogContractFlagDto canBeShared,
    @NotNull ExchangeCatalogContractFlagDto illegal,
    @NotNull ExchangeCatalogContractFlagDto onceOnly,
    @NotNull ExchangeCatalogContractCountDto maxPlayersPerInstance,
    @NotNull ExchangeCatalogContractFlagDto availableInPrison,
    @NotNull ExchangeCatalogContractFlagDto canReacceptAfterAbandoning,
    @NotNull ExchangeCatalogContractFlagDto canReacceptAfterFailing,
    @NotNull ExchangeCatalogContractFlagDto hideInMobiGlas) {}

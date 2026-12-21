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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One contract or sub contract of the catalogue domain {@code contracts} in the public variant
 * (REQ-CATX-021): each value only when attested as unencrypted, else {@code null}, each list entry
 * only when attested as unencrypted.
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired {@code P4K_DELETED} with its time, or {@code null}
 * @param contractGuid the contract's GUID, shared by a contract and its sub contracts
 * @param subContractGuid the sub-contract GUID, {@code null} for a contract
 * @param debugName the debug name
 * @param handler the handler's name
 * @param generatorGuid the GUID of the contract generator record
 * @param generatorRecordPath the generator's record path
 * @param templateGuid the GUID of the contract template
 * @param brokerEntryGuid the GUID of the mission broker entry
 * @param missionTypeGuid the GUID of the mission type
 * @param factionBt the Basetool id of the faction that owns the contract
 * @param factionGuid the GUID of the faction reputation that owns the contract
 * @param giverFactionBt the Basetool id of the faction that gives the contract
 * @param giverFactionGuid the GUID of the faction reputation that gives the contract
 * @param giverFactionSource where the catalogue found the giver
 * @param minStandingGuid the GUID of the lowest standing that sees the contract
 * @param maxStandingGuid the GUID of the highest standing that sees the contract
 * @param release the release flags
 * @param cooldowns the cooldowns
 * @param timeToComplete the time to complete
 * @param buyInAmount the buy-in in aUEC
 * @param rules the layered rules
 * @param offer where the contract is offered
 * @param pickupPlaces the places the contract picks a location from
 * @param blueprintRewards the blueprint pools the contract rewards from
 * @param reputationGains the reputation the contract grants
 * @param standingRequirements the standings the contract requires or excludes
 * @param fixedRewards the fixed currency rewards
 * @param locationQueries the location queries the contract binds
 * @param locationPrerequisites the location prerequisites of the contract
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogContractPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable UUID contractGuid,
    @Nullable UUID subContractGuid,
    @Nullable String debugName,
    @Nullable String handler,
    @Nullable UUID generatorGuid,
    @Nullable String generatorRecordPath,
    @Nullable UUID templateGuid,
    @Nullable UUID brokerEntryGuid,
    @Nullable UUID missionTypeGuid,
    @Nullable UUID factionBt,
    @Nullable UUID factionGuid,
    @Nullable UUID giverFactionBt,
    @Nullable UUID giverFactionGuid,
    @Nullable String giverFactionSource,
    @Nullable UUID minStandingGuid,
    @Nullable UUID maxStandingGuid,
    @NotNull ExchangeCatalogContractReleaseDto release,
    @NotNull ExchangeCatalogContractCooldownsDto cooldowns,
    @Nullable Double timeToComplete,
    @Nullable Long buyInAmount,
    @NotNull ExchangeCatalogContractRulesDto rules,
    @NotNull ExchangeCatalogContractOfferPublicDto offer,
    @NotNull @Unmodifiable List<ExchangeCatalogContractPlacePublicDto> pickupPlaces,
    @NotNull @Unmodifiable List<ExchangeCatalogContractBlueprintRewardDto> blueprintRewards,
    @NotNull @Unmodifiable List<ExchangeCatalogContractReputationGainDto> reputationGains,
    @NotNull @Unmodifiable List<ExchangeCatalogContractStandingRequirementDto> standingRequirements,
    @NotNull @Unmodifiable List<ExchangeCatalogContractFixedRewardDto> fixedRewards,
    @NotNull @Unmodifiable List<ExchangeCatalogContractLocationQueryDto> locationQueries,
    @NotNull @Unmodifiable
        List<ExchangeCatalogContractLocationPrerequisiteDto> locationPrerequisites,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogContractPublicDto {
    pickupPlaces = List.copyOf(pickupPlaces);
    blueprintRewards = List.copyOf(blueprintRewards);
    reputationGains = List.copyOf(reputationGains);
    standingRequirements = List.copyOf(standingRequirements);
    fixedRewards = List.copyOf(fixedRewards);
    locationQueries = List.copyOf(locationQueries);
    locationPrerequisites = List.copyOf(locationPrerequisites);
    corrections = List.copyOf(corrections);
  }
}

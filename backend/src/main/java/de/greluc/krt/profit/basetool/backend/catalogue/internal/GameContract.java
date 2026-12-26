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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.LocationPrerequisite;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto.LocationQuery;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A contract or sub contract of the P4K catalogue ({@code projections.contracts}), keyed by its own
 * GUID; no other source lists it (REQ-P4K-109). Every row is stored, an unreleased one included:
 * its release flags are facts a reader filters on. A link to another record is its P4K GUID without
 * a foreign key, so a record the Basetool lacks keeps the link.
 */
@Entity
@Table(name = "game_contract")
@Getter
@Setter
@NoArgsConstructor
public class GameContract extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the row's identity: the sub-contract GUID of a sub contract. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The contract's GUID, shared by a contract and its sub contracts. */
  @Column(name = "contract_guid")
  @Nullable
  private UUID contractGuid;

  /** The sub-contract GUID, or {@code null} for a contract. */
  @Column(name = "sub_contract_guid")
  @Nullable
  private UUID subContractGuid;

  /** The debug name, shared by a contract and its sub contracts. */
  @Column(name = "debug_name", nullable = false)
  private String debugName;

  /** The handler's name. */
  @Column(name = "handler")
  @Nullable
  private String handler;

  /** The P4K GUID of the contract generator record. */
  @Column(name = "generator_guid")
  @Nullable
  private UUID generatorGuid;

  /** The generator's record path without {@code .xml}. */
  @Column(name = "generator_record_path", columnDefinition = "TEXT")
  @Nullable
  private String generatorRecordPath;

  /** The P4K GUID of the contract template. */
  @Column(name = "template_guid")
  @Nullable
  private UUID templateGuid;

  /** The P4K GUID of the mission broker entry. */
  @Column(name = "broker_entry_guid")
  @Nullable
  private UUID brokerEntryGuid;

  /** The P4K GUID of the mission type. */
  @Column(name = "mission_type_guid")
  @Nullable
  private UUID missionTypeGuid;

  /** The English title, a game text (REQ-P4K-033). */
  @Column(name = "title", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String title;

  /** The English description, a game text (REQ-P4K-033). */
  @Column(name = "description", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String description;

  /** The English name of the mission type, a game text (REQ-P4K-033). */
  @Column(name = "mission_type", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String missionType;

  /** The English name of the contractor, a game text (REQ-P4K-033). */
  @Column(name = "contractor", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String contractor;

  /** The P4K GUID of the faction reputation that owns the contract. */
  @Column(name = "faction_reputation_guid")
  @Nullable
  private UUID factionReputationGuid;

  /** The P4K GUID of the faction reputation that gives the contract. */
  @Column(name = "giver_faction_reputation_guid")
  @Nullable
  private UUID giverFactionReputationGuid;

  /** Where the catalogue found the giver, e.g. {@code handler}. */
  @Column(name = "giver_faction_source", length = 64)
  @Nullable
  private String giverFactionSource;

  /** The P4K GUID of the lowest standing that sees the contract. */
  @Column(name = "min_standing_guid")
  @Nullable
  private UUID minStandingGuid;

  /** The P4K GUID of the highest standing that sees the contract. */
  @Column(name = "max_standing_guid")
  @Nullable
  private UUID maxStandingGuid;

  /** Whether the contract is not for release. */
  @Column(name = "not_for_release")
  @Nullable
  private Boolean notForRelease;

  /** Whether the contract is work in progress. */
  @Column(name = "work_in_progress")
  @Nullable
  private Boolean workInProgress;

  /** Whether the contract's handler is not for release. */
  @Column(name = "handler_not_for_release")
  @Nullable
  private Boolean handlerNotForRelease;

  /** Whether the contract's handler is work in progress. */
  @Column(name = "handler_work_in_progress")
  @Nullable
  private Boolean handlerWorkInProgress;

  /** Whether completing the contract starts a personal cooldown. */
  @Column(name = "has_personal_cooldown")
  @Nullable
  private Boolean hasPersonalCooldown;

  /** The personal cooldown as the catalogue states it. */
  @Column(name = "personal_cooldown_time")
  @Nullable
  private Double personalCooldownTime;

  /** The variation of the personal cooldown. */
  @Column(name = "personal_cooldown_time_variation")
  @Nullable
  private Double personalCooldownTimeVariation;

  /** The cooldown after abandoning the contract. */
  @Column(name = "abandoned_cooldown_time")
  @Nullable
  private Double abandonedCooldownTime;

  /** The variation of the cooldown after abandoning. */
  @Column(name = "abandoned_cooldown_time_variation")
  @Nullable
  private Double abandonedCooldownTimeVariation;

  /** The layer the cooldowns come from, e.g. {@code handler}. */
  @Column(name = "cooldown_layer", length = 32)
  @Nullable
  private String cooldownLayer;

  /** The time to complete as the catalogue states it. */
  @Column(name = "time_to_complete")
  @Nullable
  private Double timeToComplete;

  /** The buy-in in aUEC. */
  @Column(name = "buy_in_amount")
  @Nullable
  private Long buyInAmount;

  /** Whether the contract can be shared. */
  @Column(name = "can_be_shared")
  @Nullable
  private Boolean canBeShared;

  /** The layer that sets {@link #canBeShared}. */
  @Column(name = "can_be_shared_layer", length = 32)
  @Nullable
  private String canBeSharedLayer;

  /** Whether the contract is illegal. */
  @Column(name = "illegal")
  @Nullable
  private Boolean illegal;

  /** The layer that sets {@link #illegal}. */
  @Column(name = "illegal_layer", length = 32)
  @Nullable
  private String illegalLayer;

  /** Whether the contract can be completed once only. */
  @Column(name = "once_only")
  @Nullable
  private Boolean onceOnly;

  /** The layer that sets {@link #onceOnly}. */
  @Column(name = "once_only_layer", length = 32)
  @Nullable
  private String onceOnlyLayer;

  /** The most players per instance, {@code -1} for no limit. */
  @Column(name = "max_players_per_instance")
  @Nullable
  private Integer maxPlayersPerInstance;

  /** The layer that sets {@link #maxPlayersPerInstance}. */
  @Column(name = "max_players_per_instance_layer", length = 32)
  @Nullable
  private String maxPlayersPerInstanceLayer;

  /** Whether the contract is offered in prison. */
  @Column(name = "available_in_prison")
  @Nullable
  private Boolean availableInPrison;

  /** The layer that sets {@link #availableInPrison}. */
  @Column(name = "available_in_prison_layer", length = 32)
  @Nullable
  private String availableInPrisonLayer;

  /** Whether the contract can be accepted again after abandoning it. */
  @Column(name = "can_reaccept_after_abandoning")
  @Nullable
  private Boolean canReacceptAfterAbandoning;

  /** The layer that sets {@link #canReacceptAfterAbandoning}. */
  @Column(name = "can_reaccept_after_abandoning_layer", length = 32)
  @Nullable
  private String canReacceptAfterAbandoningLayer;

  /** Whether the contract can be accepted again after failing it. */
  @Column(name = "can_reaccept_after_failing")
  @Nullable
  private Boolean canReacceptAfterFailing;

  /** The layer that sets {@link #canReacceptAfterFailing}. */
  @Column(name = "can_reaccept_after_failing_layer", length = 32)
  @Nullable
  private String canReacceptAfterFailingLayer;

  /** Whether the contract is hidden in the mobiGlas. */
  @Column(name = "hide_in_mobiglas")
  @Nullable
  private Boolean hideInMobiGlas;

  /** The layer that sets {@link #hideInMobiGlas}. */
  @Column(name = "hide_in_mobiglas_layer", length = 32)
  @Nullable
  private String hideInMobiGlasLayer;

  /** The P4K GUIDs of the mission localities that offer the contract, in the catalogue's order. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "offer_locality_guids", columnDefinition = "uuid[]", nullable = false)
  @NotNull
  private List<UUID> offerLocalityGuids = new ArrayList<>();

  /** Whether the mission broker offers the contract where nothing else does. */
  @Column(name = "offer_broker_fallback")
  @Nullable
  private Boolean offerBrokerFallback;

  /** The location queries the contract binds, opaque links into the omitted location queries. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "location_queries", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private List<LocationQuery> locationQueries = new ArrayList<>();

  /** The location prerequisites, opaque links into the omitted mission flows. */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "location_prerequisites", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private List<LocationPrerequisite> locationPrerequisites = new ArrayList<>();

  /** The origins of the values the P4K import attested in this row's columns (REQ-P4K-085). */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "p4k_value_origins", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private P4kValueOrigins p4kValueOrigins = P4kValueOrigins.NONE;

  /** The places the contract picks a location from, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_pickup_place",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractPlace> pickupPlaces = new ArrayList<>();

  /** The starmap objects that offer the contract, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_offer_place",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractPlace> offerPlaces = new ArrayList<>();

  /** The blueprint pools the contract rewards from, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_blueprint_reward",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractBlueprintReward> blueprintRewards = new ArrayList<>();

  /** The reputation the contract grants, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_reputation_gain",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractReputationGain> reputationGains = new ArrayList<>();

  /** The standings the contract requires or excludes, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_standing_requirement",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractStandingRequirement> standingRequirements = new ArrayList<>();

  /** The fixed currency rewards, in the catalogue's order. */
  @ElementCollection
  @BatchSize(size = 256)
  @CollectionTable(
      name = "game_contract_fixed_reward",
      joinColumns = @JoinColumn(name = "contract_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameContractFixedReward> fixedRewards = new ArrayList<>();

  /** The last P4K match. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_synced_at")
  @Nullable
  private Instant p4kSyncedAt;

  /** When the P4K sweep found the contract gone from a complete catalogue, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the contract through a P4K review case, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this contract, or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;

  @Override
  public void withdrawP4kOrigins() {
    P4kKeyedRow.super.withdrawP4kOrigins();
    pickupPlaces =
        P4kEntryOrigins.withdrawn(
            pickupPlaces, GameContractPlace::p4kValueOrigin, GameContractPlace::withP4kValueOrigin);
    offerPlaces =
        P4kEntryOrigins.withdrawn(
            offerPlaces, GameContractPlace::p4kValueOrigin, GameContractPlace::withP4kValueOrigin);
    blueprintRewards =
        P4kEntryOrigins.withdrawn(
            blueprintRewards,
            GameContractBlueprintReward::p4kValueOrigin,
            GameContractBlueprintReward::withP4kValueOrigin);
    reputationGains =
        P4kEntryOrigins.withdrawn(
            reputationGains,
            GameContractReputationGain::p4kValueOrigin,
            GameContractReputationGain::withP4kValueOrigin);
    standingRequirements =
        P4kEntryOrigins.withdrawn(
            standingRequirements,
            GameContractStandingRequirement::p4kValueOrigin,
            GameContractStandingRequirement::withP4kValueOrigin);
    fixedRewards =
        P4kEntryOrigins.withdrawn(
            fixedRewards,
            GameContractFixedReward::p4kValueOrigin,
            GameContractFixedReward::withP4kValueOrigin);
    locationQueries =
        P4kEntryOrigins.withdrawn(
            locationQueries, LocationQuery::origin, LocationQuery::withOrigin);
    locationPrerequisites =
        P4kEntryOrigins.withdrawn(
            locationPrerequisites, LocationPrerequisite::origin, LocationPrerequisite::withOrigin);
  }
}

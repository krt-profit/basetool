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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.ReputationAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationFactionLadder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadders;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationScopeLadder;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and writes the standings members record per faction and scope (REQ-REP-002…004). The caller
 * resolves whose standings they are: the member from the token, or the member an admin names.
 */
@Service
@RequiredArgsConstructor
public class MemberReputationService {

  private static final String FACTION = "faction";
  private static final String SCOPE = "scope";
  private static final String LABEL_SEPARATOR = " · ";

  private final MemberReputationRepository repository;
  private final ReputationLadders ladders;
  private final AuditRecorder auditRecorder;
  private final ReputationUnitLiveSync unitLiveSync;

  /**
   * Returns every faction a member may record a standing for, with the member's standings.
   *
   * <p>A standing in a faction or scope the catalogue no longer shows is kept but not returned.
   *
   * @param userId the member's {@code app_user.id}
   * @return the factions with the member's standings
   */
  @Transactional(readOnly = true)
  public @NotNull MemberReputationResponse view(@NotNull UUID userId) {
    Map<ScopeKey, MemberReputation> entries = new HashMap<>();
    for (MemberReputation entry : repository.findByUserId(userId)) {
      entries.put(new ScopeKey(entry.getFactionReputationId(), entry.getScopeId()), entry);
    }
    List<MemberReputationFactionDto> factions =
        ladders.factions().stream().map(faction -> faction(faction, entries)).toList();
    return new MemberReputationResponse(factions);
  }

  /**
   * Sets a member's standing in one scope of one faction; a write that keeps the standing changes
   * nothing. A change is audited and announced to the unit overviews after the commit.
   *
   * @param userId the member's {@code app_user.id}
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the caller last saw
   * @return the stored standing
   * @throws NotFoundException when the catalogue does not show the faction or the faction does not
   *     show the scope
   * @throws BadRequestException when the standing is not on the scope's ladder
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the caller's
   *     version is not the stored one, a missing standing included
   */
  @Transactional
  public @NotNull MemberReputationEntryDto set(
      @NotNull UUID userId,
      @NotNull UUID factionId,
      @NotNull UUID scopeId,
      @NotNull MemberReputationSetRequest request) {
    ReputationFactionLadder faction = shownFaction(factionId);
    ReputationScopeLadder scope =
        Entities.require(faction.scope(scopeId), () -> "Reputation scope not shown: " + scopeId);
    if (scope.standing(request.standingId()).isEmpty()) {
      throw new BadRequestException(
          "Standing is not on the scope's ladder: " + request.standingId());
    }
    MemberReputation entry =
        repository
            .findByUserIdAndFactionReputationIdAndScopeId(userId, factionId, scopeId)
            .orElse(null);
    Long clientVersion = request.version();
    UUID previous = null;
    if (entry == null) {
      if (clientVersion != null) {
        OptimisticLock.checkRequired(
            null, clientVersion, MemberReputation.class, new ScopeKey(factionId, scopeId));
      }
      entry = new MemberReputation();
      entry.setUserId(userId);
      entry.setFactionReputationId(factionId);
      entry.setScopeId(scopeId);
    } else {
      OptimisticLock.check(
          entry.getVersion(), clientVersion, MemberReputation.class, entry.getId());
      if (entry.getStandingId().equals(request.standingId())) {
        return entry(entry);
      }
      previous = entry.getStandingId();
    }
    entry.setStandingId(request.standingId());
    MemberReputation saved = repository.saveAndFlush(entry);
    auditRecorder.record(
        ReputationAuditEventType.REPUTATION_STANDING_SET,
        saved.getId(),
        label(faction, scope),
        userId,
        AuditDetails.of(FACTION, factionId)
            .with(SCOPE, scopeId)
            .with("standing", request.standingId())
            .with("previous", previous));
    unitLiveSync.standingsChanged();
    return entry(saved);
  }

  /**
   * Clears a member's standing in one scope of one faction, whether or not the catalogue still
   * shows the scope; the clear is audited and announced to the unit overviews after the commit.
   *
   * @param userId the member's {@code app_user.id}
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the caller last saw
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the standing is
   *     gone or its version is not the caller's
   */
  @Transactional
  public void clear(
      @NotNull UUID userId, @NotNull UUID factionId, @NotNull UUID scopeId, long version) {
    MemberReputation entry =
        repository
            .findByUserIdAndFactionReputationIdAndScopeId(userId, factionId, scopeId)
            .orElse(null);
    OptimisticLock.checkRequired(
        entry == null ? null : entry.getVersion(),
        version,
        MemberReputation.class,
        new ScopeKey(factionId, scopeId));
    MemberReputation cleared = Objects.requireNonNull(entry);
    repository.delete(cleared);
    repository.flush();
    auditRecorder.record(
        ReputationAuditEventType.REPUTATION_STANDING_CLEARED,
        cleared.getId(),
        shownLabel(factionId, scopeId),
        userId,
        AuditDetails.of(FACTION, factionId)
            .with(SCOPE, scopeId)
            .with("standing", cleared.getStandingId()));
    unitLiveSync.standingsChanged();
  }

  /**
   * Finds a faction the catalogue shows.
   *
   * @param factionId the {@code faction_reputation.id}
   * @return the faction
   * @throws NotFoundException when the catalogue does not show it
   */
  private @NotNull ReputationFactionLadder shownFaction(@NotNull UUID factionId) {
    return Entities.require(
        ladders.factions().stream().filter(faction -> faction.id().equals(factionId)).findFirst(),
        () -> "Reputation faction not shown: " + factionId);
  }

  /**
   * Labels a standing by faction and scope while the catalogue shows both.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @return the label, or {@code null} when the catalogue no longer shows the scope
   */
  private @Nullable String shownLabel(@NotNull UUID factionId, @NotNull UUID scopeId) {
    return ladders.factions().stream()
        .filter(faction -> faction.id().equals(factionId))
        .findFirst()
        .flatMap(faction -> faction.scope(scopeId).map(scope -> label(faction, scope)))
        .orElse(null);
  }

  /**
   * Builds the audit label of a standing from the English names.
   *
   * @param faction the faction
   * @param scope the scope
   * @return {@code "<faction> · <scope>"}
   */
  private static @NotNull String label(
      @NotNull ReputationFactionLadder faction, @NotNull ReputationScopeLadder scope) {
    return faction.name() + LABEL_SEPARATOR + scope.name();
  }

  /**
   * Maps a faction with the member's standings in its scopes.
   *
   * @param faction the faction's ladders
   * @param entries the member's standings, by faction and scope
   * @return the DTO
   */
  private static @NotNull MemberReputationFactionDto faction(
      @NotNull ReputationFactionLadder faction, @NotNull Map<ScopeKey, MemberReputation> entries) {
    List<MemberReputationScopeDto> scopes =
        faction.scopes().stream()
            .map(scope -> {
              MemberReputation entry = entries.get(new ScopeKey(faction.id(), scope.id()));
              return new MemberReputationScopeDto(
                  scope.id(),
                  scope.name(),
                  scope.nameDe(),
                  scope.standings().stream().map(MemberReputationStandingDto::of).toList(),
                  entry == null ? null : entry(entry));
            })
            .toList();
    return new MemberReputationFactionDto(faction.id(), faction.name(), faction.nameDe(), scopes);
  }

  /**
   * Maps a stored standing.
   *
   * @param entry the stored, flushed standing
   * @return the DTO
   */
  private static @NotNull MemberReputationEntryDto entry(@NotNull MemberReputation entry) {
    return new MemberReputationEntryDto(
        entry.getStandingId(),
        Objects.requireNonNull(entry.getVersion()),
        Objects.requireNonNull(entry.getUpdatedAt()));
  }

  /**
   * One scope of one faction, the key of a member's standing.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   */
  private record ScopeKey(@NotNull UUID factionId, @NotNull UUID scopeId) {}
}

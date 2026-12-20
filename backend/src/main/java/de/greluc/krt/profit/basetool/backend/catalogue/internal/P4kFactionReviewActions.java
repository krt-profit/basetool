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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Proposes UEX factions for a faction reputation under review (REQ-P4K-110): the UEX factions its
 * name matches, else every UEX faction no faction reputation links to.
 */
@Component
@RequiredArgsConstructor
class P4kFactionReviewActions implements P4kReviewActionProvider {

  private final FactionReputationRepository reputationRepository;
  private final FactionRepository uexFactionRepository;
  private final GameFactionRepository gameFactionRepository;
  private final FactionLinkAdminService factionAdmin;

  @Override
  public boolean supports(@NotNull P4kKind kind) {
    return kind == P4kKind.FACTION_REPUTATION;
  }

  @Override
  @NotNull
  public Map<UUID, P4kReviewReadiness> summarize(@NotNull List<P4kReviewCaseSource> reviews) {
    if (reviews.isEmpty()) {
      return Map.of();
    }
    List<UUID> ids =
        reviews.stream()
            .map(source -> source.review().rowId())
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    Map<UUID, FactionReputation> reputations =
        ids.isEmpty()
            ? Map.of()
            : reputationRepository.findAllById(ids).stream()
                .filter(P4kFactionReviewActions::unlinked)
                .collect(Collectors.toMap(FactionReputation::getId, Function.identity()));
    Map<UUID, List<String>> names = gameFactionNames(reputations.keySet());
    UexFactionMatches matches =
        reputations.isEmpty() ? null : new UexFactionMatches(uexFactionRepository.findAll());
    Map<UUID, P4kReviewReadiness> results = new HashMap<>();
    for (P4kReviewCaseSource source : reviews) {
      P4kReviewCaseDto review = source.review();
      UUID id = review.rowId();
      FactionReputation reputation = id == null ? null : reputations.get(id);
      P4kReviewReadiness readiness = P4kReviewReadiness.BLOCKED;
      if (reputation != null && matches != null) {
        List<String> own = names.getOrDefault(reputation.getId(), List.of());
        readiness = readiness(matches.candidates(reputation.getName(), own).size());
      }
      results.put(review.id(), readiness);
    }
    return Map.copyOf(results);
  }

  @Override
  @NotNull
  public P4kReviewOptions options(@NotNull P4kReviewCaseDto review, @Nullable String recordPath) {
    FactionReputation reputation = reputation(review);
    if (reputation == null || !unlinked(reputation)) {
      return new P4kReviewOptions(P4kReviewReadiness.BLOCKED, review.nameEn(), List.of());
    }
    List<Faction> uexFactions = uexFactionRepository.findAll();
    List<Faction> matched =
        new UexFactionMatches(uexFactions)
            .candidates(
                reputation.getName(),
                gameFactionNames(Set.of(reputation.getId()))
                    .getOrDefault(reputation.getId(), List.of()));
    boolean byName = !matched.isEmpty();
    List<Faction> shortlist = byName ? matched : free(uexFactions);
    List<P4kReviewCandidate> candidates =
        shortlist.stream()
            .limit(FactionLinkAdminService.UEX_FACTION_OPTIONS)
            .map(faction -> candidate(reputation, faction, byName))
            .toList();
    return new P4kReviewOptions(
        readiness(matched.size()),
        Objects.requireNonNullElse(reputation.getName(), reputation.getClassName()),
        candidates);
  }

  @Override
  public void apply(
      @NotNull P4kReviewCaseDto review,
      @NotNull P4kReviewCandidate candidate,
      @NotNull UUID adminUserId) {
    UUID id = review.rowId();
    if (id == null) {
      throw new BadRequestException("The P4K faction reputation is unavailable.");
    }
    factionAdmin.changeLink(id, StarmapLinkAction.SET, candidate.targetId(), null, false);
  }

  /**
   * Reads the faction reputation a case is about.
   *
   * @param review the case
   * @return the faction reputation, or {@code null} when the case names none or it is gone
   */
  @Nullable
  private FactionReputation reputation(@NotNull P4kReviewCaseDto review) {
    UUID id = review.rowId();
    return id == null ? null : reputationRepository.findById(id).orElse(null);
  }

  /**
   * Reads the English names of the game factions some faction reputations rate.
   *
   * @param reputationIds the faction reputations
   * @return the names by faction reputation id
   */
  @NotNull
  private Map<UUID, List<String>> gameFactionNames(@NotNull Set<UUID> reputationIds) {
    if (reputationIds.isEmpty()) {
      return Map.of();
    }
    return gameFactionRepository.findByFactionReputationIdIn(reputationIds).stream()
        .filter(faction -> faction.getName() != null && faction.getFactionReputationId() != null)
        .collect(
            Collectors.groupingBy(
                GameFaction::getFactionReputationId,
                Collectors.mapping(GameFaction::getName, Collectors.toList())));
  }

  /**
   * Lists the UEX factions no faction reputation links to.
   *
   * @param uexFactions every UEX faction
   * @return the unlinked ones in name order
   */
  @NotNull
  private List<Faction> free(@NotNull List<Faction> uexFactions) {
    Set<UUID> taken =
        reputationRepository.findAll().stream()
            .map(FactionReputation::getUexFactionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    return uexFactions.stream()
        .filter(faction -> !taken.contains(faction.getId()))
        .sorted(UexFactionMatches.BY_NAME)
        .toList();
  }

  /**
   * Checks that the faction reputation can receive an unresolved link.
   *
   * @param reputation the current faction reputation
   * @return whether an active faction reputation without a link or an admin's decision is eligible
   */
  private static boolean unlinked(@NotNull FactionReputation reputation) {
    return !reputation.isP4kRetired()
        && !reputation.isUexFactionLinkManual()
        && reputation.getUexFactionId() == null;
  }

  /**
   * Interprets the name evidence.
   *
   * @param matches the number of UEX factions the names match
   * @return actionable for exactly one, else check required
   */
  @NotNull
  private static P4kReviewReadiness readiness(int matches) {
    return matches == 1 ? P4kReviewReadiness.ACTIONABLE : P4kReviewReadiness.CHECK_REQUIRED;
  }

  /**
   * Builds a UEX faction link proposal.
   *
   * @param reputation the faction reputation being linked
   * @param faction the UEX faction
   * @param byName whether the UEX faction matches the faction reputation's names
   * @return the UEX faction choice
   */
  @NotNull
  private static P4kReviewCandidate candidate(
      @NotNull FactionReputation reputation, @NotNull Faction faction, boolean byName) {
    Integer uexId = faction.getIdFaction();
    return new P4kReviewCandidate(
        P4kReviewAction.LINK_UEX_FACTION,
        faction.getId(),
        faction.getVersion(),
        reputation.getVersion(),
        Objects.requireNonNullElse(faction.getName(), faction.getId().toString()),
        null,
        null,
        null,
        uexId == null ? List.of() : List.of(uexId),
        byName ? List.of(P4kReviewEvidence.SAME_NAME) : List.of());
  }
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Links the faction reputations of a run to the UEX factions on APPLY (REQ-P4K-110): a faction
 * reputation links to the one UEX faction {@link UexFactionMatches} finds for it. Several
 * candidates or none leave it unlinked and count it as unmatched; it opens a review case unless it
 * carries no name the match can use, or it has no match and every UEX faction is linked to a
 * faction reputation. A faction reputation an admin linked or unlinked by hand is left alone. A run
 * closes the cases of the faction reputations it lists that it no longer finds; one a partial
 * catalogue leaves out keeps its case (REQ-P4K-006).
 */
@Component
@RequiredArgsConstructor
public class P4kFactionLinker {

  /** The kind the link cases and report rows belong to. */
  private static final P4kKind KIND = P4kKind.FACTION_REPUTATION;

  /** The report column of the link. */
  private static final String COLUMN = "uex_faction_id";

  /** The reasons this linker owns. */
  private static final List<P4kReviewReason> REASONS =
      List.of(P4kReviewReason.FACTION_LINK_AMBIGUOUS, P4kReviewReason.FACTION_LINK_NOT_FOUND);

  private final FactionRepository uexFactionRepository;
  private final FactionReputationRepository reputationRepository;
  private final P4kRunResolvedCases runResolvedCases;

  /**
   * Links every faction reputation of the run an admin did not link by hand.
   *
   * @param reputations the faction reputations of the run with their records
   * @param gameFactions the run's game factions, which name the faction reputation rating them
   * @param context the run
   */
  public void link(
      @NotNull List<Reputation> reputations,
      @NotNull List<P4kGameFactionDto> gameFactions,
      @NotNull P4kImportContext context) {
    List<Faction> uexFactions = uexFactionRepository.findAll();
    UexFactionMatches matches = new UexFactionMatches(uexFactions);
    Map<UUID, List<String>> gameFactionNames = gameFactionNames(gameFactions);
    Set<UUID> evaluated = new HashSet<>();
    Set<UUID> taken = new HashSet<>();
    List<Match> found = new ArrayList<>();
    for (Reputation reputation : reputations) {
      FactionReputation row = reputation.row();
      evaluated.add(row.getP4kUuid());
      if (row.isUexFactionLinkManual()) {
        UUID manual = row.getUexFactionId();
        if (manual != null) {
          taken.add(manual);
        }
        continue;
      }
      List<String> names = gameFactionNames.getOrDefault(row.getP4kUuid(), List.of());
      Match match =
          new Match(
              reputation,
              matches.candidates(reputation.name(), names),
              UexFactionMatches.named(reputation.name(), names));
      UUID target = match.target();
      if (target != null) {
        taken.add(target);
      }
      found.add(match);
    }
    boolean freeUexFaction =
        uexFactions.stream().anyMatch(faction -> !taken.contains(faction.getId()));
    Set<P4kRunResolvedCases.Found> cases = new HashSet<>();
    Map<UUID, UUID> writes = new LinkedHashMap<>();
    found.forEach(match -> report(match, freeUexFaction, cases, writes, context));
    if (context.isApply()) {
      if (!writes.isEmpty()) {
        reputationRepository.autoLinkUexFactions(
            UuidArrayLiteral.of(writes.keySet()),
            UuidArrayLiteral.of(new ArrayList<>(writes.values())));
      }
      runResolvedCases.settleWithin(KIND, REASONS, cases, evaluated::contains, context.getNow());
    }
  }

  /**
   * Reports one faction reputation's link: a changed link, an unmatched faction reputation and its
   * case.
   *
   * @param match the faction reputation's candidates
   * @param freeUexFaction whether a UEX faction is linked to no faction reputation after the run
   * @param cases the cases this run found, extended
   * @param writes the links the APPLY writes, extended by this faction reputation's
   * @param context the run
   */
  private static void report(
      @NotNull Match match,
      boolean freeUexFaction,
      @NotNull Set<P4kRunResolvedCases.Found> cases,
      @NotNull Map<UUID, UUID> writes,
      @NotNull P4kImportContext context) {
    FactionReputation row = match.reputation().row();
    P4kFactionReputationDto record = match.reputation().record();
    UUID target = match.target();
    UUID current = row.getUexFactionId();
    if (!Objects.equals(current, target)) {
      context
          .getReport()
          .changed(
              KIND,
              record,
              COLUMN,
              current == null ? null : current.toString(),
              target == null ? null : target.toString());
      if (context.isApply() && row.getId() != null) {
        writes.put(row.getId(), target);
      }
    }
    if (target != null) {
      return;
    }
    context.getReport().unmatched(KIND, record);
    P4kReviewReason reason = caseReason(match, freeUexFaction);
    if (reason != null) {
      cases.add(new P4kRunResolvedCases.Found(row.getP4kUuid(), reason));
      context.getReport().review(KIND, record, row.getP4kUuid(), reason, row.getId());
    }
  }

  /**
   * Returns the case an unlinked faction reputation opens: none for one that carries no usable
   * name, and none for one without a match while every UEX faction is linked already.
   *
   * @param match the faction reputation's candidates
   * @param freeUexFaction whether a UEX faction is linked to no faction reputation after the run
   * @return the reason of the case, or {@code null} for none
   */
  @Nullable
  private static P4kReviewReason caseReason(@NotNull Match match, boolean freeUexFaction) {
    if (!match.named()) {
      return null;
    }
    if (!match.candidates().isEmpty()) {
      return P4kReviewReason.FACTION_LINK_AMBIGUOUS;
    }
    return freeUexFaction ? P4kReviewReason.FACTION_LINK_NOT_FOUND : null;
  }

  /**
   * Collects the English names of the run's game factions by the faction reputation rating them.
   *
   * @param gameFactions the run's game factions
   * @return the names by faction reputation GUID
   */
  @NotNull
  private static Map<UUID, List<String>> gameFactionNames(
      @NotNull List<P4kGameFactionDto> gameFactions) {
    Map<UUID, List<String>> names = new HashMap<>();
    for (P4kGameFactionDto faction : gameFactions) {
      UUID reputation = P4kGuids.parse(faction.factionReputationGuid().value());
      String name = faction.nameEn();
      if (reputation != null && name != null) {
        names.computeIfAbsent(reputation, _ -> new ArrayList<>()).add(name);
      }
    }
    return names;
  }

  /**
   * A faction reputation of the run and the record that matched or added it.
   *
   * @param record the record
   * @param row the row
   */
  public record Reputation(
      @NotNull P4kFactionReputationDto record, @NotNull FactionReputation row) {

    /**
     * Returns the English name the row holds after the run, which a preview does not write.
     *
     * @return the record's name where it leads, else the stored one
     */
    @Nullable
    String name() {
      String stated = P4kLocalisedText.enOf(record.name());
      return P4kFields.leads(row.getName(), stated) ? stated : row.getName();
    }
  }

  /**
   * A faction reputation's UEX faction candidates.
   *
   * @param reputation the faction reputation and its record
   * @param candidates the UEX factions that match it: one links, several are ambiguous
   * @param named whether it carries a name the match can use
   */
  private record Match(
      @NotNull Reputation reputation,
      @NotNull @Unmodifiable List<Faction> candidates,
      boolean named) {

    /**
     * Returns the UEX faction the faction reputation links to.
     *
     * @return the one candidate's id, or {@code null} for none or several
     */
    @Nullable
    UUID target() {
      return candidates.size() == 1 ? candidates.getFirst().getId() : null;
    }
  }
}

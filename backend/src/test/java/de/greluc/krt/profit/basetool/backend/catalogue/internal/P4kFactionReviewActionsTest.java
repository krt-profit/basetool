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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The UEX faction proposals of a faction reputation under review (REQ-P4K-110). */
class P4kFactionReviewActionsTest {

  private final FactionReputationRepository reputations = mock(FactionReputationRepository.class);
  private final FactionRepository uexFactions = mock(FactionRepository.class);
  private final GameFactionRepository gameFactions = mock(GameFactionRepository.class);
  private final FactionLinkAdminService admin = mock(FactionLinkAdminService.class);
  private P4kFactionReviewActions actions;

  @BeforeEach
  void setUp() {
    actions = new P4kFactionReviewActions(reputations, uexFactions, gameFactions, admin);
  }

  @Test
  void onlyFactionReputationCasesAreSupported() {
    assertThat(actions.supports(P4kKind.FACTION_REPUTATION)).isTrue();
    assertThat(actions.supports(P4kKind.SHOP)).isFalse();
  }

  @Test
  void aNameMatch_isTheOneActionableProposal_andApplyingItSetsTheLink() {
    FactionReputation guild = reputation("Bounty Hunters Guild");
    Faction match = uexFaction(7, "Bounty Hunters Guild");
    Faction other = uexFaction(8, "Headhunters");
    when(reputations.findById(guild.getId())).thenReturn(Optional.of(guild));
    when(uexFactions.findAll()).thenReturn(List.of(other, match));
    when(gameFactions.findByFactionReputationIdIn(anyCollection())).thenReturn(List.of());
    P4kReviewCaseDto review = review(guild.getId(), P4kReviewReason.FACTION_LINK_NOT_FOUND);

    P4kReviewOptions options = actions.options(review, null);

    assertThat(options.readiness()).isEqualTo(P4kReviewReadiness.ACTIONABLE);
    assertThat(options.candidates())
        .singleElement()
        .satisfies(candidate -> {
          assertThat(candidate.action()).isEqualTo(P4kReviewAction.LINK_UEX_FACTION);
          assertThat(candidate.targetId()).isEqualTo(match.getId());
          assertThat(candidate.uexIds()).containsExactly(7);
          assertThat(candidate.evidence()).containsExactly(P4kReviewEvidence.SAME_NAME);
          actions.apply(review, candidate, UUID.randomUUID());
        });
    verify(admin).changeLink(guild.getId(), StarmapLinkAction.SET, match.getId(), null, false);
  }

  @Test
  void withoutANameMatch_everyFreeUexFactionIsOfferedForAManualCheck() {
    FactionReputation cdf = reputation("Civilian Defense Force");
    Faction zeta = uexFaction(2, "Zeta");
    Faction alpha = uexFaction(1, "Alpha");
    when(reputations.findById(cdf.getId())).thenReturn(Optional.of(cdf));
    when(reputations.findAll()).thenReturn(List.of(cdf));
    when(uexFactions.findAll()).thenReturn(List.of(zeta, alpha));
    when(gameFactions.findByFactionReputationIdIn(anyCollection())).thenReturn(List.of());

    P4kReviewOptions options =
        actions.options(review(cdf.getId(), P4kReviewReason.FACTION_LINK_NOT_FOUND), null);

    assertThat(options.readiness()).isEqualTo(P4kReviewReadiness.CHECK_REQUIRED);
    assertThat(options.candidates())
        .extracting(P4kReviewCandidate::name)
        .containsExactly("Alpha", "Zeta");
    assertThat(options.candidates()).allSatisfy(c -> assertThat(c.evidence()).isEmpty());
  }

  @Test
  void aGameFactionName_matchesWhenTheReputationsOwnNameDoesNot() {
    FactionReputation guild = reputation("Guild Reputation");
    GameFaction rated = new GameFaction();
    rated.setName("Bounty Hunters Guild");
    rated.setFactionReputationId(guild.getId());
    Faction match = uexFaction(7, "Bounty Hunters Guild");
    when(reputations.findById(guild.getId())).thenReturn(Optional.of(guild));
    when(uexFactions.findAll()).thenReturn(List.of(match));
    when(gameFactions.findByFactionReputationIdIn(anyCollection())).thenReturn(List.of(rated));

    P4kReviewOptions options =
        actions.options(review(guild.getId(), P4kReviewReason.FACTION_LINK_NOT_FOUND), null);

    assertThat(options.readiness()).isEqualTo(P4kReviewReadiness.ACTIONABLE);
    assertThat(options.candidates())
        .extracting(P4kReviewCandidate::targetId)
        .containsExactly(match.getId());
  }

  @Test
  void aRetiredOrGoneReputation_isBlocked() {
    FactionReputation retired = reputation("Bounty Hunters Guild");
    retired.setP4kDeletedAt(java.time.Instant.now());
    when(reputations.findById(retired.getId())).thenReturn(Optional.of(retired));
    UUID gone = UUID.randomUUID();
    when(reputations.findById(gone)).thenReturn(Optional.empty());

    assertThat(
            actions
                .options(review(retired.getId(), P4kReviewReason.FACTION_LINK_AMBIGUOUS), null)
                .readiness())
        .isEqualTo(P4kReviewReadiness.BLOCKED);
    assertThat(
            actions.options(review(gone, P4kReviewReason.FACTION_LINK_AMBIGUOUS), null).readiness())
        .isEqualTo(P4kReviewReadiness.BLOCKED);
  }

  @Test
  void theSummary_readsEachSourceTableOnceForAllCases() {
    FactionReputation guild = reputation("Bounty Hunters Guild");
    FactionReputation cdf = reputation("Civilian Defense Force");
    when(reputations.findAllById(any())).thenReturn(List.of(guild, cdf));
    when(uexFactions.findAll()).thenReturn(List.of(uexFaction(7, "Bounty Hunters Guild")));
    when(gameFactions.findByFactionReputationIdIn(anyCollection())).thenReturn(List.of());
    P4kReviewCaseDto first = review(guild.getId(), P4kReviewReason.FACTION_LINK_NOT_FOUND);
    P4kReviewCaseDto second = review(cdf.getId(), P4kReviewReason.FACTION_LINK_NOT_FOUND);
    P4kReviewCaseDto orphan = review(null, P4kReviewReason.FACTION_LINK_NOT_FOUND);

    var readiness =
        actions.summarize(
            List.of(
                new P4kReviewCaseSource(first, null),
                new P4kReviewCaseSource(second, null),
                new P4kReviewCaseSource(orphan, null)));

    assertThat(readiness)
        .containsEntry(first.id(), P4kReviewReadiness.ACTIONABLE)
        .containsEntry(second.id(), P4kReviewReadiness.CHECK_REQUIRED)
        .containsEntry(orphan.id(), P4kReviewReadiness.BLOCKED);
    verify(reputations, times(1)).findAllById(any());
    verify(uexFactions, times(1)).findAll();
    verify(gameFactions, times(1)).findByFactionReputationIdIn(anyCollection());
  }

  /**
   * An active, unlinked faction reputation.
   *
   * @param name its English name
   * @return the faction reputation
   */
  private static @NotNull FactionReputation reputation(@NotNull String name) {
    FactionReputation reputation = new FactionReputation();
    reputation.setId(UUID.randomUUID());
    reputation.setClassName("FactionReputation_" + name.replace(" ", ""));
    reputation.setName(name);
    return reputation;
  }

  /**
   * A UEX faction.
   *
   * @param idFaction its UEX id
   * @param name its UEX name
   * @return the UEX faction
   */
  private static @NotNull Faction uexFaction(int idFaction, @NotNull String name) {
    Faction faction = new Faction();
    faction.setId(UUID.randomUUID());
    faction.setIdFaction(idFaction);
    faction.setName(name);
    return faction;
  }

  /**
   * An open faction reputation case.
   *
   * @param rowId the faction reputation, or {@code null}
   * @param reason the reason
   * @return the case
   */
  private static @NotNull P4kReviewCaseDto review(
      @Nullable UUID rowId, @NotNull P4kReviewReason reason) {
    UUID run = UUID.randomUUID();
    return new P4kReviewCaseDto(
        UUID.randomUUID(),
        0L,
        P4kKind.FACTION_REPUTATION,
        UUID.randomUUID(),
        reason,
        P4kReviewStatus.OPEN,
        "FactionReputation_Test",
        "Test",
        rowId,
        null,
        null,
        run,
        run,
        null,
        null,
        null,
        null);
  }
}

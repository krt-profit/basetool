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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFactionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionLinkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkListPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPerkPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionScopePublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogFactionStandingRuleDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionFriendlyFireDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogGameFactionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code factions} (REQ-CATX-023): one row per faction reputation
 * with the scopes of its context and their ladders, its perk lists and the game factions it rates.
 * The member variant adds the English display names (ADR-0468); the public variant carries a value,
 * list or entry only when attested as unencrypted, and only rows with at least one such value. Each
 * variant marks the corrected values it delivers (REQ-CATX-015): the faction's own first, then each
 * scope's, each standing's and each game faction's in row order.
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogFactionRows implements ExchangeCatalogRowSource {

  /** Orders the factions by their id's text. */
  private static final Comparator<CatalogueFactionFacts> BY_ID_TEXT =
      Comparator.comparing(row -> row.id().toString());

  private final CatalogueFactionReader reader;
  private final CatalogueDisplayNameReader names;
  private final CatalogueCorrectionReader corrections;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.FACTIONS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.empty();
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    List<CatalogueFactionFacts> sorted = new ArrayList<>(reader.allFactions());
    sorted.sort(BY_ID_TEXT);
    Records records =
        new Records(
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.FACTION_REPUTATION),
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.REPUTATION_SCOPE),
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.REPUTATION_STANDING),
            corrections.appliedCorrections(CatalogueCorrectionReader.Kind.GAME_FACTION));
    return switch (variant) {
      case MEMBER -> {
        CatalogueDisplayNameReader.ReputationNames known = names.reputationNames();
        yield sorted.stream().map(faction -> memberRow(faction, known, records)).toList();
      }
      case PUBLIC ->
          sorted.stream()
              .map(faction -> publicRow(faction, records))
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Maps a faction to its member row, every value whatever its origin, with its display names.
   *
   * @param faction the faction
   * @param known the English display names
   * @param records the corrections of the records the row draws from
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogFactionDto memberRow(
      @NotNull CatalogueFactionFacts faction,
      @NotNull CatalogueDisplayNameReader.ReputationNames known,
      @NotNull Records records) {
    ExchangeCatalogRowState state = stateOf(faction);
    ExchangeCatalogRetiredDto retired = state.retired();
    return new ExchangeCatalogFactionDto(
        faction.id(),
        faction.p4kUuid(),
        retired,
        retired == null,
        state.sources(),
        faction.className().value(),
        faction.recordName().value(),
        known.factions().get(faction.p4kUuid()),
        faction.lawful().value(),
        faction.npc().value(),
        faction.contextGuid().value(),
        rule(faction.hostility().value()),
        rule(faction.allied().value()),
        links(listOf(faction.allies().value())),
        links(listOf(faction.enemies().value())),
        listOf(faction.earnedScopeGuids().value()),
        listOf(faction.scopes().value()).stream().map(scope -> memberScope(scope, known)).toList(),
        listOf(faction.perkLists().value()).stream()
            .map(list -> memberPerkList(list, known))
            .toList(),
        faction.gameFactions().stream().map(game -> memberGameFaction(game, known)).toList(),
        records.member(faction));
  }

  /**
   * Maps a faction to its public row: none for a faction a review hid, or without a single value
   * attested as unencrypted. The correction markers never make a row public.
   *
   * @param faction the faction
   * @param records the corrections of the records the row draws from
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogFactionPublicDto> publicRow(
      @NotNull CatalogueFactionFacts faction, @NotNull Records records) {
    ExchangeCatalogRowState state = stateOf(faction);
    if (state.withheldFromPublic()) {
      return Optional.empty();
    }
    List<ExchangeCatalogFactionScopePublicDto> scopes =
        listOf(faction.scopes().unencryptedValue()).stream()
            .map(ExchangeCatalogFactionRows::publicScope)
            .toList();
    List<ExchangeCatalogFactionPerkListPublicDto> perkLists =
        listOf(faction.perkLists().unencryptedValue()).stream()
            .map(ExchangeCatalogFactionRows::publicPerkList)
            .toList();
    List<ExchangeCatalogGameFactionPublicDto> gameFactions =
        publicGameFactions(faction).stream()
            .map(ExchangeCatalogFactionRows::publicGameFaction)
            .toList();
    boolean anyPublic =
        Stream.of(
                    faction.className(),
                    faction.recordName(),
                    faction.lawful(),
                    faction.npc(),
                    faction.contextGuid(),
                    faction.hostility(),
                    faction.allied(),
                    faction.allies(),
                    faction.enemies(),
                    faction.earnedScopeGuids())
                .anyMatch(value -> value.unencryptedValue() != null)
            || !scopes.isEmpty()
            || !perkLists.isEmpty()
            || !gameFactions.isEmpty();
    if (!anyPublic) {
      return Optional.empty();
    }
    return Optional.of(
        new ExchangeCatalogFactionPublicDto(
            faction.id(),
            faction.p4kUuid(),
            state.retired(),
            faction.className().unencryptedValue(),
            faction.recordName().unencryptedValue(),
            faction.lawful().unencryptedValue(),
            faction.npc().unencryptedValue(),
            faction.contextGuid().unencryptedValue(),
            rule(faction.hostility().unencryptedValue()),
            rule(faction.allied().unencryptedValue()),
            links(listOf(faction.allies().unencryptedValue())),
            links(listOf(faction.enemies().unencryptedValue())),
            listOf(faction.earnedScopeGuids().unencryptedValue()),
            scopes,
            perkLists,
            gameFactions,
            records.publicOf(faction)));
  }

  /**
   * Reads a faction's row state; only the P4K knows a faction.
   *
   * @param faction the faction
   * @return the state
   */
  @NotNull
  private static ExchangeCatalogRowState stateOf(@NotNull CatalogueFactionFacts faction) {
    return new ExchangeCatalogRowState(
        true, faction.p4kHiddenAt(), faction.p4kDeletedAt(), false, null, null);
  }

  /**
   * Returns the game factions the public row delivers: those whose link to the faction is attested
   * as unencrypted.
   *
   * @param faction the faction
   * @return the game factions, in row order
   */
  @NotNull
  private static List<CatalogueFactionFacts.GameFaction> publicGameFactions(
      @NotNull CatalogueFactionFacts faction) {
    return faction.gameFactions().stream()
        .filter(game -> game.linkOrigin() == P4kValueOrigin.UNENCRYPTED)
        .toList();
  }

  /**
   * Reads a list that may be absent.
   *
   * @param list the list, or {@code null}
   * @param <T> the entry type
   * @return the list, or an empty one
   */
  @NotNull
  private static <T> List<T> listOf(@Nullable List<T> list) {
    return list == null ? List.of() : list;
  }

  /**
   * Maps a threshold.
   *
   * @param rule the threshold, or {@code null}
   * @return its wire form, or {@code null}
   */
  @Nullable
  private static ExchangeCatalogFactionStandingRuleDto rule(
      @Nullable CatalogueFactionFacts.StandingRule rule) {
    return rule == null
        ? null
        : new ExchangeCatalogFactionStandingRuleDto(
            rule.sourceType(), rule.scopeGuid(), rule.standingGuid());
  }

  /**
   * Maps links to other factions.
   *
   * @param links the links
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogFactionLinkDto> links(
      @NotNull List<CatalogueFactionFacts.FactionLink> links) {
    return links.stream()
        .map(link -> new ExchangeCatalogFactionLinkDto(link.id(), link.guid()))
        .toList();
  }

  /**
   * Maps a scope with its ladder and names to the member form.
   *
   * @param scope the scope
   * @param known the English display names
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogFactionScopeDto memberScope(
      @NotNull CatalogueFactionFacts.Scope scope,
      @NotNull CatalogueDisplayNameReader.ReputationNames known) {
    return new ExchangeCatalogFactionScopeDto(
        scope.guid(),
        scope.className().value(),
        known.scopes().get(scope.guid()),
        scope.scopeName().value(),
        scope.initialReputation().value(),
        scope.reputationCeiling().value(),
        Boolean.TRUE.equals(scope.primary().value()),
        listOf(scope.standings().value()).stream()
            .map(standing ->
                new ExchangeCatalogFactionStandingDto(
                    standing.guid(),
                    standing.className().value(),
                    standing.recordName().value(),
                    known.standings().get(standing.guid()),
                    standing.minReputation().value(),
                    standing.gated().value(),
                    standing.driftReputation().value(),
                    standing.driftTimeHours().value()))
            .toList());
  }

  /**
   * Maps a scope with its ladder to the public form.
   *
   * @param scope the scope
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogFactionScopePublicDto publicScope(
      @NotNull CatalogueFactionFacts.Scope scope) {
    return new ExchangeCatalogFactionScopePublicDto(
        scope.guid(),
        scope.className().unencryptedValue(),
        scope.scopeName().unencryptedValue(),
        scope.initialReputation().unencryptedValue(),
        scope.reputationCeiling().unencryptedValue(),
        scope.primary().unencryptedValue(),
        listOf(scope.standings().unencryptedValue()).stream()
            .map(standing ->
                new ExchangeCatalogFactionStandingPublicDto(
                    standing.guid(),
                    standing.className().unencryptedValue(),
                    standing.recordName().unencryptedValue(),
                    standing.minReputation().unencryptedValue(),
                    standing.gated().unencryptedValue(),
                    standing.driftReputation().unencryptedValue(),
                    standing.driftTimeHours().unencryptedValue()))
            .toList());
  }

  /**
   * Maps a perk list with its perks and their names to the member form.
   *
   * @param list the perk list
   * @param known the English display names
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogFactionPerkListDto memberPerkList(
      @NotNull CatalogueFactionFacts.PerkList list,
      @NotNull CatalogueDisplayNameReader.ReputationNames known) {
    List<String> perkNames = known.perks().getOrDefault(list.guid(), List.of());
    return new ExchangeCatalogFactionPerkListDto(
        list.guid(),
        list.className().value(),
        IntStream.range(0, list.perks().size())
            .mapToObj(index -> {
              CatalogueFactionFacts.Perk perk = list.perks().get(index);
              return new ExchangeCatalogFactionPerkDto(
                  perk.scopeGuid(),
                  perk.standingGuid(),
                  perk.perkType(),
                  perk.perkName(),
                  index < perkNames.size() ? perkNames.get(index) : null,
                  perk.rewardItemId(),
                  perk.rewardItemGuid());
            })
            .toList());
  }

  /**
   * Maps a perk list to the public form, with the perks attested as unencrypted.
   *
   * @param list the perk list
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogFactionPerkListPublicDto publicPerkList(
      @NotNull CatalogueFactionFacts.PerkList list) {
    return new ExchangeCatalogFactionPerkListPublicDto(
        list.guid(),
        list.className().unencryptedValue(),
        list.perks().stream()
            .filter(perk -> perk.origin() == P4kValueOrigin.UNENCRYPTED)
            .map(perk ->
                new ExchangeCatalogFactionPerkPublicDto(
                    perk.scopeGuid(),
                    perk.standingGuid(),
                    perk.perkType(),
                    perk.perkName(),
                    perk.rewardItemId(),
                    perk.rewardItemGuid()))
            .toList());
  }

  /**
   * Maps a game faction with its name to the member form.
   *
   * @param game the game faction
   * @param known the English display names
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogGameFactionDto memberGameFaction(
      @NotNull CatalogueFactionFacts.GameFaction game,
      @NotNull CatalogueDisplayNameReader.ReputationNames known) {
    return new ExchangeCatalogGameFactionDto(
        game.guid(),
        game.className().value(),
        known.gameFactions().get(game.guid()),
        game.factionType().value(),
        game.defaultReaction().value(),
        game.ableToArrest().value(),
        game.policesLawfulTrespass().value(),
        game.policesCriminality().value(),
        game.noLegalRights().value(),
        listOf(game.allyGuids().value()),
        listOf(game.enemyGuids().value()),
        friendlyFire(game, false));
  }

  /**
   * Maps a game faction to the public form.
   *
   * @param game the game faction
   * @return its wire form
   */
  @NotNull
  private static ExchangeCatalogGameFactionPublicDto publicGameFaction(
      @NotNull CatalogueFactionFacts.GameFaction game) {
    return new ExchangeCatalogGameFactionPublicDto(
        game.guid(),
        game.className().unencryptedValue(),
        game.factionType().unencryptedValue(),
        game.defaultReaction().unencryptedValue(),
        game.ableToArrest().unencryptedValue(),
        game.policesLawfulTrespass().unencryptedValue(),
        game.policesCriminality().unencryptedValue(),
        game.noLegalRights().unencryptedValue(),
        listOf(game.allyGuids().unencryptedValue()),
        listOf(game.enemyGuids().unencryptedValue()),
        friendlyFire(game, true));
  }

  /**
   * Maps a game faction's friendly-fire overrides.
   *
   * @param game the game faction
   * @param publicOnly whether only the overrides attested as unencrypted are delivered
   * @return their wire form
   */
  @NotNull
  private static List<ExchangeCatalogGameFactionFriendlyFireDto> friendlyFire(
      @NotNull CatalogueFactionFacts.GameFaction game, boolean publicOnly) {
    return game.friendlyFire().stream()
        .filter(override -> !publicOnly || override.origin() == P4kValueOrigin.UNENCRYPTED)
        .map(override ->
            new ExchangeCatalogGameFactionFriendlyFireDto(
                override.reaction(), override.allowFriendlyFire()))
        .toList();
  }

  /**
   * The corrections of the records a faction row draws from.
   *
   * @param factions the faction reputation records' corrections by GUID
   * @param scopes the scope records' corrections by GUID
   * @param standings the standing records' corrections by GUID
   * @param gameFactions the game faction records' corrections by GUID
   */
  private record Records(
      @NotNull Map<UUID, List<CatalogueCorrection>> factions,
      @NotNull Map<UUID, List<CatalogueCorrection>> scopes,
      @NotNull Map<UUID, List<CatalogueCorrection>> standings,
      @NotNull Map<UUID, List<CatalogueCorrection>> gameFactions) {

    /**
     * Builds a faction row's member markers.
     *
     * @param faction the faction
     * @return the markers
     */
    @NotNull
    List<ExchangeCatalogCorrectionDto> member(@NotNull CatalogueFactionFacts faction) {
      List<ExchangeCatalogCorrectionDto> all = new ArrayList<>();
      for (Placed placed : placed(faction, false)) {
        all.addAll(ExchangeCatalogCorrections.member(placed.corrections(), placed.placement()));
      }
      return all;
    }

    /**
     * Builds a faction row's public markers.
     *
     * @param faction the faction
     * @return the markers
     */
    @NotNull
    List<ExchangeCatalogCorrectionPublicDto> publicOf(@NotNull CatalogueFactionFacts faction) {
      List<ExchangeCatalogCorrectionPublicDto> all = new ArrayList<>();
      for (Placed placed : placed(faction, true)) {
        all.addAll(ExchangeCatalogCorrections.publicOf(placed.corrections(), placed.placement()));
      }
      return all;
    }

    /**
     * Lists the records a row draws from with their placements: the faction's own first, then each
     * scope's, each standing's and each game faction's in the variant's row order.
     *
     * @param faction the faction
     * @param publicOnly whether the row is the public variant
     * @return the records' live corrections with their placements
     */
    @NotNull
    private List<Placed> placed(@NotNull CatalogueFactionFacts faction, boolean publicOnly) {
      List<Placed> placed = new ArrayList<>();
      placed.add(
          new Placed(
              ExchangeCatalogCorrections.of(factions, faction.p4kUuid(), faction.p4kDeletedAt()),
              ExchangeCatalogFactionPlacement.faction(faction, publicOnly)));
      List<CatalogueFactionFacts.Scope> rowScopes =
          listOf(publicOnly ? faction.scopes().unencryptedValue() : faction.scopes().value());
      for (int scope = 0; scope < rowScopes.size(); scope++) {
        CatalogueFactionFacts.Scope current = rowScopes.get(scope);
        placed.add(
            new Placed(
                ExchangeCatalogCorrections.of(scopes, current.guid(), current.p4kDeletedAt()),
                ExchangeCatalogFactionPlacement.scope(scope, current, publicOnly)));
      }
      for (int scope = 0; scope < rowScopes.size(); scope++) {
        CatalogueAttested<List<CatalogueFactionFacts.Standing>> ladder =
            rowScopes.get(scope).standings();
        List<CatalogueFactionFacts.Standing> rungs =
            listOf(publicOnly ? ladder.unencryptedValue() : ladder.value());
        for (int rung = 0; rung < rungs.size(); rung++) {
          CatalogueFactionFacts.Standing current = rungs.get(rung);
          placed.add(
              new Placed(
                  ExchangeCatalogCorrections.of(standings, current.guid(), current.p4kDeletedAt()),
                  ExchangeCatalogFactionPlacement.standing(scope, rung, current, publicOnly)));
        }
      }
      List<CatalogueFactionFacts.GameFaction> rowGames =
          publicOnly ? publicGameFactions(faction) : faction.gameFactions();
      for (int game = 0; game < rowGames.size(); game++) {
        CatalogueFactionFacts.GameFaction current = rowGames.get(game);
        placed.add(
            new Placed(
                ExchangeCatalogCorrections.of(gameFactions, current.guid(), current.p4kDeletedAt()),
                ExchangeCatalogFactionPlacement.gameFaction(game, current, publicOnly)));
      }
      return placed;
    }
  }

  /**
   * One record's live corrections with where they go in the row.
   *
   * @param corrections the record's live corrections
   * @param placement where they go
   */
  private record Placed(
      @NotNull List<CatalogueCorrection> corrections,
      @NotNull ExchangeCatalogFactionPlacement placement) {}
}

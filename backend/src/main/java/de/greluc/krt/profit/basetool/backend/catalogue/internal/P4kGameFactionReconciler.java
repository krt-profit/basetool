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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kMirroredFacts.Fact;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFriendlyFireOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's factions (REQ-P4K-090): each faction is matched by its P4K GUID or added,
 * the P4K's columns are mirrored onto it, a type or reaction the Basetool does not know is stored
 * as {@code null} and reported, and a link to a faction or faction reputation the catalogue does
 * not list is left out. An APPLY attests the origin of each mirrored value and link, and every
 * friendly-fire override carries its own (REQ-P4K-114).
 */
@Component
@RequiredArgsConstructor
public class P4kGameFactionReconciler {

  /** The report field of the faction type. */
  private static final String FACTION_TYPE = "factionType";

  /** The report field of the reaction to a stranger. */
  private static final String DEFAULT_REACTION = "defaultReaction";

  /** The report field of a friendly-fire override's reaction. */
  private static final String FRIENDLY_FIRE_REACTION = "friendlyFireBehaviorOverrides.reactionType";

  /** The report and origin column of the faction type. */
  private static final String FACTION_TYPE_COLUMN = "faction_type";

  /** The report and origin column of the reaction to a stranger. */
  private static final String DEFAULT_REACTION_COLUMN = "default_reaction";

  /** The report and origin column of whether the faction may arrest a player. */
  private static final String ABLE_TO_ARREST = "able_to_arrest";

  /** The report and origin column of whether the faction acts on lawful trespass. */
  private static final String POLICES_LAWFUL_TRESPASS = "polices_lawful_trespass";

  /** The report and origin column of whether the faction acts on crime status. */
  private static final String POLICES_CRIMINALITY = "polices_criminality";

  /** The report and origin column of whether the faction's members have no legal rights. */
  private static final String NO_LEGAL_RIGHTS = "no_legal_rights";

  /** The report and origin column of the faction reputation. */
  private static final String FACTION_REPUTATION_ID = "faction_reputation_id";

  /** The report and origin column of the allies. */
  private static final String ALLY_IDS = "ally_ids";

  /** The report and origin column of the enemies. */
  private static final String ENEMY_IDS = "enemy_ids";

  /** The report column of the friendly-fire overrides. */
  private static final String FRIENDLY_FIRE_COLUMN = "friendly_fire";

  /** The mirrored columns that name no other row. */
  private static final P4kMirroredFacts<P4kGameFactionDto, GameFaction> FACTS =
      new P4kMirroredFacts<>(
          List.of(
              Fact.className(GameFaction::getClassName, GameFaction::setClassName),
              new Fact<>(
                  FACTION_TYPE_COLUMN,
                  GameFaction::getFactionType,
                  GameFaction::setFactionType,
                  record -> known(GameFactionType.class, record.factionType())),
              new Fact<>(
                  DEFAULT_REACTION_COLUMN,
                  GameFaction::getDefaultReaction,
                  GameFaction::setDefaultReaction,
                  record -> known(GameFactionReaction.class, record.defaultReaction())),
              new Fact<>(
                  ABLE_TO_ARREST,
                  GameFaction::getAbleToArrest,
                  GameFaction::setAbleToArrest,
                  P4kGameFactionDto::ableToArrest),
              new Fact<>(
                  POLICES_LAWFUL_TRESPASS,
                  GameFaction::getPolicesLawfulTrespass,
                  GameFaction::setPolicesLawfulTrespass,
                  P4kGameFactionDto::policesLawfulTrespass),
              new Fact<>(
                  POLICES_CRIMINALITY,
                  GameFaction::getPolicesCriminality,
                  GameFaction::setPolicesCriminality,
                  P4kGameFactionDto::policesCriminality),
              new Fact<>(
                  NO_LEGAL_RIGHTS,
                  GameFaction::getNoLegalRights,
                  GameFaction::setNoLegalRights,
                  P4kGameFactionDto::noLegalRights),
              Fact.entries(
                  FRIENDLY_FIRE_COLUMN,
                  GameFaction::getFriendlyFire,
                  GameFaction::setFriendlyFire,
                  record ->
                      record
                          .friendlyFire()
                          .map(overrides ->
                              overrides.stream()
                                  .map(P4kGameFactionReconciler::friendlyFire)
                                  .toList()),
                  override -> override.withP4kValueOrigin(null))));

  private final GameFactionRepository factionRepository;

  /**
   * Reconciles every faction; call it after the faction reputations.
   *
   * @param records the catalogue's factions
   * @param reputations the faction reputations of the run
   * @param context the run
   */
  void reconcile(
      @NotNull List<P4kGameFactionDto> records,
      @NotNull P4kGuidRows<FactionReputation> reputations,
      @NotNull P4kImportContext context) {
    P4kGuidRows<GameFaction> factions = new P4kGuidRows<>(P4kKind.GAME_FACTION, factionRepository);
    P4kMirroredFacts<P4kGameFactionDto, GameFaction> links =
        new P4kMirroredFacts<>(
            List.of(
                reputations.link(
                    FACTION_REPUTATION_ID,
                    GameFaction::getFactionReputationId,
                    GameFaction::setFactionReputationId,
                    P4kGameFactionDto::factionReputationGuid),
                factions.links(
                    ALLY_IDS,
                    GameFaction::getAllyIds,
                    GameFaction::setAllyIds,
                    P4kGameFactionDto::allyGuids),
                factions.links(
                    ENEMY_IDS,
                    GameFaction::getEnemyIds,
                    GameFaction::setEnemyIds,
                    P4kGameFactionDto::enemyGuids)));
    factions.reconcile(
        records,
        GameFaction::new,
        (record, row, writer) -> {
          reportUnknown(record, context);
          writeNames(record, row, writer);
          FACTS.mirror(record, row, writer);
        },
        pending -> {
          pending.attest(FACTS);
          pending.mirror(links);
        },
        context);
  }

  /**
   * Writes a faction's display names, public names of the game the catalogue leads.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   */
  private static void writeNames(
      @NotNull P4kGameFactionDto record, @NotNull GameFaction row, @NotNull P4kRowWriter writer) {
    writer.lead(P4kReportColumns.NAME, row.getName(), record.nameEn(), row::setName);
    writer.lead(
        P4kReportColumns.NAME_DE,
        row.getNameDe(),
        P4kFields.germanName(record.name()),
        row::setNameDe);
    writer.reportUnreadable(P4kReportColumns.NAME, record.name());
  }

  /**
   * Turns a catalogue friendly-fire override into its stored form.
   *
   * @param override the catalogue's override
   * @return the stored override, its reaction {@code null} when the Basetool does not know it
   */
  @NotNull
  private static GameFactionFriendlyFire friendlyFire(@NotNull P4kFriendlyFireOverride override) {
    return new GameFactionFriendlyFire(
        P4kClosedSet.parse(GameFactionReaction.class, override.reaction()),
        override.allowFriendlyFire(),
        override.origin());
  }

  /**
   * Reads a closed-set value; one the Basetool does not know is none.
   *
   * @param type the set
   * @param raw the value as the catalogue writes it
   * @param <E> the set's enum
   * @return the constant, or its gap
   */
  @NotNull
  private static <E extends Enum<E> & P4kClosedSet> P4kSourced<E> known(
      @NotNull Class<E> type, @NotNull P4kSourced<String> raw) {
    return raw.resolve(value -> P4kClosedSet.parse(type, value));
  }

  /**
   * Reports the types and reactions of a faction the Basetool does not know (REQ-P4K-003).
   *
   * @param record the record
   * @param context the run
   */
  private static void reportUnknown(
      @NotNull P4kGameFactionDto record, @NotNull P4kImportContext context) {
    reportUnknown(
        GameFactionType.class, record.factionType().value(), record, FACTION_TYPE, context);
    reportUnknown(
        GameFactionReaction.class,
        record.defaultReaction().value(),
        record,
        DEFAULT_REACTION,
        context);
    List<P4kFriendlyFireOverride> overrides = record.friendlyFire().value();
    if (overrides != null) {
      overrides.forEach(override ->
          reportUnknown(
              GameFactionReaction.class,
              override.reaction(),
              record,
              FRIENDLY_FIRE_REACTION,
              context));
    }
  }

  private static <E extends Enum<E> & P4kClosedSet> void reportUnknown(
      @NotNull Class<E> type,
      @Nullable String raw,
      @NotNull P4kGameFactionDto record,
      @NotNull String field,
      @NotNull P4kImportContext context) {
    if (raw != null && P4kClosedSet.isUnknown(type, raw)) {
      context.getReport().unknownValue(P4kKind.GAME_FACTION, record, field, raw);
    }
  }
}

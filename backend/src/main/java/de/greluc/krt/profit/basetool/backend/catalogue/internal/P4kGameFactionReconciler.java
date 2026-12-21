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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFriendlyFireOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
    factions.reconcile(
        records,
        GameFaction::new,
        (record, row, writer) -> write(record, row, writer, context),
        pending -> link(pending, factions, reputations),
        context);
  }

  /**
   * Writes a faction's own columns and reports a type or reaction the Basetool does not know.
   *
   * @param record the record
   * @param row the row
   * @param writer writes and logs each column
   * @param context the run
   */
  private static void write(
      @NotNull P4kGameFactionDto record,
      @NotNull GameFaction row,
      @NotNull P4kRowWriter writer,
      @NotNull P4kImportContext context) {
    writer.mirror(
        P4kReportColumns.CLASS_NAME, row.getClassName(), record.className(), row::setClassName);
    writer.lead(P4kReportColumns.NAME, row.getName(), record.nameEn(), row::setName);
    writer.lead(
        P4kReportColumns.NAME_DE,
        row.getNameDe(),
        P4kFields.germanName(record.name()),
        row::setNameDe);
    writer.mirror(
        FACTION_TYPE_COLUMN,
        row.getFactionType(),
        known(GameFactionType.class, record.factionType().value(), record, FACTION_TYPE, context),
        row::setFactionType);
    writer.mirror(
        DEFAULT_REACTION_COLUMN,
        row.getDefaultReaction(),
        known(
            GameFactionReaction.class,
            record.defaultReaction().value(),
            record,
            DEFAULT_REACTION,
            context),
        row::setDefaultReaction);
    writer.mirror(
        ABLE_TO_ARREST, row.getAbleToArrest(), record.ableToArrest().value(), row::setAbleToArrest);
    writer.mirror(
        POLICES_LAWFUL_TRESPASS,
        row.getPolicesLawfulTrespass(),
        record.policesLawfulTrespass().value(),
        row::setPolicesLawfulTrespass);
    writer.mirror(
        POLICES_CRIMINALITY,
        row.getPolicesCriminality(),
        record.policesCriminality().value(),
        row::setPolicesCriminality);
    writer.mirror(
        NO_LEGAL_RIGHTS,
        row.getNoLegalRights(),
        record.noLegalRights().value(),
        row::setNoLegalRights);
    writer.lead(
        "friendly_fire",
        row.getFriendlyFire(),
        friendlyFire(record, context),
        row::setFriendlyFire,
        overrides -> String.valueOf(overrides.size()));
  }

  /**
   * Reads the friendly-fire overrides, each with its origin, reporting a reaction the Basetool does
   * not know.
   *
   * @param record the record
   * @param context the run
   * @return the overrides in the catalogue's order, or {@code null} when it states no list
   */
  @Nullable
  private static List<GameFactionFriendlyFire> friendlyFire(
      @NotNull P4kGameFactionDto record, @NotNull P4kImportContext context) {
    List<P4kFriendlyFireOverride> overrides = record.friendlyFire();
    if (overrides == null) {
      return null;
    }
    List<GameFactionFriendlyFire> out = new ArrayList<>(overrides.size());
    for (P4kFriendlyFireOverride override : overrides) {
      out.add(
          new GameFactionFriendlyFire(
              known(
                  GameFactionReaction.class,
                  override.reaction(),
                  record,
                  FRIENDLY_FIRE_REACTION,
                  context),
              override.allowFriendlyFire(),
              override.origin()));
    }
    return out;
  }

  /**
   * Reads a closed-set value, reporting one the Basetool does not know (REQ-P4K-003).
   *
   * @param type the set
   * @param raw the value as the catalogue writes it, or {@code null}
   * @param record the record
   * @param field the catalogue field
   * @param context the run
   * @param <E> the set's enum
   * @return the constant, or {@code null} for no value and an unknown one
   */
  @Nullable
  private static <E extends Enum<E> & P4kClosedSet> E known(
      @NotNull Class<E> type,
      @Nullable String raw,
      @NotNull P4kGameFactionDto record,
      @NotNull String field,
      @NotNull P4kImportContext context) {
    E value = P4kClosedSet.parse(type, raw);
    if (raw != null && value == null) {
      context.getReport().unknownValue(P4kKind.GAME_FACTION, record, field, raw);
    }
    return value;
  }

  /**
   * Sets a faction's faction reputation, allies and enemies and, in an APPLY, attests the origins
   * of its columns.
   *
   * @param pending the faction of the run
   * @param factions the factions of the run
   * @param reputations the faction reputations of the run
   */
  private static void link(
      @NotNull P4kGuidRows.Pending<P4kGameFactionDto, GameFaction> pending,
      @NotNull P4kGuidRows<GameFaction> factions,
      @NotNull P4kGuidRows<FactionReputation> reputations) {
    GameFaction row = pending.row();
    P4kGameFactionDto record = pending.record();
    UUID reputation = reputations.known(record.factionReputationGuid().value());
    pending.link(
        FACTION_REPUTATION_ID,
        reputations.guidOf(row.getFactionReputationId()),
        reputation,
        guid -> row.setFactionReputationId(reputations.idOf(guid)));
    List<UUID> allies = knownFactions(factions, record.allyGuids());
    pending.links(
        ALLY_IDS,
        factions.guidsOf(row.getAllyIds()),
        allies,
        guids -> row.setAllyIds(factions.idsOf(guids)));
    List<UUID> enemies = knownFactions(factions, record.enemyGuids());
    pending.links(
        ENEMY_IDS,
        factions.guidsOf(row.getEnemyIds()),
        enemies,
        guids -> row.setEnemyIds(factions.idsOf(guids)));
    if (!pending.context().isApply()) {
      return;
    }
    row.setP4kValueOrigins(
        row.getP4kValueOrigins()
            .confirm(
                P4kReportColumns.CLASS_NAME,
                row.getClassName(),
                record.className(),
                record.identityOrigin())
            .confirm(
                FACTION_TYPE_COLUMN,
                row.getFactionType(),
                P4kClosedSet.parse(GameFactionType.class, record.factionType().value()),
                record.factionType().origin())
            .confirm(
                DEFAULT_REACTION_COLUMN,
                row.getDefaultReaction(),
                P4kClosedSet.parse(GameFactionReaction.class, record.defaultReaction().value()),
                record.defaultReaction().origin())
            .confirm(
                ABLE_TO_ARREST,
                row.getAbleToArrest(),
                record.ableToArrest().value(),
                record.ableToArrest().origin())
            .confirm(
                POLICES_LAWFUL_TRESPASS,
                row.getPolicesLawfulTrespass(),
                record.policesLawfulTrespass().value(),
                record.policesLawfulTrespass().origin())
            .confirm(
                POLICES_CRIMINALITY,
                row.getPolicesCriminality(),
                record.policesCriminality().value(),
                record.policesCriminality().origin())
            .confirm(
                NO_LEGAL_RIGHTS,
                row.getNoLegalRights(),
                record.noLegalRights().value(),
                record.noLegalRights().origin())
            .confirm(
                FACTION_REPUTATION_ID,
                row.getFactionReputationId(),
                reputations.idOf(reputation),
                record.factionReputationGuid().origin())
            .confirm(
                ALLY_IDS,
                row.getAllyIds(),
                allies == null ? null : factions.idsOf(allies),
                record.alliesOrigin())
            .confirm(
                ENEMY_IDS,
                row.getEnemyIds(),
                enemies == null ? null : factions.idsOf(enemies),
                record.enemiesOrigin()));
  }

  /**
   * Keeps the GUIDs of a catalogue list that name factions of the run.
   *
   * @param factions the factions of the run
   * @param guids the catalogue's GUID texts, or {@code null} when it states no list
   * @return the known GUIDs in order, or {@code null} for no list
   */
  @Nullable
  private static List<UUID> knownFactions(
      @NotNull P4kGuidRows<GameFaction> factions, @Nullable List<String> guids) {
    return guids == null ? null : factions.known(guids);
  }
}

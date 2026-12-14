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
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Imports the catalogue's factions (REQ-P4K-090): each faction is matched by its P4K GUID or added,
 * the P4K's columns are mirrored onto it, a type or reaction the Basetool does not know is stored
 * as {@code null} and reported, and a link to a faction or faction reputation the catalogue does
 * not list is left out.
 */
@Component
@RequiredArgsConstructor
public class P4kGameFactionReconciler {

  /** The report column of the faction type. */
  private static final String FACTION_TYPE = "factionType";

  /** The report column of the reaction to a stranger. */
  private static final String DEFAULT_REACTION = "defaultReaction";

  /** The report column of a friendly-fire override's reaction. */
  private static final String FRIENDLY_FIRE_REACTION = "friendlyFireBehaviorOverrides.reactionType";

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
        "faction_type",
        row.getFactionType(),
        known(GameFactionType.class, record.factionType(), record, FACTION_TYPE, context),
        row::setFactionType);
    writer.mirror(
        "default_reaction",
        row.getDefaultReaction(),
        known(
            GameFactionReaction.class, record.defaultReaction(), record, DEFAULT_REACTION, context),
        row::setDefaultReaction);
    writer.mirror(
        "able_to_arrest", row.getAbleToArrest(), record.ableToArrest(), row::setAbleToArrest);
    writer.mirror(
        "polices_lawful_trespass",
        row.getPolicesLawfulTrespass(),
        record.policesLawfulTrespass(),
        row::setPolicesLawfulTrespass);
    writer.mirror(
        "polices_criminality",
        row.getPolicesCriminality(),
        record.policesCriminality(),
        row::setPolicesCriminality);
    writer.mirror(
        "no_legal_rights", row.getNoLegalRights(), record.noLegalRights(), row::setNoLegalRights);
    writer.lead(
        "friendly_fire",
        row.getFriendlyFire(),
        friendlyFire(record, context),
        row::setFriendlyFire,
        overrides -> String.valueOf(overrides.size()));
  }

  /**
   * Reads the friendly-fire overrides, reporting a reaction the Basetool does not know.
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
              override.allowFriendlyFire()));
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
   * Sets a faction's faction reputation, allies and enemies.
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
    pending.link(
        "faction_reputation_id",
        reputations.guidOf(row.getFactionReputationId()),
        reputations.known(record.factionReputationGuid()),
        guid -> row.setFactionReputationId(reputations.idOf(guid)));
    List<String> allies = record.allyGuids();
    pending.links(
        "ally_ids",
        factions.guidsOf(row.getAllyIds()),
        allies == null ? null : factions.known(allies),
        guids -> row.setAllyIds(factions.idsOf(guids)));
    List<String> enemies = record.enemyGuids();
    pending.links(
        "enemy_ids",
        factions.guidsOf(row.getEnemyIds()),
        enemies == null ? null : factions.known(enemies),
        guids -> row.setEnemyIds(factions.idsOf(guids)));
  }
}

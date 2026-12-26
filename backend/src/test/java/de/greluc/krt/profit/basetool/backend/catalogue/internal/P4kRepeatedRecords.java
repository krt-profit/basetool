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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Lists every record of a kind twice, under one GUID and two class names. */
final class P4kRepeatedRecords {

  /** The class name of each first record ends in it. */
  static final String FIRST = "_first";

  /** The class name of each second record ends in it. */
  static final String SECOND = "_second";

  /** What the number of a second record is ahead of the first one's, past every number stated. */
  private static final long NUMBER_STEP = 10_000_000L;

  private static final String VALUE = "value";
  private static final String RECORD_INDEX = "recordIndex";

  /** Non-instantiable holder of static helpers. */
  private P4kRepeatedRecords() {}

  /**
   * Renames every record of a kind and appends a second one of its GUID, with a record number and a
   * class name of its own.
   *
   * @param root the catalogue tree
   * @param kind the kind, not {@link P4kKind#SHIP_PLEDGE}, whose entries carry no GUID
   * @return the number of second records
   */
  static int repeat(@NotNull ObjectNode root, @NotNull P4kKind kind) {
    ArrayNode rows = P4kReducedRecords.rows(root, dataset(kind));
    List<JsonNode> first = rows.valueStream().toList();
    for (JsonNode row : first) {
      ObjectNode second = (ObjectNode) row.deepCopy();
      append(second, classField(kind), SECOND);
      renumber(second);
      rows.add(second);
      append((ObjectNode) row, classField(kind), FIRST);
    }
    return first.size();
  }

  private static void append(
      @NotNull ObjectNode row, @NotNull String field, @NotNull String ending) {
    JsonNode cell = row.get(field);
    if (cell.isString()) {
      row.put(field, cell.stringValue() + ending);
    } else {
      ((ObjectNode) cell).put(VALUE, cell.get(VALUE).stringValue() + ending);
    }
  }

  private static void renumber(@NotNull ObjectNode row) {
    if (row.get(RECORD_INDEX) instanceof ObjectNode cell) {
      cell.put(VALUE, cell.get(VALUE).asLong() + NUMBER_STEP);
    }
    if (row.get("source") instanceof ObjectNode source && source.has(RECORD_INDEX)) {
      source.put(RECORD_INDEX, source.get(RECORD_INDEX).asLong() + NUMBER_STEP);
    }
  }

  @NotNull
  private static String classField(@NotNull P4kKind kind) {
    if (kind == P4kKind.SHOP) {
      return "entityName";
    }
    return kind == P4kKind.CONTRACT ? "debugName" : "className";
  }

  @NotNull
  private static String dataset(@NotNull P4kKind kind) {
    return switch (kind) {
      case MANUFACTURER -> P4kReducedRecords.MANUFACTURERS;
      case ITEM -> P4kReducedRecords.ITEMS;
      case SHIP -> P4kReducedRecords.SHIPS;
      case COMMODITY -> P4kReducedRecords.COMMODITIES;
      case BLUEPRINT -> P4kReducedRecords.BLUEPRINTS;
      case STARMAP_OBJECT -> P4kReducedRecords.STARMAP_OBJECTS;
      case SHOP -> P4kReducedRecords.SHOPS;
      case RESOURCE_GROUP -> P4kReducedRecords.RESOURCE_GROUPS;
      case BLUEPRINT_CATEGORY -> "definitions.blueprintCategories";
      case SHIP_PLEDGE -> throw new IllegalArgumentException("A pledge entry carries no GUID.");
      case REPUTATION_STANDING -> "definitions.reputationStandings";
      case REPUTATION_SCOPE -> "definitions.reputationScopes";
      case REPUTATION_CONTEXT -> "definitions.reputationContexts";
      case FACTION_REPUTATION -> "definitions.factionReputations";
      case REPUTATION_PERK_LIST -> "definitions.reputationPerks";
      case GAME_FACTION -> "definitions.factions";
      case BLUEPRINT_POOL -> "definitions.blueprintPools";
      case CONTRACT -> "projections.contracts";
      case CONTRACT_SCENARIO -> "contractScenarios";
      case RESOURCE_TYPE -> P4kReducedRecords.RESOURCE_TYPES;
      case CARGO_LOADING_RULE -> "configurations.cargoLoadingGlobals";
    };
  }
}

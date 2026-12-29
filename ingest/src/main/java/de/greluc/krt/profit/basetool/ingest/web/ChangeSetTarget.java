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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.CHANGES;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.MEMBER_LOADOUTS;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.NOTES;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Where a change set goes and how it is held for the member's confirmation.
 *
 * @param resource the resource's name in a staged mass change
 * @param definition the change set's definition in {@code change-set.schema.json}
 * @param path the backend path below the exchange's root
 * @param loadoutId the loadout whose notes the set changes, or {@code null} for every other set
 * @param keyKept whether the backend keeps the request's {@code Idempotency-Key} with the result
 */
record ChangeSetTarget(
    @NotNull String resource,
    @NotNull String definition,
    @NotNull String path,
    @Nullable String loadoutId,
    boolean keyKept) {

  /** The resource of the org stock's writes, which lie outside {@code /me}. */
  private static final String ORG_STOCK = "org-stock";

  /** The resource of the private loadout notes (REQ-LXCH-007). */
  private static final String LOADOUT_NOTES = "loadout-notes";

  /** The field that names the loadout in a staged set of notes, which has no path. */
  private static final String LOADOUT_ID = "loadoutId";

  /**
   * The target of a change set to one of the member's feeds.
   *
   * @param resource the segment below {@code /me}, also the resource's name
   * @param definition the change set's definition
   * @return the target
   */
  static @NotNull ChangeSetTarget of(@NotNull String resource, @NotNull String definition) {
    return new ChangeSetTarget(resource, definition, "/me/" + resource + CHANGES, null, false);
  }

  /**
   * The target of a change set to the org stock, whose repeat gets the first result (REQ-XCH-045).
   *
   * @return the target
   */
  static @NotNull ChangeSetTarget ofOrgStock() {
    return new ChangeSetTarget(
        ORG_STOCK, "orgStockChangeSet", "/" + ORG_STOCK + CHANGES, null, true);
  }

  /**
   * The target of a change set to the notes of one loadout.
   *
   * @param loadoutId the loadout
   * @return the target
   */
  static @NotNull ChangeSetTarget ofLoadoutNotes(@NotNull String loadoutId) {
    return new ChangeSetTarget(
        LOADOUT_NOTES,
        LoadoutChangeSetLimits.NOTES_DEFINITION,
        MEMBER_LOADOUTS + "/" + loadoutId + NOTES + CHANGES,
        loadoutId,
        false);
  }

  /**
   * Returns the change set as it is staged and told apart from others: with the loadout of a set of
   * notes in it.
   *
   * @param body the change set as it is relayed
   * @return the same set, or a copy that names the loadout
   */
  @NotNull
  JsonNode stageable(@NotNull JsonNode body) {
    return loadoutId == null || !(body instanceof ObjectNode set)
        ? body
        : set.deepCopy().put(LOADOUT_ID, loadoutId);
  }
}

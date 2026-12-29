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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One change set of a client to the loadouts of a scene's ship. Each op names the counters the ops
 * before it leave, so only a loadout stored before the set can be renamed, deleted or marked.
 */
final class ExchangeLoadoutChangeSet {

  private final ExchangeLoadoutUndoScene scene;
  private final ExchangeLoadoutStage by;
  private final List<String> ops = new ArrayList<>();

  /** How often the set renames each loadout. */
  private final Map<UUID, Long> renames = new HashMap<>();

  private UUID active;
  private long markVersion;

  /**
   * Starts an empty change set.
   *
   * @param scene the ship
   * @param by the client's stage
   */
  ExchangeLoadoutChangeSet(
      @NotNull ExchangeLoadoutUndoScene scene, @NotNull ExchangeLoadoutStage by) {
    this.scene = scene;
    this.by = by;
    active = scene.active();
    markVersion = scene.markVersion();
  }

  /**
   * Creates a loadout.
   *
   * @param name its name
   * @param gun the item in the slot {@link ExchangeLoadoutStage#NOSE}, or {@code null} for none
   * @return this change set
   */
  @NotNull
  ExchangeLoadoutChangeSet create(@NotNull String name, @Nullable UUID gun) {
    String slots =
        gun == null
            ? ""
            : ",\"slots\":[{\"slot\":\"%s\",\"itemBt\":\"%s\"}]"
                .formatted(ExchangeLoadoutStage.NOSE, gun);
    ops.add(
        "{\"op\":\"create\",\"externalId\":\"%s\",\"shipId\":\"%s\",\"name\":\"%s\"%s}"
            .formatted(UUID.randomUUID(), scene.ship, name, slots));
    return this;
  }

  /**
   * Renames a loadout.
   *
   * @param loadout the loadout
   * @param name its new name
   * @return this change set
   */
  @NotNull
  ExchangeLoadoutChangeSet rename(@NotNull UUID loadout, @NotNull String name) {
    ops.add(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":%d,\"name\":\"%s\"}"
            .formatted(loadout, labelVersion(loadout), name));
    renames.merge(loadout, 1L, Long::sum);
    return this;
  }

  /**
   * Deletes a loadout and with it the mark it has.
   *
   * @param loadout the loadout
   * @return this change set
   */
  @NotNull
  ExchangeLoadoutChangeSet delete(@NotNull UUID loadout) {
    ops.add(
        "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":%d}"
            .formatted(
                loadout, labelVersion(loadout), scene.counter(loadout, "equipment_version")));
    if (loadout.equals(active)) {
      moveMark(null);
    }
    return this;
  }

  /**
   * Marks a loadout active that is not.
   *
   * @param loadout the loadout, or {@code null} for none
   * @return this change set
   */
  @NotNull
  ExchangeLoadoutChangeSet mark(@Nullable UUID loadout) {
    ops.add(
        "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":%s,\"activeVersion\":%d}"
            .formatted(scene.ship, loadout == null ? null : "\"" + loadout + "\"", markVersion));
    moveMark(loadout);
    return this;
  }

  /**
   * Sends the ops, all of which the exchange applies.
   *
   * @throws Exception when the request cannot be performed
   */
  void send() throws Exception {
    scene.apply(by, ops);
  }

  private long labelVersion(@NotNull UUID loadout) {
    return scene.counter(loadout, "label_version") + renames.getOrDefault(loadout, 0L);
  }

  private void moveMark(@Nullable UUID loadout) {
    active = loadout;
    markVersion++;
  }
}

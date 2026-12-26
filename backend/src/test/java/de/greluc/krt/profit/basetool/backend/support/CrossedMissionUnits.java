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

package de.greluc.krt.profit.basetool.backend.support;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Two committed units of one planned mission, for a race of a write that releases both from their
 * ships against a writer that locks the units in ascending id order. The unit with the higher id is
 * stored first and carries the ship the write under test releases first.
 */
public final class CrossedMissionUnits {

  private final JdbcTemplate jdbc;
  private final UUID low = LockRace.lowId();
  private final UUID high = LockRace.highId();

  private CrossedMissionUnits(@NotNull JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Stores the mission and its units.
   *
   * @param jdbc the test's database
   * @param committed the record that removes the mission after the test
   * @param releasedFirst the ship the write releases first, carried by the higher unit
   * @param releasedLast the ship the write releases last, carried by the lower unit; the same ship
   *     for a write that releases one ship from both
   * @return the units
   */
  public static @NotNull CrossedMissionUnits carrying(
      @NotNull JdbcTemplate jdbc,
      @NotNull CommittedRows committed,
      @NotNull UUID releasedFirst,
      @NotNull UUID releasedLast) {
    CrossedMissionUnits units = new CrossedMissionUnits(jdbc);
    UUID mission = committed.mission(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO mission (id, name, status, version) VALUES (?, 'Crossed units', 'PLANNED', 0)",
        mission);
    units.store(mission, units.high, releasedFirst);
    units.store(mission, units.low, releasedLast);
    return units;
  }

  /**
   * Lets a write wait for the lower unit while a writer that holds it goes on to the higher one. A
   * write that holds the higher unit already deadlocks here.
   *
   * @param race the race
   * @param caller the member the write runs as, or {@code null} for none
   * @param write the write under test, which opens its own transaction
   * @param <T> the write's result
   * @return the write's result
   * @throws Exception when the write failed or did not end in time
   */
  public <T> T besideAUnitWriter(
      @NotNull LockRace race, @Nullable LockRace.Caller caller, @NotNull Supplier<T> write)
      throws Exception {
    return race.whileLockIsAwaited(() -> lock(low), null, () -> lock(high), caller, write);
  }

  /**
   * Reads the ships the units carry.
   *
   * @return one entry per unit, {@code null} for a unit without a ship
   */
  public @NotNull List<@Nullable UUID> ships() {
    return jdbc.queryForList(
        "SELECT ship_id FROM mission_unit WHERE id IN (?, ?)", UUID.class, low, high);
  }

  private void store(@NotNull UUID mission, @NotNull UUID unit, @NotNull UUID ship) {
    jdbc.update(
        "INSERT INTO mission_unit (id, mission_id, ship_id, name, high_value_unit, version)"
            + " VALUES (?, ?, ?, 'Alpha', false, 0)",
        unit,
        mission,
        ship);
  }

  private @NotNull List<UUID> lock(@NotNull UUID unit) {
    return jdbc.queryForList(
        "SELECT id FROM mission_unit WHERE id = ? FOR UPDATE", UUID.class, unit);
  }
}

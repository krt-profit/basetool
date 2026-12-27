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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemFactValue;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Commits quantum drives and hangar ships whose active loadout brings one. */
public final class FittedDrives {

  private static final String SLOT = "drive";

  private final EntityManager entities;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transaction;
  private final CommittedRows committed;

  /**
   * Uses the application's database.
   *
   * @param context the application under test
   * @param committed removes the drives after the test
   */
  public FittedDrives(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    entities = context.getBean(EntityManager.class);
    jdbc = context.getBean(JdbcTemplate.class);
    transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    this.committed = committed;
  }

  /**
   * Stores a drive of size 1.
   *
   * @param name its name
   * @param values its values
   * @return its id
   */
  @NotNull
  public UUID drive(@NotNull String name, @NotNull QuantumDrive values) {
    UUID id =
        Objects.requireNonNull(
            transaction.execute(_ -> {
              GameItem item = new GameItem();
              item.setName(name);
              item.setP4kType("QuantumDrive");
              item.setP4kSize(1);
              entities.persist(item);
              GameItemStat speed = new GameItemStat();
              speed.setGameItem(item);
              speed.setProperty(BlueprintStatProperty.QUANTUM_SPEED);
              speed.setBaseValue(values.driveSpeed());
              speed.setSource(GameItemStatSource.P4K);
              entities.persist(speed);
              Map.of(
                      GameItemFact.QUANTUM_ENGAGE_SPEED, values.engageSpeed(),
                      GameItemFact.QUANTUM_STAGE_ONE_ACCEL_RATE, values.stageOneAcceleration(),
                      GameItemFact.QUANTUM_STAGE_TWO_ACCEL_RATE, values.stageTwoAcceleration(),
                      GameItemFact.QUANTUM_SPOOL_UP_TIME, values.spoolUpSeconds(),
                      GameItemFact.QUANTUM_COOLDOWN_TIME, values.cooldownSeconds())
                  .forEach((fact, value) -> entities.persist(factOf(item, fact, value)));
              return item.getId();
            }));
    jdbc.update(
        "INSERT INTO game_item_tags (game_item_id, tags, required_tags) VALUES (?, '{}', '{}')",
        id);
    return committed.gameItem(id);
  }

  /**
   * Gives a ship type a slot for a drive of size 1 and leaves it empty.
   *
   * @param shipType the ship type, without any slot yet
   */
  public void slotIn(@NotNull UUID shipType) {
    jdbc.update(
        """
        INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, min_size, max_size,
          types, flags, port_tags, required_tags)
        VALUES (?, ?, 0, ?, 1, 1, ARRAY['QuantumDrive'], '{}', '{}', '{}')
        """,
        UUID.randomUUID(),
        shipType,
        SLOT);
    jdbc.update(
        "UPDATE ship_type SET item_port_tags = '{}', required_item_tags = '{}' WHERE id = ?",
        shipType);
  }

  /**
   * Marks a loadout active that puts a drive into the slot.
   *
   * @param ship the hangar ship
   * @param drive the drive, or {@code null} to leave the slot empty
   */
  public void fit(@NotNull UUID ship, @Nullable UUID drive) {
    jdbc.update(
        "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at) VALUES (?, ?, now())",
        ship,
        stored(ship, drive));
  }

  /**
   * Stores a loadout that puts a drive into the slot and marks none.
   *
   * @param ship the hangar ship
   * @param drive the drive, or {@code null} to leave the slot empty
   * @return the loadout
   */
  @NotNull
  public UUID stored(@NotNull UUID ship, @Nullable UUID drive) {
    UUID loadout = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?,"
            + " (SELECT count(*) + 1 FROM ship_loadout WHERE ship_id = ?), ?)",
        loadout,
        ship,
        ship,
        "Fitted " + loadout);
    jdbc.update(
        "INSERT INTO ship_loadout_entry (id, loadout_id, slot_path, item_id, acquisition)"
            + " VALUES (?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        loadout,
        SLOT,
        drive,
        drive == null ? null : "UNKNOWN");
    return loadout;
  }

  @NotNull
  private static GameItemFactValue factOf(
      @NotNull GameItem item, @NotNull GameItemFact fact, double value) {
    GameItemFactValue stored = new GameItemFactValue();
    stored.setGameItem(item);
    stored.setFact(fact);
    stored.setFactValue(value);
    stored.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
    return stored;
  }
}

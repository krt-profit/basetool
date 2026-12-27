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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;

/**
 * A loadout whose default parts add up to 24 alpha damage and 1,000 shield points, with members who
 * own a ship of the same type.
 *
 * @param context the test's application context
 * @param hangar the members and ships
 * @param parts the ship type with its slots
 */
public record ValuedLoadout(
    @NotNull ApplicationContext context,
    @NotNull HangarFixtures hangar,
    @NotNull EquipmentFixtures parts) {

  /** The Build the values are read from. */
  public static final String BUILD = "4.4.0-live.1";

  /** The formula version the values are calculated with. */
  public static final int FORMULA_VERSION = LoadoutCalculator.FORMULA_VERSION;

  /** The alpha damage of the default parts. */
  public static final double ALPHA = 24.0;

  /**
   * A member with a loadout on a ship of the type.
   *
   * @param member the member
   * @param ship the ship
   * @param id the loadout
   */
  public record Held(@NotNull User member, @NotNull Ship ship, @NotNull UUID id) {}

  /**
   * Stores the ship type with valued parts.
   *
   * @param context the test's application context
   * @return the fixture
   */
  public static @NotNull ValuedLoadout of(@NotNull ApplicationContext context) {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Valued" + UUID.randomUUID());
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    parts.dropPort("wing");
    parts.importBuild(BUILD);
    PartValueFixtures values = new PartValueFixtures(context.getBean(EntityManager.class));
    values.gun(parts.gun, 10.0, 2.0, 600.0);
    values.gun(parts.otherGun, 30.0, 0.0, 300.0);
    values.stat(parts.shield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 1000.0);
    return new ValuedLoadout(context, hangar, parts);
  }

  /**
   * Gives a new member a ship with a loadout.
   *
   * @param name the member's name
   * @return the member with both
   */
  public @NotNull Held held(@NotNull String name) {
    User member = hangar.user(name);
    Ship ship = hangar.ship(member, parts.type);
    UUID id =
        context
            .getBean(LoadoutService.class)
            .create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null))
            .id();
    return new Held(member, ship, id);
  }

  /**
   * Names the ship type.
   *
   * @return the type every ship of the fixture has
   */
  public @NotNull ShipType type() {
    return parts.type;
  }

  /**
   * Names the alpha damage of the type for the current Build and formula version.
   *
   * @return the value
   */
  @NotNull
  ReportedValue alpha() {
    return new ReportedValue(parts.type.getId(), LoadoutValueKind.ALPHA, BUILD, FORMULA_VERSION);
  }

  /**
   * Reports the alpha damage of the default parts.
   *
   * @param reporter who reports it
   * @param shown the number the game showed
   * @param text the sentence, or {@code null}
   */
  void report(@NotNull Held reporter, double shown, @Nullable String text) {
    context
        .getBean(LoadoutValueReportService.class)
        .report(
            reporter.member().getId(),
            reporter.id(),
            new LoadoutValueReportRequest(
                LoadoutValueKind.ALPHA, shown, text, List.of(), List.of()));
  }
}

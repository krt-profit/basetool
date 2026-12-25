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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;

/**
 * A stored loadout its owner may share, for tests outside the package.
 *
 * @param id the loadout
 * @param owner its owner
 */
public record SharableLoadout(@NotNull UUID id, @NotNull User owner) {

  /**
   * Stores a loadout on a ship of a new member.
   *
   * @param context the test's application context
   * @return the loadout
   */
  public static @NotNull SharableLoadout of(@NotNull ApplicationContext context) {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Sharable" + UUID.randomUUID());
    ShipType type = LoadoutFixtures.of(context).withPorts(hangar.shipType("Gladius", true));
    User owner = hangar.user("owner");
    UUID ship = hangar.ship(owner, type).getId();
    UUID loadout =
        context
            .getBean(LoadoutService.class)
            .create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null))
            .id();
    return new SharableLoadout(loadout, owner);
  }
}

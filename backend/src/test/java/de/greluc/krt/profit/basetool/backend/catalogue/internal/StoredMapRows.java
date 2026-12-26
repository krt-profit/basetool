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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import jakarta.persistence.EntityManager;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;

/** Stores the rows the starmap reads, all in one star system. */
@RequiredArgsConstructor
class StoredMapRows {

  static final String SYSTEM = "Maptest";

  private final EntityManager entities;

  /** Stores the star system. */
  StarSystem system() {
    StarSystem system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    entities.persist(system);
    return system;
  }

  /** Stores an object in the test system and changes it first. */
  StarmapObject stored(Consumer<StarmapObject> changes) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("MapTest");
    object.setName("Map Test");
    object.setNameDe("Kartentest");
    object.setType("Manmade");
    object.setStarSystem(SYSTEM.toLowerCase(Locale.ROOT));
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setHideInStarmap(false);
    changes.accept(object);
    entities.persist(object);
    entities.flush();
    return object;
  }

  /** Stores a space station linked to an object. */
  void station(StarmapObject object, Consumer<SpaceStation> changes) {
    SpaceStation station = new SpaceStation();
    station.setName("Map Station");
    station.setStarSystemName(SYSTEM);
    changes.accept(station);
    entities.persist(station);
    link("space_station", station.getId(), object);
  }

  /** Links a UEX row to an object. */
  void link(String table, UUID id, StarmapObject object) {
    update("UPDATE " + table + " SET starmap_object_id = ?1 WHERE id = ?2", object.getId(), id);
  }

  /** Runs an update that must reach one row. */
  void update(String sql, UUID value, UUID id) {
    entities.flush();
    assertThat(
            entities
                .createNativeQuery(sql)
                .setParameter(1, value)
                .setParameter(2, id)
                .executeUpdate())
        .isEqualTo(1);
  }

  /** Stores a commodity terminal and changes it first. */
  Terminal terminal(Consumer<Terminal> changes, String name) {
    Terminal terminal = new Terminal();
    terminal.setName(name);
    terminal.setCode("DSK");
    terminal.setType("commodity");
    terminal.setStarSystemName(SYSTEM);
    changes.accept(terminal);
    entities.persist(terminal);
    return terminal;
  }

  /** Stores a bar and changes it first. */
  Shop shop(String key, Consumer<Shop> changes) {
    Shop shop = new Shop();
    shop.setShopKey(key);
    shop.setP4kUuid(UUID.randomUUID());
    shop.setKind(P4kShopKind.BAR);
    changes.accept(shop);
    entities.persist(shop);
    return shop;
  }
}

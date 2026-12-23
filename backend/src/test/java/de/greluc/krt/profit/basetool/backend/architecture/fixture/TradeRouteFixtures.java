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

package de.greluc.krt.profit.basetool.backend.architecture.fixture;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** Planted classes that break the rules of the trade-route module, one per class. */
public final class TradeRouteFixtures {

  private TradeRouteFixtures() {}

  /** An engine class Spring manages. */
  @Service
  public static class PlantedSpringEngine {}

  /** An engine class that reads through JPA. */
  public static class PlantedJpaEngine {

    /**
     * Reads a row.
     *
     * @param entityManager the persistence context
     * @param id the row
     * @return the row
     */
    public Object read(EntityManager entityManager, UUID id) {
      return entityManager.find(Object.class, id);
    }
  }

  /** An engine class that keeps state in Redis. */
  public static class PlantedRedisEngine {

    /**
     * Stores a value.
     *
     * @param redis the store
     */
    public void store(StringRedisTemplate redis) {
      redis.opsForValue().set("key", "value");
    }
  }

  /** An engine class that stays within the JDK. */
  public static class PlantedPlainEngine {

    /**
     * Names itself.
     *
     * @return a fixed text
     */
    public String name() {
      return "plain".strip();
    }
  }

  /** A route class that asks UEX through a helper. */
  public static class PlantedUexRoute {

    /**
     * Asks UEX.
     *
     * @param helper the helper that holds the client
     * @return whether UEX answered
     */
    public boolean ask(PlantedUexHelper helper) {
      return helper.answers();
    }
  }

  /** A helper outside the route code that calls the UEX client. */
  public static class PlantedUexHelper {

    /** The client. */
    private final UexClient client;

    /**
     * Creates the helper.
     *
     * @param client the client
     */
    public PlantedUexHelper(UexClient client) {
      this.client = client;
    }

    /**
     * Calls UEX.
     *
     * @return whether the read was complete
     */
    public boolean answers() {
      return client.getJumpPoints().complete();
    }
  }
}

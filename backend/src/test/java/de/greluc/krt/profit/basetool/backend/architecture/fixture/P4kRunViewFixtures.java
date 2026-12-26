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

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Import steps that read a row's identity past the run's view, for the rule's own proof. */
public final class P4kRunViewFixtures {

  /** Non-instantiable holder of the planted steps. */
  private P4kRunViewFixtures() {}

  /**
   * Imports the planted steps alone.
   *
   * @return the classes
   */
  @NotNull
  public static JavaClasses imported() {
    return new ClassFileImporter()
        .importClasses(P4kRunViewFixtures.class, PlantedStep.class, PlantedHelper.class);
  }

  /** A step that reads an item's GUID and hands a material to its helper. */
  public static final class PlantedStep {

    /** Reads the GUID by a method reference. */
    private final Function<GameItem, UUID> guid = GameItem::getP4kUuid;

    /**
     * Names a material and an item.
     *
     * @param material the material
     * @param item the item
     * @return the material's name with the item's GUID
     */
    @NotNull
    public String label(@NotNull Material material, @NotNull GameItem item) {
      return PlantedHelper.name(material) + guid.apply(item);
    }
  }

  /** A helper a step reaches. */
  static final class PlantedHelper {

    /** Non-instantiable holder of static helpers. */
    private PlantedHelper() {}

    @Nullable
    static String name(@NotNull Material material) {
      return material.getName();
    }
  }
}

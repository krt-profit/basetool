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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrations;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.ValidateResult;
import org.jetbrains.annotations.NotNull;

/**
 * What the backend does with its schema before Hibernate validates it (REQ-DATA-051), bound as
 * {@code app.database.migration-mode}.
 */
@Slf4j
public enum DatabaseMigrationMode {

  /** Applies every pending migration; the login must own the schema. */
  MIGRATE {
    @Override
    void apply(@NotNull Flyway flyway) {
      DatabaseMigrations.migrate(flyway);
    }
  },

  /**
   * Migrates nothing and refuses to start unless the schema holds every migration of this release;
   * the login of the runtime role, which may not change the schema, starts this way.
   */
  VALIDATE {
    @Override
    void apply(@NotNull Flyway flyway) {
      ValidateResult result = flyway.validateWithResult();
      if (!result.validationSuccessful) {
        throw new IllegalStateException(
            "The schema does not hold every migration of this release, and the runtime login does"
                + " not migrate it: the backend-migrate step must run first (REQ-DATA-051). "
                + result.getAllErrorMessages());
      }
      log.info(
          "The schema holds all {} migrations of this release; the runtime login does not migrate"
              + " (REQ-DATA-051).",
          result.validateCount);
    }
  };

  /**
   * Brings the schema behind {@code flyway} into the state this mode stands for.
   *
   * @param flyway the schema's Flyway, configured with the login it runs as
   * @throws org.flywaydb.core.api.FlywayException when a migration or the validation fails
   * @throws IllegalStateException in {@link #VALIDATE} when the schema misses a migration of this
   *     release or does not match it
   */
  abstract void apply(@NotNull Flyway flyway);
}

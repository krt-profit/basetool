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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that a statement PostgreSQL refuses leaves its values neither in the log nor in the
 * exception (REQ-OBS-004), on the driver properties production uses.
 */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@Transactional
class DatabaseErrorLogTest {

  @PersistenceContext private EntityManager entityManager;

  @Test
  @DisplayName("a batch that violates a constraint names the constraint, not the values")
  void aViolatedConstraintInABatchKeepsItsValues(CapturedOutput output) {
    String name = "Duplicate " + UUID.randomUUID();
    entityManager.persist(named(name));
    entityManager.persist(named(name));

    ConstraintViolationException refused =
        catchThrowableOfType(ConstraintViolationException.class, entityManager::flush);

    assertThat(refused.getConstraintName()).isNotBlank();
    assertThat(output).contains("duplicate key value").doesNotContain(name);
    Iterable<Throwable> chain = refused.getSQLException();
    assertThat(chain)
        .isNotEmpty()
        .allSatisfy(error -> assertThat(error.toString()).doesNotContain(name));
  }

  private static @NotNull StarSystem named(@NotNull String name) {
    StarSystem system = new StarSystem();
    system.setName(name);
    return system;
  }
}

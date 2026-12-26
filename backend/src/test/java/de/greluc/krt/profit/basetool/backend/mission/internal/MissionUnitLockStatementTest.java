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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.RecordingInspector;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The account deletion locks the units of its member in the order of their ids and leaves rows that
 * only refer to a unit writable (REQ-SEC-046).
 */
@SpringBootTest(properties = RecordingInspector.PROPERTY)
class MissionUnitLockStatementTest {

  @Autowired private MissionUnitRepository units;
  @Autowired private PlatformTransactionManager transactionManager;

  @Test
  void theUnitsOfMembersAreLockedByTheirIdsWithoutBlockingAReference() {
    List<String> sent =
        RecordingInspector.during(() ->
            new TransactionTemplate(transactionManager)
                .executeWithoutResult(_ -> units.lockAllOfMembers(List.of(UUID.randomUUID()))));

    assertThat(sent)
        .filteredOn(sql -> sql.contains("from mission_unit "))
        .singleElement()
        .asString()
        .containsPattern("order by \\w+\\.id for no key update of \\w+$");
  }
}

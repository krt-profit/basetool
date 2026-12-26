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

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

/** A committed change of the catalogue reaches the travel geometry at once (REQ-TRADE-043). */
@SpringBootTest
class TravelGeometryRefreshIntegrationTest {

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private StarmapObjectRepository objects;
  @Autowired private StarmapAdminService admin;
  @Autowired private TransactionTemplate transactions;
  @Autowired private TravelGeometrySource geometry;
  @Autowired private ApplicationEventPublisher events;

  @Test
  @DisplayName("the geometry is replaced after the commit and not before it")
  void aCommittedChangeReplacesTheGeometry() {
    StarmapObject object = placedObject();
    final String before = geometry.current().version();

    transactions.executeWithoutResult(_ -> {
      admin.overrideVisibility(
          object.getId(), StarmapVisibilityOverride.HIDDEN, object.getVersion());
      assertThat(geometry.current().version()).as("before the commit").isEqualTo(before);
    });

    assertThat(geometry.current().version()).as("after the commit").isNotEqualTo(before);
  }

  /** Stores a visible object that the kept geometry already holds. */
  private StarmapObject placedObject() {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("TravelGeometryRefresh");
    object.setType("Manmade");
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    StarmapObject stored = objects.saveAndFlush(object);
    committed.place(stored.getId());
    events.publishEvent(new TravelDataChangedEvent());
    return stored;
  }
}

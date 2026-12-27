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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** A committed change of the catalogue reaches the travel geometry at once (REQ-TRADE-043). */
@SpringBootTest
class TravelGeometryRefreshIntegrationTest {

  private static final String STAR_SYSTEM = "Travel Geometry Refresh";
  private static final long LIMIT_SECONDS = 30;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private StarmapObjectRepository objects;
  @Autowired private StarmapAdminService admin;
  @Autowired private TransactionTemplate transactions;
  @Autowired private TravelGeometrySource geometry;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private ApplicationEventPublisher events;

  @Test
  @DisplayName("the geometry is replaced after the commit and not before it")
  void aCommittedChangeReplacesTheGeometry() {
    StarmapObject object = shownObject();
    transactions.executeWithoutResult(_ -> events.publishEvent(new TravelDataChangedEvent()));
    final String before = geometry.current().version();

    transactions.executeWithoutResult(_ -> {
      admin.overrideVisibility(
          object.getId(), StarmapVisibilityOverride.HIDDEN, object.getVersion());
      assertThat(geometry.current().version()).as("before the commit").isEqualTo(before);
    });

    assertThat(geometry.current().version()).as("after the commit").isNotEqualTo(before);
  }

  @Test
  @DisplayName("whoever measures because the change was announced gets the new geometry")
  void anAnnouncedChangeFindsTheNewGeometry() {
    StarmapObject object = shownObject();
    transactions.executeWithoutResult(_ -> events.publishEvent(new TravelDataChangedEvent()));
    final String before = geometry.current().version();
    CompletableFuture<String> measured = new CompletableFuture<>();

    transactions.executeWithoutResult(_ -> {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              measured.complete(
                  CompletableFuture.supplyAsync(() -> geometry.current().version())
                      .orTimeout(LIMIT_SECONDS, TimeUnit.SECONDS)
                      .join());
            }
          });
      admin.overrideVisibility(
          object.getId(), StarmapVisibilityOverride.HIDDEN, object.getVersion());
    });

    assertThat(measured).isCompleted();
    assertThat(measured.join()).as("at the announcement").isNotEqualTo(before);
  }

  private StarmapObject shownObject() {
    StarSystem system = new StarSystem();
    system.setName(STAR_SYSTEM);
    system.setIsAvailableLive(true);
    committed.starSystem(starSystems.saveAndFlush(system).getId());
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("TravelGeometryRefresh");
    object.setType("Manmade");
    object.setStarSystem(STAR_SYSTEM);
    object.setHideInStarmap(false);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    StarmapObject stored = objects.saveAndFlush(object);
    committed.place(stored.getId());
    return stored;
  }
}

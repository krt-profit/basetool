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
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An admin's write on a starmap object waits for a running move and is refused when the object's id
 * stands for another object of the game afterwards (REQ-P4K-117).
 */
@SpringBootTest
class StarmapObjectLocksTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @Autowired private LocationService locationService;
  @Autowired private LocationRepository locationRepository;
  @Autowired private StarmapStorageProposals proposals;
  @Autowired private StarmapAdminService adminService;

  private UUID objectId;
  private UUID guid;
  private UUID cityId;

  @BeforeEach
  void setUp() {
    objectId = TestPlaces.visibleNode(jdbc);
    guid = TestPlaces.guidOf(jdbc, objectId);
    cityId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO city (id, version, name, starmap_object_id) VALUES (?, 0, ?, ?)",
        cityId,
        "Krt Lock City",
        objectId);
  }

  @AfterEach
  void deleteTheObject() {
    jdbc.update("UPDATE location SET city_id = NULL WHERE city_id = ?", cityId);
    jdbc.update("DELETE FROM city WHERE id = ?", cityId);
    TestPlaces.deleteLocation(jdbc, objectId);
  }

  @Test
  void aCreationThatMeetsAMove_waits_andIsRefused() {
    assertRefusedAfterAMove(() ->
        locationService.createLocation(
            new StoragePlaceCreateRequest(
                "Krt Lock " + objectId, null, false, false, objectId, guid)));

    assertThat(locationRepository.existsById(objectId)).isFalse();
  }

  @Test
  void aDismissalThatMeetsAMove_waits_andIsRefused() {
    assertRefusedAfterAMove(() -> proposals.dismiss(new SeenStarmapObject(objectId, guid)));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM starmap_storage_proposal_dismissal"
                    + " WHERE starmap_object_id = ?",
                Integer.class,
                objectId))
        .isZero();
  }

  @Test
  void aClearedLinkThatMeetsANewStoragePlace_waits_andIsRefused() {
    assertRefusedAfter(
        this::placeOnTheObject,
        () ->
            adminService.changeLink(
                new StarmapLinkChange(
                    StarmapPlaceKind.CITY,
                    cityId,
                    StarmapLinkAction.CLEAR,
                    null,
                    null,
                    false,
                    objectId,
                    false)),
        "cannot be cleared");

    assertThat(linkOfTheCity()).isEqualTo(objectId);
  }

  @Test
  void aLinkElsewhereThatMeetsANewStoragePlace_waits_andIsRefused() {
    UUID other = TestPlaces.visibleNode(jdbc);
    SeenStarmapObject picked = new SeenStarmapObject(other, TestPlaces.guidOf(jdbc, other));
    try {
      assertRefusedAfter(
          this::placeOnTheObject,
          () ->
              adminService.changeLink(
                  new StarmapLinkChange(
                      StarmapPlaceKind.CITY,
                      cityId,
                      StarmapLinkAction.SET,
                      picked,
                      null,
                      false,
                      objectId,
                      false)),
          "would move the storage place");

      assertThat(linkOfTheCity()).isEqualTo(objectId);
    } finally {
      TestPlaces.deleteLocation(jdbc, other);
    }
  }

  /** Creates a storage place on the object, which takes the city over. */
  private void placeOnTheObject() {
    jdbc.queryForList("SELECT id FROM starmap_object WHERE id = ? FOR UPDATE", objectId);
    jdbc.update(
        "INSERT INTO location (id, name, hidden, city_id) VALUES (?, ?, false, ?)",
        objectId,
        "Krt Lock Depot " + objectId,
        cityId);
  }

  private UUID linkOfTheCity() {
    return jdbc.queryForObject(
        "SELECT starmap_object_id FROM city WHERE id = ?", UUID.class, cityId);
  }

  /**
   * Gives the object's id to another object of the game while a write waits for it.
   *
   * @param write the write of an admin who saw the object before
   */
  private void assertRefusedAfterAMove(@NotNull Runnable write) {
    assertRefusedAfter(
        () ->
            jdbc.update(
                "UPDATE starmap_object SET p4k_uuid = ?, version = version + 1 WHERE id = ?",
                UUID.randomUUID(),
                objectId),
        write,
        "another object of the game");
  }

  /**
   * Asserts that a write waits for the transaction of another change and is refused after it.
   *
   * @param change the change that holds the object
   * @param write the write that meets it
   * @param reason a part of the refusal's message
   */
  private void assertRefusedAfter(
      @NotNull Runnable change, @NotNull Runnable write, @NotNull String reason) {
    CompletableFuture<Void> waiting =
        transactions.execute(_ -> {
          change.run();
          CompletableFuture<Void> started =
              CompletableFuture.runAsync(write, task -> Thread.ofVirtual().start(task));
          await()
              .atMost(Duration.ofSeconds(20))
              .pollInSameThread()
              .until(this::blocksAnotherTransaction);
          return started;
        });

    assertThat(waiting)
        .failsWithin(20, TimeUnit.SECONDS)
        .withThrowableOfType(ExecutionException.class)
        .extracting(Throwable::getCause, InstanceOfAssertFactories.THROWABLE)
        .isInstanceOf(BusinessConflictException.class)
        .hasMessageContaining(reason);
  }

  /**
   * Whether another transaction waits for the current one.
   *
   * @return {@code true} once it waits
   */
  private boolean blocksAnotherTransaction() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM pg_locks"
                + " WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
            Boolean.class));
  }
}

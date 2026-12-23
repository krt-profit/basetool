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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY of the reduced catalogue mirrors the player storage registrations onto the starmap
 * objects, reports a changed one, and keeps them when the catalogue does not state them completely;
 * the admin list shows them (REQ-P4K-083), and a registration proposes a storage place for as long
 * as it lasts (REQ-P4K-086).
 */
@SpringBootTest
@Transactional
class P4kStorageRegistrationImportTest {

  /** The dataset of the registrations. */
  private static final String INVENTORIES = "placements.locationInventories";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarmapAdminService adminService;
  @Autowired private StarmapStorageProposals proposals;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /**
   * Builds the reduced fixture with the rest stop registered by two slots and the star's storage
   * redirected to it.
   *
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] registered() {
    return P4kTestCatalogues.bytes(
        P4kStorageRows.withInventories(
            P4kTestCatalogues.reducedTree(),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(
                    P4kStorageRows.slot(P4kStorageRows.REST_STOP, true, true, false),
                    P4kStorageRows.slot(P4kStorageRows.REST_STOP, false, true, false)),
                P4kStorageRows.redirects(
                    P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP)))));
  }

  @NotNull
  private StarmapObject object(@NotNull UUID guid) {
    return objectRepository.findByP4kUuid(guid).orElseThrow();
  }

  @Test
  void aReducedApply_storesTheFoldedRegistrationAndTheRedirect() {
    runs.apply(registered(), true);

    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    StarmapObject star = object(P4kStorageRows.PYRO_STAR);
    assertRegistered(restStop, star);
    assertThat(restStop.getStorageInventoryId()).isNull();
    assertThat(star.getStorageSlots()).isNull();
    assertThat(star.getStorageVisibleToPlayer()).isNull();
  }

  @Test
  void aLaterApplyWithoutTheRegistration_clearsIt_andReportsBothColumns() {
    runs.apply(registered(), true);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), true).runId();

    assertThat(object(P4kStorageRows.REST_STOP).getStorageSlots()).isNull();
    assertThat(object(P4kStorageRows.PYRO_STAR).getStorageInventoryId()).isNull();
    assertThat(
            P4kImportRuns.report(changeRepository, runId).stream()
                .filter(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
                .map(change ->
                    change.getClassName()
                        + " "
                        + change.getFieldName()
                        + " "
                        + change.getOldValue()
                        + " -> "
                        + change.getNewValue()))
        .containsExactlyInAnyOrder(
            "RR_P5_L2 storage slots=2, visibleToPlayer=true, lawful=true, impoundLocation=false"
                + " -> null",
            "PyroStar storage_inventory_id " + P4kStorageRows.REST_STOP + " -> null");
  }

  @Test
  void aRegistrationProposesAPlace_namingTheRedirectSource_untilALaterApplyDropsIt() {
    runs.apply(registered(), true);
    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    StarmapObject star = object(P4kStorageRows.PYRO_STAR);
    restStop.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    star.setVisibilityOverride(StarmapVisibilityOverride.VISIBLE);
    objectRepository.saveAllAndFlush(List.of(restStop, star));

    assertThat(proposals.proposals(PageRequest.of(0, 10_000)).getContent())
        .filteredOn(p -> p.id().equals(restStop.getId()) || p.id().equals(star.getId()))
        .singleElement()
        .satisfies(p -> {
          assertThat(p.id()).isEqualTo(restStop.getId());
          assertThat(p.sharedBy())
              .extracting(StarmapObjectRefDto::id)
              .containsExactly(star.getId());
        });

    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), true);

    assertThat(proposals.proposals(PageRequest.of(0, 10_000)).getContent())
        .extracting(StarmapStorageProposalDto::id)
        .doesNotContain(restStop.getId(), star.getId());
  }

  @Test
  void aRestrictedSelectionApply_keepsTheRegistration() {
    runs.apply(registered(), true);

    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(
                P4kTestCatalogues.reducedTree(), INVENTORIES, "explicit")),
        true);

    assertRegistered(object(P4kStorageRows.REST_STOP), object(P4kStorageRows.PYRO_STAR));
  }

  @Test
  void aRegistrationAndARedirectTheCatalogueCannotRead_stay_andAreReported() {
    runs.apply(registered(), true);
    ObjectNode slot = P4kStorageRows.slot(P4kStorageRows.REST_STOP, true, true, false);
    slot.set("lawful", P4kCells.withState("unreadable"));
    ObjectNode redirect =
        P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP);
    redirect.set("inventoryLocation", P4kCells.withState("invalid"));

    UUID runId =
        runs.apply(
                P4kTestCatalogues.bytes(
                    P4kStorageRows.withInventories(
                        P4kTestCatalogues.reducedTree(),
                        P4kStorageRows.inventory(
                            P4kStorageRows.slots(slot), P4kStorageRows.redirects(redirect)))),
                true)
            .runId();

    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    StarmapObject star = object(P4kStorageRows.PYRO_STAR);
    assertRegistered(restStop, star);
    assertThat(restStop.getP4kValueOrigins().columns()).doesNotContainKey("storage_slots");
    assertThat(star.getP4kValueOrigins().columns()).doesNotContainKey("storage_inventory_id");
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
        .extracting(
            P4kImportChange::getClassName,
            P4kImportChange::getFieldName,
            P4kImportChange::getNewValue)
        .containsExactlyInAnyOrder(
            tuple("RR_P5_L2", "storage", "unreadable"),
            tuple("PyroStar", "storage_inventory_id", "unreadable"));
  }

  @Test
  void theAdminList_showsTheRegistrationAndTheInventoryByName() {
    runs.apply(registered(), true);
    StarmapObject restStop = object(P4kStorageRows.REST_STOP);

    StarmapObjectAdminDto restStopRow = adminRow("rr_p5_l2");
    StarmapObjectAdminDto starRow = adminRow("pyrostar");

    assertThat(restStopRow.storage()).isEqualTo(new StarmapStorageDto(2, true, true, false));
    assertThat(restStopRow.storageInventory()).isNull();
    assertThat(starRow.storage()).isNull();
    assertThat(starRow.storageInventory())
        .isEqualTo(
            new StarmapObjectRefDto(
                restStop.getId(),
                restStop.getClassName(),
                restStop.getName(),
                restStop.getNameDe()));
  }

  /**
   * Reads the one admin-list row whose class name is the query.
   *
   * @param className the class name, lower case
   * @return the row
   */
  @NotNull
  private StarmapObjectAdminDto adminRow(@NotNull String className) {
    return adminService.objects(null, null, className, PageRequest.of(0, 20)).getContent().stream()
        .filter(row -> className.equalsIgnoreCase(row.className()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Asserts the registration and redirect {@link #registered()} states.
   *
   * @param restStop the stored rest stop
   * @param star the stored star
   */
  private static void assertRegistered(
      @NotNull StarmapObject restStop, @NotNull StarmapObject star) {
    assertThat(restStop.getStorageSlots()).isEqualTo(2);
    assertThat(restStop.getStorageVisibleToPlayer()).isTrue();
    assertThat(restStop.getStorageLawful()).isTrue();
    assertThat(restStop.getStorageImpoundLocation()).isFalse();
    assertThat(star.getStorageInventoryId()).isEqualTo(restStop.getId());
  }
}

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** An admin sets how the starmap draws a planet or moon, and no APPLY undoes it (REQ-P4K-118). */
@SpringBootTest
@Transactional
class StarmapSurfaceTypeTest {

  private static final SurfaceType ICE = SurfaceType.ICE;
  private static final UUID MOON = UUID.fromString("5a000000-0000-4000-8000-000000000118");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarmapAdminService adminService;
  @Autowired private AuditService auditService;

  @Test
  void aSetTypeSurvivesTheNextApply_andAStaleVersionIsRefused() {
    StarmapObject moon = imported("Moon");
    long seen = moon.getVersion();

    StarmapObjectAdminDto painted = adminService.changeSurfaceType(moon.getId(), ICE, seen);
    apply("Moon");

    assertThat(painted.surfaceType()).isEqualTo(ICE);
    assertThat(painted.hasSurface()).isTrue();
    assertThat(stored().getSurfaceType()).isEqualTo(ICE);
    assertThatThrownBy(() -> adminService.changeSurfaceType(moon.getId(), SurfaceType.GAS, seen))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void everyChangeIsRecordedWithTheTypeBefore_andAnUnchangedOneIsNot() {
    StarmapObject moon = imported("Moon");

    StarmapObjectAdminDto painted =
        adminService.changeSurfaceType(moon.getId(), ICE, moon.getVersion());
    adminService.changeSurfaceType(moon.getId(), ICE, painted.version());
    adminService.changeSurfaceType(moon.getId(), null, painted.version());

    assertThat(
            auditService
                .getEvents(
                    AuditDomain.CATALOGUE,
                    null,
                    null,
                    null,
                    CatalogueAuditEventType.CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED,
                    null,
                    PageRequest.of(0, 50))
                .getContent())
        .filteredOn(event -> moon.getId().equals(event.subjectId()))
        .extracting(event -> event.details())
        .containsExactlyInAnyOrder(
            "surfaceType=ICE previousSurfaceType=NONE", "surfaceType=NONE previousSurfaceType=ICE");
  }

  @Test
  void onlyAPlanetOrMoonTakesAType() {
    StarmapObject outpost = imported("Outpost");

    assertThatThrownBy(
            () -> adminService.changeSurfaceType(outpost.getId(), ICE, outpost.getVersion()))
        .isInstanceOf(BadRequestException.class);
    assertThat(SurfaceType.fits("Planet")).isTrue();
    assertThat(SurfaceType.fits("Star")).isFalse();
    assertThat(SurfaceType.fits(null)).isFalse();
  }

  @Test
  void aBodyTheGameTurnsIntoAnotherObjectLosesItsType() {
    StarmapObject moon = imported("Moon");
    adminService.changeSurfaceType(moon.getId(), ICE, moon.getVersion());

    apply("Outpost");

    assertThat(stored().getType()).isEqualTo("Outpost");
    assertThat(stored().getSurfaceType()).isNull();
  }

  private StarmapObject imported(String type) {
    apply(type);
    return stored();
  }

  private void apply(String type) {
    new P4kImportRuns(service, jobRepository)
        .apply(
            P4kTestCatalogues.bytes(
                P4kStarmapFixtures.catalogue(
                    P4kStarmapFixtures.object(MOON, type, "Krt Painted Moon", null))),
            false);
    objectRepository.flush();
  }

  private StarmapObject stored() {
    return objectRepository.findByP4kUuid(MOON).orElseThrow();
  }
}

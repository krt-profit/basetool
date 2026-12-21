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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every starmap object for the catalogue exchange (REQ-CATX-026). */
@ExtendWith(MockitoExtension.class)
class CatalogueStarmapReaderServiceTest {

  private static final Instant DELETED = Instant.parse("2026-11-01T00:00:00Z");

  @Mock private StarmapObjectRepository objects;
  @Mock private StarmapVisibility visibility;

  @InjectMocks private CatalogueStarmapReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndAnUnattestedOneIsEncrypted() {
    StarmapObject parent = object("Stanton1");
    StarmapObject station = object("Stanton1_L1");
    station.setParentId(parent.getId());
    station.setStorageSlots(40);
    station.setStorageLawful(true);
    station.setStorageInventoryId(parent.getId());
    station.setP4kValueOrigins(
        P4kValueOrigins.NONE
            .confirm(
                P4kReportColumns.CLASS_NAME,
                station.getClassName(),
                station.getClassName(),
                P4kValueOrigin.UNENCRYPTED)
            .confirm("type", "Station", "Station", P4kValueOrigin.UNENCRYPTED)
            .confirm("position_x", 1.0, 1.0, P4kValueOrigin.UNENCRYPTED)
            .confirm("position_y", 2.0, 2.0, P4kValueOrigin.ENCRYPTED)
            .confirm(
                P4kReportColumns.PARENT_ID,
                parent.getId(),
                parent.getId(),
                P4kValueOrigin.UNENCRYPTED)
            .confirm("storage_slots", 40, 40, P4kValueOrigin.UNENCRYPTED)
            .confirm(
                "storage_inventory_id",
                parent.getId(),
                parent.getId(),
                P4kValueOrigin.UNENCRYPTED));
    when(objects.findAll()).thenReturn(List.of(station, parent));
    when(visibility.liveSystems()).thenReturn(Set.of("stanton"));

    CatalogueStarmapObjectFacts facts = byId(service.allStarmapObjects(), station.getId());

    assertThat(facts.p4kUuid()).isEqualTo(station.getP4kUuid());
    assertThat(facts.className())
        .isEqualTo(new CatalogueAttested<>("Stanton1_L1", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.type())
        .isEqualTo(new CatalogueAttested<>("Station", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.recordPath().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(facts.positionX())
        .isEqualTo(new CatalogueAttested<>(1.0, P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.positionY()).isEqualTo(new CatalogueAttested<>(2.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.positionZ()).isEqualTo(new CatalogueAttested<>(3.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.parentId())
        .isEqualTo(new CatalogueAttested<>(parent.getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.parentP4kUuid()).isEqualTo(parent.getP4kUuid());
    assertThat(facts.storageSlots())
        .isEqualTo(new CatalogueAttested<>(40, P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.storageLawful())
        .isEqualTo(new CatalogueAttested<>(true, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.storageInventoryId())
        .isEqualTo(new CatalogueAttested<>(parent.getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.storageInventoryP4kUuid()).isEqualTo(parent.getP4kUuid());
    assertThat(facts.visible()).isTrue();
    assertThat(facts.adminHidden()).isFalse();
  }

  @Test
  void theVisibilityFollowsTheStarmapRuleAndTheAdminsOverride() {
    StarmapObject flagged = object("Hidden_Outpost");
    flagged.setHideInStarmap(true);
    StarmapObject foreign = object("Pyro_Outpost");
    foreign.setStarSystem("pyro");
    StarmapObject overridden = object("Forced_Hidden");
    overridden.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN);
    StarmapObject deleted = object("Deleted_Outpost");
    deleted.setP4kDeletedAt(DELETED);
    when(objects.findAll()).thenReturn(List.of(flagged, foreign, overridden, deleted));
    when(visibility.liveSystems()).thenReturn(Set.of("stanton"));

    List<CatalogueStarmapObjectFacts> facts = service.allStarmapObjects();

    assertThat(byId(facts, flagged.getId()).visible()).isFalse();
    assertThat(byId(facts, flagged.getId()).adminHidden()).isFalse();
    assertThat(byId(facts, foreign.getId()).visible()).isFalse();
    assertThat(byId(facts, overridden.getId()).visible()).isFalse();
    assertThat(byId(facts, overridden.getId()).adminHidden()).isTrue();
    assertThat(byId(facts, deleted.getId()).visible()).isFalse();
    assertThat(byId(facts, deleted.getId()).p4kDeletedAt()).isEqualTo(DELETED);
  }

  @Test
  void aParentTheBasetoolDoesNotHoldHasNoGuid() {
    StarmapObject orphan = object("Orphan");
    orphan.setParentId(UUID.randomUUID());
    when(objects.findAll()).thenReturn(List.of(orphan));
    when(visibility.liveSystems()).thenReturn(Set.of());

    CatalogueStarmapObjectFacts facts = service.allStarmapObjects().getFirst();

    assertThat(facts.parentId().value()).isEqualTo(orphan.getParentId());
    assertThat(facts.parentP4kUuid()).isNull();
    assertThat(facts.storageInventoryId().value()).isNull();
    assertThat(facts.storageInventoryP4kUuid()).isNull();
  }

  private static CatalogueStarmapObjectFacts byId(
      List<CatalogueStarmapObjectFacts> facts, UUID id) {
    return facts.stream().filter(fact -> fact.id().equals(id)).findFirst().orElseThrow();
  }

  private static StarmapObject object(String className) {
    StarmapObject object = new StarmapObject();
    object.setId(UUID.randomUUID());
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName(className);
    object.setRecordPath("libs/foundry/records/starmap/" + className + ".xml");
    object.setType("Station");
    object.setStarSystem("stanton");
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setHideInStarmap(false);
    return object;
  }
}

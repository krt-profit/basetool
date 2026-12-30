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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import static de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.CatalogRowsOf.rowsOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogStarmapObjectPublicDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.BooleanNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.StringNode;

/** The starmap domain's rows in both variants (REQ-CATX-002, REQ-CATX-026). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogStarmapRowsTest {

  private static final Instant DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID PARENT = UUID.randomUUID();
  private static final UUID PARENT_GUID = UUID.randomUUID();
  private static final UUID INVENTORY = UUID.randomUUID();
  private static final UUID INVENTORY_GUID = UUID.randomUUID();

  @Mock private CatalogueStarmapReader reader;
  @Mock private CatalogueCorrectionReader corrections;
  @Mock private CatalogueDisplayNameReader names;

  @Test
  void theDomainIsTheStarmapWithTheStarmapObjectRedirects() {
    ExchangeCatalogStarmapRows rows = new ExchangeCatalogStarmapRows(reader, corrections, names);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.STARMAP);
    assertThat(rows.domain().getSlug()).isEqualTo("starmap");
    assertThat(rows.redirectKind()).contains(CatalogueRedirectKind.STARMAP_OBJECT);
  }

  @Test
  void aMemberRowCarriesEveryValueItsNameAndTheComputedVisibilityWhateverTheOrigin() {
    CatalogueStarmapObjectFacts object =
        object(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, false, null, null);
    when(reader.allStarmapObjects()).thenReturn(List.of(object));
    when(names.starmapNames()).thenReturn(Map.of(object.p4kUuid(), "Port Olisar"));

    ExchangeCatalogStarmapObjectDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(object.id());
    assertThat(member.guid()).isEqualTo(object.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.className()).isEqualTo("Stanton2_L1");
    assertThat(member.recordPath()).isEqualTo("starmap/stanton2_l1.xml");
    assertThat(member.name()).isEqualTo("Port Olisar");
    assertThat(member.type()).isEqualTo("Station");
    assertThat(member.parentBt()).isEqualTo(PARENT);
    assertThat(member.parentGuid()).isEqualTo(PARENT_GUID);
    assertThat(member.starSystem()).isEqualTo("stanton");
    assertThat(member.positionX()).isEqualTo(1.0);
    assertThat(member.positionY()).isEqualTo(2.0);
    assertThat(member.positionZ()).isEqualTo(3.0);
    assertThat(member.storageSlots()).isEqualTo(40);
    assertThat(member.storageVisibleToPlayer()).isTrue();
    assertThat(member.storageLawful()).isTrue();
    assertThat(member.storageImpoundLocation()).isFalse();
    assertThat(member.storageInventoryBt()).isEqualTo(INVENTORY);
    assertThat(member.storageInventoryGuid()).isEqualTo(INVENTORY_GUID);
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void anObjectTheStarmapDoesNotShowIsNotVisibleToMembersButStaysPublic() {
    CatalogueStarmapObjectFacts object =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, false, false, null, null);
    when(reader.allStarmapObjects()).thenReturn(List.of(object));
    when(names.starmapNames()).thenReturn(Map.of());

    ExchangeCatalogStarmapObjectDto member = memberRows().getFirst();

    assertThat(member.visibleInBasetool()).isFalse();
    assertThat(member.name()).isNull();
    assertThat(publicRows())
        .extracting(ExchangeCatalogStarmapObjectPublicDto::bt)
        .containsExactly(object.id());
  }

  @Test
  void anObjectAnAdminHidIsLeftOutOfThePublicVariant() {
    CatalogueStarmapObjectFacts object =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, false, true, null, null);
    when(reader.allStarmapObjects()).thenReturn(List.of(object));

    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aPublicRowCarriesOnlyAttestedValuesAndNoName() {
    CatalogueStarmapObjectFacts object =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, false, null, null);
    when(reader.allStarmapObjects()).thenReturn(List.of(object));

    ExchangeCatalogStarmapObjectPublicDto row = publicRows().getFirst();

    assertThat(row.bt()).isEqualTo(object.id());
    assertThat(row.guid()).isEqualTo(object.p4kUuid());
    assertThat(row.className()).isEqualTo("Stanton2_L1");
    assertThat(row.recordPath()).isEqualTo("starmap/stanton2_l1.xml");
    assertThat(row.type()).isEqualTo("Station");
    assertThat(row.parentBt()).isEqualTo(PARENT);
    assertThat(row.parentGuid()).isEqualTo(PARENT_GUID);
    assertThat(row.starSystem()).isEqualTo("stanton");
    assertThat(row.positionX()).isEqualTo(1.0);
    assertThat(row.positionY()).isEqualTo(2.0);
    assertThat(row.positionZ()).isEqualTo(3.0);
    assertThat(row.storageSlots()).isEqualTo(40);
    assertThat(row.storageVisibleToPlayer()).isTrue();
    assertThat(row.storageLawful()).isTrue();
    assertThat(row.storageImpoundLocation()).isFalse();
    assertThat(row.storageInventoryBt()).isEqualTo(INVENTORY);
    assertThat(row.storageInventoryGuid()).isEqualTo(INVENTORY_GUID);
    verifyNoInteractions(names);
  }

  @Test
  void anEncryptedValueIsNullInThePublicRowAndItsBesideGuidGoesWithIt() {
    CatalogueStarmapObjectFacts object =
        withClassNameOnly(
            object(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, false, null, null));
    when(reader.allStarmapObjects()).thenReturn(List.of(object));

    ExchangeCatalogStarmapObjectPublicDto row = publicRows().getFirst();

    assertThat(row.className()).isEqualTo("Stanton2_L1");
    assertThat(row.type()).isNull();
    assertThat(row.parentBt()).isNull();
    assertThat(row.parentGuid()).isNull();
    assertThat(row.positionX()).isNull();
    assertThat(row.storageSlots()).isNull();
    assertThat(row.storageInventoryBt()).isNull();
    assertThat(row.storageInventoryGuid()).isNull();
  }

  @Test
  void anObjectWithoutASingleAttestedValueIsNotPublic() {
    when(reader.allStarmapObjects())
        .thenReturn(
            List.of(object(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, false, null, null)));

    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aRetiredObjectIsRetiredForMembersAndOnlyAP4kDeletionStaysPublic() {
    CatalogueStarmapObjectFacts deleted =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, false, false, DELETED, null);
    CatalogueStarmapObjectFacts hidden =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, false, false, null, HIDDEN);
    when(reader.allStarmapObjects()).thenReturn(List.of(deleted, hidden));

    List<ExchangeCatalogStarmapObjectDto> members = memberRows();
    assertThat(byBt(members, deleted.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", DELETED));
    assertThat(byBt(members, hidden.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", HIDDEN));
    assertThat(publicRows())
        .extracting(ExchangeCatalogStarmapObjectPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void rowsAreOrderedByTheirIdsText() {
    UUID low = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID high = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
    when(reader.allStarmapObjects())
        .thenReturn(
            List.of(
                object(high, P4kValueOrigin.UNENCRYPTED, true, false, null, null),
                object(low, P4kValueOrigin.UNENCRYPTED, true, false, null, null)));

    assertThat(memberRows())
        .extracting(ExchangeCatalogStarmapObjectDto::bt)
        .containsExactly(low, high);
  }

  @Test
  void aCorrectedColumnIsMarkedInTheMemberRowAndOnlyWhenDeliveredInThePublicRow() {
    CatalogueStarmapObjectFacts object =
        object(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, false, null, null);
    CatalogueStarmapObjectFacts encrypted =
        withClassNameOnly(
            object(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, false, null, null));
    when(reader.allStarmapObjects()).thenReturn(List.of(object, encrypted));
    List<CatalogueCorrection> marked =
        List.of(
            correction("type", null, StringNode.valueOf("Outpost")),
            correction("system", null, StringNode.valueOf("pyro")),
            correction("position", 2, DoubleNode.valueOf(4.0)),
            correction("storage.lawful", null, BooleanNode.FALSE),
            correction("parentGuid", null, StringNode.valueOf(PARENT_GUID.toString())),
            correction("hideInStarmap", null, BooleanNode.TRUE),
            correction("entityName", null, StringNode.valueOf("Station")));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.STARMAP_OBJECT))
        .thenReturn(Map.of(object.p4kUuid(), marked, encrypted.p4kUuid(), marked));

    assertThat(byBt(memberRows(), object.id()).corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/type", "/starSystem", "/positionZ", "/storageLawful", "/parentGuid");
    List<ExchangeCatalogStarmapObjectPublicDto> publicRows = publicRows();
    assertThat(publicByBt(publicRows, object.id()).corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/type", "/starSystem", "/positionZ", "/storageLawful", "/parentGuid");
    assertThat(publicByBt(publicRows, encrypted.id()).corrections()).isEmpty();
  }

  private List<ExchangeCatalogStarmapObjectDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogStarmapRows(reader, corrections, names),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogStarmapObjectDto.class);
  }

  private List<ExchangeCatalogStarmapObjectPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogStarmapRows(reader, corrections, names),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogStarmapObjectPublicDto.class);
  }

  private static ExchangeCatalogStarmapObjectDto byBt(
      List<ExchangeCatalogStarmapObjectDto> rows, UUID bt) {
    return rows.stream().filter(row -> row.bt().equals(bt)).findFirst().orElseThrow();
  }

  private static ExchangeCatalogStarmapObjectPublicDto publicByBt(
      List<ExchangeCatalogStarmapObjectPublicDto> rows, UUID bt) {
    return rows.stream().filter(row -> row.bt().equals(bt)).findFirst().orElseThrow();
  }

  private static <T> CatalogueAttested<T> attested(@Nullable T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static CatalogueStarmapObjectFacts object(
      UUID id,
      P4kValueOrigin origin,
      boolean visible,
      boolean adminHidden,
      @Nullable Instant p4kDeletedAt,
      @Nullable Instant p4kHiddenAt) {
    return new CatalogueStarmapObjectFacts(
        id,
        UUID.randomUUID(),
        attested("Stanton2_L1", origin),
        attested("starmap/stanton2_l1.xml", origin),
        attested("Station", origin),
        attested(PARENT, origin),
        PARENT_GUID,
        attested("stanton", origin),
        attested(1.0, origin),
        attested(2.0, origin),
        attested(3.0, origin),
        attested(40, origin),
        attested(true, origin),
        attested(true, origin),
        attested(false, origin),
        attested(INVENTORY, origin),
        INVENTORY_GUID,
        visible,
        adminHidden,
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static CatalogueStarmapObjectFacts withClassNameOnly(CatalogueStarmapObjectFacts object) {
    return new CatalogueStarmapObjectFacts(
        object.id(),
        object.p4kUuid(),
        attested(object.className().value(), P4kValueOrigin.UNENCRYPTED),
        object.recordPath(),
        object.type(),
        object.parentId(),
        object.parentP4kUuid(),
        object.starSystem(),
        object.positionX(),
        object.positionY(),
        object.positionZ(),
        object.storageSlots(),
        object.storageVisibleToPlayer(),
        object.storageLawful(),
        object.storageImpoundLocation(),
        object.storageInventoryId(),
        object.storageInventoryP4kUuid(),
        object.visible(),
        object.adminHidden(),
        object.p4kDeletedAt(),
        object.p4kHiddenAt());
  }

  private static CatalogueCorrection correction(
      String path, @Nullable Integer index, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        path,
        index,
        raw,
        CORRECTED,
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Korrigiert.",
        "Corrected.",
        null,
        null);
  }
}

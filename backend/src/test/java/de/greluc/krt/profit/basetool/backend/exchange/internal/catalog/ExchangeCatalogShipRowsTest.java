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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPaintDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipPublicDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.IntNode;
import tools.jackson.databind.node.StringNode;

/** The ships domain's rows in both variants (REQ-CATX-002, REQ-CATX-024). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogShipRowsTest {

  private static final Instant DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID MANUFACTURER = UUID.randomUUID();
  private static final UUID MANUFACTURER_GUID = UUID.randomUUID();
  private static final UUID BASE = UUID.randomUUID();
  private static final UUID BASE_GUID = UUID.randomUUID();
  private static final UUID PAINT = UUID.randomUUID();
  private static final UUID PAINT_GUID = UUID.randomUUID();
  private static final UUID HIDDEN_PAINT = UUID.randomUUID();

  @Mock private CatalogueShipReader reader;
  @Mock private CatalogueCorrectionReader corrections;
  @Mock private CatalogueDisplayNameReader names;

  @Test
  void theDomainIsShipsAndItsRedirectsAreTheShipTypes() {
    ExchangeCatalogShipRows rows = new ExchangeCatalogShipRows(reader, corrections, names);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.SHIPS);
    assertThat(rows.domain().getSlug()).isEqualTo("ships");
    assertThat(rows.redirectKind()).contains(CatalogueRedirectKind.SHIP_TYPE);
  }

  @Test
  void aMemberRowCarriesEveryValueAndEveryPaintWhateverItsOrigin() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));
    when(names.shipTexts())
        .thenReturn(
            Map.of(
                ship.id(),
                new CatalogueDisplayNameReader.ShipTexts("Light Freight", "Transporter")));

    ExchangeCatalogShipDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(ship.id());
    assertThat(member.guid()).isEqualTo(ship.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.className()).isEqualTo("AEGS_Avenger_Titan");
    assertThat(member.name()).isEqualTo("Avenger Titan");
    assertThat(member.role()).isEqualTo("Light Freight");
    assertThat(member.career()).isEqualTo("Transporter");
    assertThat(member.manufacturerBt()).isEqualTo(MANUFACTURER);
    assertThat(member.manufacturerGuid()).isEqualTo(MANUFACTURER_GUID);
    assertThat(member.vehicleKind()).isEqualTo("SPACESHIP");
    assertThat(member.variantOfBt()).isEqualTo(BASE);
    assertThat(member.variantOfGuid()).isEqualTo(BASE_GUID);
    assertThat(member.size()).isEqualTo(2);
    assertThat(member.crewSize()).isEqualTo(1);
    assertThat(member.mass()).isEqualTo(45600.0);
    assertThat(member.hullHealth()).isEqualTo(3500.0);
    assertThat(member.cargoScu()).isEqualTo(new BigDecimal("8.000"));
    assertThat(member.installedScu()).isEqualTo(new BigDecimal("10.000"));
    assertThat(member.craftingScu()).isEqualTo(new BigDecimal("2.000"));
    assertThat(member.miningScu()).isEqualTo(new BigDecimal("0.000"));
    assertThat(member.cargoContainerScu()).containsExactly(1.0, 2.0);
    assertThat(member.itemPortTags()).containsExactly("AEGS_Avenger");
    assertThat(member.requiredItemTags()).isEmpty();
    assertThat(member.paints())
        .containsExactly(
            new ExchangeCatalogShipPaintDto(PAINT, PAINT_GUID),
            new ExchangeCatalogShipPaintDto(HIDDEN_PAINT, null));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aShipAnAdminHidIsNotVisibleToMembersAndLeftOutOfThePublicVariant() {
    CatalogueShipFacts ship =
        ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, false, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));

    assertThat(memberRows().getFirst().visibleInBasetool()).isFalse();
    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aPublicRowCarriesOnlyAttestedValuesAndAttestedPaints() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));

    ExchangeCatalogShipPublicDto row = publicRows().getFirst();

    assertThat(row.bt()).isEqualTo(ship.id());
    assertThat(row.className()).isEqualTo("AEGS_Avenger_Titan");
    assertThat(row.manufacturerBt()).isEqualTo(MANUFACTURER);
    assertThat(row.manufacturerGuid()).isEqualTo(MANUFACTURER_GUID);
    assertThat(row.vehicleKind()).isEqualTo("SPACESHIP");
    assertThat(row.variantOfBt()).isEqualTo(BASE);
    assertThat(row.variantOfGuid()).isEqualTo(BASE_GUID);
    assertThat(row.size()).isEqualTo(2);
    assertThat(row.crewSize()).isEqualTo(1);
    assertThat(row.mass()).isEqualTo(45600.0);
    assertThat(row.hullHealth()).isEqualTo(3500.0);
    assertThat(row.cargoScu()).isEqualTo(new BigDecimal("8.000"));
    assertThat(row.installedScu()).isEqualTo(new BigDecimal("10.000"));
    assertThat(row.craftingScu()).isEqualTo(new BigDecimal("2.000"));
    assertThat(row.miningScu()).isEqualTo(new BigDecimal("0.000"));
    assertThat(row.cargoContainerScu()).containsExactly(1.0, 2.0);
    assertThat(row.itemPortTags()).containsExactly("AEGS_Avenger");
    assertThat(row.paints()).containsExactly(new ExchangeCatalogShipPaintDto(PAINT, PAINT_GUID));
    verifyNoInteractions(names);
  }

  @ParameterizedTest
  @ValueSource(strings = {"cargoScu", "craftingScu", "miningScu"})
  void anEncryptedCargoRole_isLeftOutOfThePublicRowAlone(String encrypted) {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null);
    when(reader.allShips()).thenReturn(List.of(withCargoOrigins(ship, encrypted)));

    ExchangeCatalogShipPublicDto row = publicRows().getFirst();
    ExchangeCatalogShipDto member = memberRows().getFirst();

    Map<String, BigDecimal> stated =
        Map.of(
            "cargoScu", new BigDecimal("8.000"),
            "craftingScu", new BigDecimal("2.000"),
            "miningScu", new BigDecimal("0.000"));
    assertThat(row.cargoScu()).isEqualTo(publicValue(stated, "cargoScu", encrypted));
    assertThat(row.craftingScu()).isEqualTo(publicValue(stated, "craftingScu", encrypted));
    assertThat(row.miningScu()).isEqualTo(publicValue(stated, "miningScu", encrypted));
    assertThat(row.installedScu()).isEqualTo(new BigDecimal("10.000"));
    assertThat(member.cargoScu()).isEqualTo(stated.get("cargoScu"));
    assertThat(member.craftingScu()).isEqualTo(stated.get("craftingScu"));
    assertThat(member.miningScu()).isEqualTo(stated.get("miningScu"));
  }

  @Nullable
  private static BigDecimal publicValue(
      Map<String, BigDecimal> stated, String role, String encrypted) {
    return role.equals(encrypted) ? null : stated.get(role);
  }

  private static CatalogueAttested<BigDecimal> cargoRole(
      CatalogueAttested<BigDecimal> value, String role, String encrypted) {
    return attested(
        value.value(),
        role.equals(encrypted) ? P4kValueOrigin.ENCRYPTED : P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aShipWithoutRoleAndCareerCarriesNeither() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));
    when(names.shipTexts()).thenReturn(Map.of());

    ExchangeCatalogShipDto member = memberRows().getFirst();

    assertThat(member.role()).isNull();
    assertThat(member.career()).isNull();
  }

  @Test
  void aVehicleKindTheWireDoesNotKnowIsUnknownAndAMissingOneStaysNull() {
    CatalogueShipFacts hover =
        withVehicleKind(
            ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null), "HOVERBIKE");
    CatalogueShipFacts missing =
        withVehicleKind(
            ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null), null);
    when(reader.allShips()).thenReturn(List.of(hover, missing));

    List<ExchangeCatalogShipDto> members = memberRows();
    assertThat(byBt(members, hover.id()).vehicleKind()).isEqualTo("UNKNOWN");
    assertThat(byBt(members, missing.id()).vehicleKind()).isNull();
    assertThat(publicRows())
        .filteredOn(row -> row.bt().equals(hover.id()))
        .extracting(ExchangeCatalogShipPublicDto::vehicleKind)
        .containsExactly("UNKNOWN");
  }

  @Test
  void anEncryptedValueIsNullInThePublicRowAndItsBesideIdsGoWithIt() {
    CatalogueShipFacts ship =
        withClassNameOnly(ship(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, null, null));
    when(reader.allShips()).thenReturn(List.of(ship));

    ExchangeCatalogShipPublicDto row = publicRows().getFirst();

    assertThat(row.className()).isEqualTo("AEGS_Avenger_Titan");
    assertThat(row.manufacturerBt()).isNull();
    assertThat(row.manufacturerGuid()).isNull();
    assertThat(row.variantOfBt()).isNull();
    assertThat(row.variantOfGuid()).isNull();
    assertThat(row.mass()).isNull();
    assertThat(row.cargoContainerScu()).isNull();
    assertThat(row.itemPortTags()).isNull();
    assertThat(row.paints()).isEmpty();
  }

  @Test
  void aShipWithoutASingleAttestedValueIsNotPublic() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, null, null);
    when(reader.allShips()).thenReturn(List.of(withoutPaints(ship)));

    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aRetiredShipIsRetiredForMembersAndOnlyAP4kDeletionStaysPublic() {
    CatalogueShipFacts deleted =
        ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, DELETED, null);
    CatalogueShipFacts hidden =
        ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, HIDDEN);
    when(reader.allShips()).thenReturn(List.of(deleted, hidden));

    List<ExchangeCatalogShipDto> members = memberRows();
    ExchangeCatalogShipDto deletedMember = byBt(members, deleted.id());
    assertThat(deletedMember.retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", DELETED));
    assertThat(deletedMember.visibleInBasetool()).isFalse();
    assertThat(byBt(members, hidden.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", HIDDEN));
    assertThat(publicRows())
        .extracting(ExchangeCatalogShipPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void aUexOnlyShipIsKnownToNoGameSourceAndRetiredByItsUexDeletion() {
    CatalogueShipFacts ship = uexOnly(UUID.randomUUID());
    when(reader.allShips()).thenReturn(List.of(ship));

    ExchangeCatalogShipDto member = memberRows().getFirst();

    assertThat(member.guid()).isNull();
    assertThat(member.sources()).containsExactly("UNKNOWN");
    assertThat(member.retired()).isEqualTo(new ExchangeCatalogRetiredDto("UEX_DELETED", DELETED));
    assertThat(publicRows()).isEmpty();
  }

  @Test
  void rowsAreOrderedByTheirIdsText() {
    UUID low = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID high = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
    when(reader.allShips())
        .thenReturn(
            List.of(
                ship(high, P4kValueOrigin.UNENCRYPTED, true, null, null),
                ship(low, P4kValueOrigin.UNENCRYPTED, true, null, null)));

    assertThat(memberRows()).extracting(ExchangeCatalogShipDto::bt).containsExactly(low, high);
  }

  @Test
  void aCorrectedColumnIsMarkedInTheMemberRowAndOnlyWhenDeliveredInThePublicRow() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED, true, null, null);
    CatalogueShipFacts encryptedMass =
        withClassNameOnly(ship(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED, true, null, null));
    when(reader.allShips()).thenReturn(List.of(ship, encryptedMass));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.SHIP))
        .thenReturn(
            Map.of(
                guidOf(ship),
                List.of(
                    correction("mass", null, DoubleNode.valueOf(45000.0)),
                    correction("variantOf", null, StringNode.valueOf(BASE_GUID.toString())),
                    correction("itemPortTags", 0, StringNode.valueOf("AEGS")),
                    correction("name", null, StringNode.valueOf("Avenger")),
                    correction("role", null, StringNode.valueOf("Freight"))),
                guidOf(encryptedMass),
                List.of(
                    correction("mass", null, DoubleNode.valueOf(45000.0)),
                    correction("size", null, IntNode.valueOf(1)))));

    ExchangeCatalogShipDto member = byBt(memberRows(), ship.id());
    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/mass", "/variantOfGuid", "/itemPortTags");
    List<ExchangeCatalogShipPublicDto> publicRows = publicRows();
    assertThat(
            publicRows.stream()
                .filter(row -> row.bt().equals(ship.id()))
                .findFirst()
                .orElseThrow()
                .corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/mass", "/variantOfGuid", "/itemPortTags");
    assertThat(
            publicRows.stream()
                .filter(row -> row.bt().equals(encryptedMass.id()))
                .findFirst()
                .orElseThrow()
                .corrections())
        .isEmpty();
  }

  private List<ExchangeCatalogShipDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogShipRows(reader, corrections, names),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogShipDto.class);
  }

  private List<ExchangeCatalogShipPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogShipRows(reader, corrections, names),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogShipPublicDto.class);
  }

  private static ExchangeCatalogShipDto byBt(List<ExchangeCatalogShipDto> rows, UUID bt) {
    return rows.stream().filter(row -> row.bt().equals(bt)).findFirst().orElseThrow();
  }

  private static UUID guidOf(CatalogueShipFacts ship) {
    UUID guid = ship.p4kUuid();
    assertThat(guid).isNotNull();
    return guid;
  }

  private static <T> CatalogueAttested<T> attested(@Nullable T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static CatalogueShipFacts ship(
      UUID id,
      P4kValueOrigin origin,
      boolean shown,
      @Nullable Instant p4kDeletedAt,
      @Nullable Instant p4kHiddenAt) {
    return new CatalogueShipFacts(
        id,
        UUID.randomUUID(),
        "Avenger Titan",
        attested("AEGS_Avenger_Titan", origin),
        attested(MANUFACTURER, origin),
        MANUFACTURER_GUID,
        attested("SPACESHIP", origin),
        attested(BASE_GUID, origin),
        BASE,
        attested(2, origin),
        attested(1, origin),
        attested(45600.0, origin),
        attested(3500.0, origin),
        attested(new BigDecimal("8.000"), origin),
        attested(new BigDecimal("10.000"), origin),
        attested(new BigDecimal("2.000"), origin),
        attested(new BigDecimal("0.000"), origin),
        attested(List.of(1.0, 2.0), origin),
        attested(List.of("AEGS_Avenger"), origin),
        attested(List.of(), origin),
        List.of(
            new CatalogueShipFacts.Paint(PAINT, PAINT_GUID, origin),
            new CatalogueShipFacts.Paint(HIDDEN_PAINT, null, P4kValueOrigin.ENCRYPTED)),
        shown,
        p4kDeletedAt,
        p4kHiddenAt,
        false,
        null,
        null);
  }

  private static CatalogueShipFacts withClassNameOnly(CatalogueShipFacts ship) {
    return new CatalogueShipFacts(
        ship.id(),
        ship.p4kUuid(),
        ship.name(),
        attested(ship.className().value(), P4kValueOrigin.UNENCRYPTED),
        ship.manufacturerId(),
        ship.manufacturerP4kUuid(),
        ship.vehicleKind(),
        ship.variantOfP4kUuid(),
        ship.variantOfId(),
        ship.size(),
        ship.crewSize(),
        ship.mass(),
        ship.hullHealth(),
        ship.cargoScu(),
        ship.installedScu(),
        ship.craftingScu(),
        ship.miningScu(),
        ship.cargoContainerScu(),
        ship.itemPortTags(),
        ship.requiredItemTags(),
        ship.paints(),
        ship.shown(),
        ship.p4kDeletedAt(),
        ship.p4kHiddenAt(),
        ship.scwikiKnown(),
        ship.scwikiDeletedAt(),
        ship.uexDeletedAt());
  }

  private static CatalogueShipFacts withVehicleKind(
      CatalogueShipFacts ship, @Nullable String vehicleKind) {
    return new CatalogueShipFacts(
        ship.id(),
        ship.p4kUuid(),
        ship.name(),
        ship.className(),
        ship.manufacturerId(),
        ship.manufacturerP4kUuid(),
        attested(vehicleKind, P4kValueOrigin.UNENCRYPTED),
        ship.variantOfP4kUuid(),
        ship.variantOfId(),
        ship.size(),
        ship.crewSize(),
        ship.mass(),
        ship.hullHealth(),
        ship.cargoScu(),
        ship.installedScu(),
        ship.craftingScu(),
        ship.miningScu(),
        ship.cargoContainerScu(),
        ship.itemPortTags(),
        ship.requiredItemTags(),
        ship.paints(),
        ship.shown(),
        ship.p4kDeletedAt(),
        ship.p4kHiddenAt(),
        ship.scwikiKnown(),
        ship.scwikiDeletedAt(),
        ship.uexDeletedAt());
  }

  private static CatalogueShipFacts withCargoOrigins(CatalogueShipFacts ship, String encrypted) {
    return new CatalogueShipFacts(
        ship.id(),
        ship.p4kUuid(),
        ship.name(),
        ship.className(),
        ship.manufacturerId(),
        ship.manufacturerP4kUuid(),
        ship.vehicleKind(),
        ship.variantOfP4kUuid(),
        ship.variantOfId(),
        ship.size(),
        ship.crewSize(),
        ship.mass(),
        ship.hullHealth(),
        cargoRole(ship.cargoScu(), "cargoScu", encrypted),
        ship.installedScu(),
        cargoRole(ship.craftingScu(), "craftingScu", encrypted),
        cargoRole(ship.miningScu(), "miningScu", encrypted),
        ship.cargoContainerScu(),
        ship.itemPortTags(),
        ship.requiredItemTags(),
        ship.paints(),
        ship.shown(),
        ship.p4kDeletedAt(),
        ship.p4kHiddenAt(),
        ship.scwikiKnown(),
        ship.scwikiDeletedAt(),
        ship.uexDeletedAt());
  }

  private static CatalogueShipFacts withoutPaints(CatalogueShipFacts ship) {
    return new CatalogueShipFacts(
        ship.id(),
        ship.p4kUuid(),
        ship.name(),
        ship.className(),
        ship.manufacturerId(),
        ship.manufacturerP4kUuid(),
        ship.vehicleKind(),
        ship.variantOfP4kUuid(),
        ship.variantOfId(),
        ship.size(),
        ship.crewSize(),
        ship.mass(),
        ship.hullHealth(),
        ship.cargoScu(),
        ship.installedScu(),
        ship.craftingScu(),
        ship.miningScu(),
        ship.cargoContainerScu(),
        ship.itemPortTags(),
        ship.requiredItemTags(),
        List.of(),
        ship.shown(),
        ship.p4kDeletedAt(),
        ship.p4kHiddenAt(),
        ship.scwikiKnown(),
        ship.scwikiDeletedAt(),
        ship.uexDeletedAt());
  }

  private static CatalogueShipFacts uexOnly(UUID id) {
    P4kValueOrigin none = P4kValueOrigin.ENCRYPTED;
    return new CatalogueShipFacts(
        id,
        null,
        "Ursa Rover Fortuna",
        attested(null, none),
        attested(null, none),
        null,
        attested(null, none),
        attested(null, none),
        null,
        attested(null, none),
        attested(null, none),
        attested(null, none),
        attested(null, none),
        attested(new BigDecimal("2.000"), none),
        attested(null, none),
        attested(null, none),
        attested(null, none),
        attested(null, none),
        attested(null, none),
        attested(null, none),
        List.of(),
        true,
        null,
        null,
        false,
        null,
        DELETED);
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

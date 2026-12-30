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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueManufacturerReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.node.StringNode;

/** The manufacturers domain's rows in both variants (REQ-CATX-002, REQ-CATX-011). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogManufacturerRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant WIKI_DELETED = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant UEX_DELETED = Instant.parse("2026-12-04T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");

  @Mock private CatalogueManufacturerReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void aMemberRowCarriesTheEnglishNameTheCodeAndTheWikiFlags() {
    Manufacturer row = p4kRow("AEGS", P4kValueOrigin.UNENCRYPTED);
    row.setName("Aegis Dynamics");
    row.setNameDe("Aegis Dynamik");
    row.setScwikiUuid(UUID.randomUUID());
    row.setIsItemManufacturer(true);
    row.setIsVehicleManufacturer(false);
    when(reader.allManufacturers()).thenReturn(List.of(row));

    ExchangeCatalogManufacturerDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(row.getId());
    assertThat(member.guid()).isEqualTo(row.getP4kUuid());
    assertThat(member.code()).isEqualTo("AEGS");
    assertThat(member.name()).isEqualTo("Aegis Dynamics");
    assertThat(member.itemManufacturer()).isTrue();
    assertThat(member.vehicleManufacturer()).isFalse();
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K", "SC_WIKI");
  }

  @Test
  void theLeadingSourceDecidesTheRetirement() {
    Manufacturer p4kHidden = p4kRow("HID", P4kValueOrigin.UNENCRYPTED);
    p4kHidden.setP4kHiddenAt(P4K_HIDDEN);
    p4kHidden.setP4kDeletedAt(P4K_DELETED);
    p4kHidden.setUexDeletedAt(UEX_DELETED);
    Manufacturer p4kDeleted = p4kRow("DEL", P4kValueOrigin.UNENCRYPTED);
    p4kDeleted.setP4kDeletedAt(P4K_DELETED);
    p4kDeleted.setScwikiUuid(UUID.randomUUID());
    p4kDeleted.setScwikiDeletedAt(WIKI_DELETED);
    Manufacturer wiki = sourceRow("WIKI");
    wiki.setScwikiUuid(UUID.randomUUID());
    wiki.setScwikiDeletedAt(WIKI_DELETED);
    wiki.setUexDeletedAt(UEX_DELETED);
    Manufacturer uex = sourceRow("UEX");
    uex.setUexDeletedAt(UEX_DELETED);
    when(reader.allManufacturers()).thenReturn(List.of(p4kHidden, p4kDeleted, wiki, uex));

    List<ExchangeCatalogManufacturerDto> rows = memberRows();

    assertThat(retiredOf(rows, p4kHidden))
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(retiredOf(rows, p4kDeleted))
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
    assertThat(retiredOf(rows, wiki))
        .isEqualTo(new ExchangeCatalogRetiredDto("SC_WIKI_DELETED", WIKI_DELETED));
    assertThat(retiredOf(rows, uex))
        .isEqualTo(new ExchangeCatalogRetiredDto("UEX_DELETED", UEX_DELETED));
    assertThat(rows).noneMatch(ExchangeCatalogManufacturerDto::visibleInBasetool);
  }

  @Test
  void anAdminHiddenRowIsNotVisibleAndARowWithoutGameSourceNamesUnknown() {
    Manufacturer hidden = sourceRow("HIDE");
    hidden.setHidden(true);
    when(reader.allManufacturers()).thenReturn(List.of(hidden));

    ExchangeCatalogManufacturerDto member = memberRows().getFirst();

    assertThat(member.visibleInBasetool()).isFalse();
    assertThat(member.retired()).isNull();
    assertThat(member.sources()).containsExactly("UNKNOWN");
    assertThat(member.guid()).isNull();
  }

  @Test
  void memberRowsAreOrderedByTheirIdsText() {
    Manufacturer first = sourceRow("B");
    first.setId(UUID.fromString("00000000-0000-0000-0000-00000000000b"));
    Manufacturer second = sourceRow("A");
    second.setId(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    when(reader.allManufacturers()).thenReturn(List.of(first, second));

    assertThat(memberRows())
        .extracting(ExchangeCatalogManufacturerDto::bt)
        .containsExactly(second.getId(), first.getId());
  }

  @Test
  void aPublicRowCarriesOnlyAnUnencryptedCodeAndNeverTheName() {
    Manufacturer row = p4kRow("RSI", P4kValueOrigin.UNENCRYPTED);
    row.setName("Roberts Space Industries");
    when(reader.allManufacturers()).thenReturn(List.of(row));

    ExchangeCatalogManufacturerPublicDto published = publicRows().getFirst();

    assertThat(published.bt()).isEqualTo(row.getId());
    assertThat(published.guid()).isEqualTo(row.getP4kUuid());
    assertThat(published.code()).isEqualTo("RSI");
    assertThat(published.retired()).isNull();
  }

  @Test
  void anEncryptedOrUnattestedCodeLeavesTheRowOutOfThePublicVariant() {
    Manufacturer encrypted = p4kRow("ENC", P4kValueOrigin.ENCRYPTED);
    Manufacturer unattested = sourceRow("UEX");
    Manufacturer changedSinceAttested = p4kRow("OLD", P4kValueOrigin.UNENCRYPTED);
    changedSinceAttested.setAbbreviation("NEW");
    when(reader.allManufacturers())
        .thenReturn(List.of(encrypted, unattested, changedSinceAttested));

    assertThat(publicRows()).isEmpty();
  }

  @Test
  void hiddenRowsNeverReachThePublicVariantButADeletedOneKeepsItsRetirement() {
    Manufacturer adminHidden = p4kRow("ADM", P4kValueOrigin.UNENCRYPTED);
    adminHidden.setHidden(true);
    Manufacturer p4kHidden = p4kRow("P4H", P4kValueOrigin.UNENCRYPTED);
    p4kHidden.setP4kHiddenAt(P4K_HIDDEN);
    Manufacturer deleted = p4kRow("DEL", P4kValueOrigin.UNENCRYPTED);
    deleted.setP4kDeletedAt(P4K_DELETED);
    when(reader.allManufacturers()).thenReturn(List.of(adminHidden, p4kHidden, deleted));

    List<ExchangeCatalogManufacturerPublicDto> rows = publicRows();

    assertThat(rows)
        .extracting(ExchangeCatalogManufacturerPublicDto::bt)
        .containsExactly(deleted.getId());
    assertThat(rows.getFirst().retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
  }

  @Test
  void bothVariantsMarkACorrectedCodeAndOnlyTheMemberRowSaysWhyAndWho() {
    Manufacturer row = p4kRow("AEGS", P4kValueOrigin.UNENCRYPTED);
    when(reader.allManufacturers()).thenReturn(List.of(row));
    givenCorrections(row, correction("code"), correction("name.en"));

    ExchangeCatalogManufacturerDto member = memberRows().getFirst();
    ExchangeCatalogManufacturerPublicDto published = publicRows().getFirst();

    assertThat(member.corrections())
        .containsExactly(
            new ExchangeCatalogCorrectionDto(
                "/code",
                "code",
                null,
                StringNode.valueOf("AEGIS"),
                CORRECTED,
                "ACTIVE",
                new ExchangeCatalogCorrectionDto.Reason(
                    "Der Code lautet AEGS.", "The code is AEGS."),
                "https://example.org/aegs",
                "CURATOR",
                new ExchangeCatalogEntryDto.Build("4.4.0-live.13220821", 13_220_821L)));
    assertThat(published.corrections())
        .containsExactly(
            new ExchangeCatalogCorrectionPublicDto(
                "/code", "code", null, StringNode.valueOf("AEGIS"), CORRECTED, "ACTIVE"));
  }

  @Test
  void aRowWithoutCorrectionsCarriesAnEmptyListAndADeletedRecordMarksNothing() {
    Manufacturer plain = p4kRow("RSI", P4kValueOrigin.UNENCRYPTED);
    Manufacturer deleted = p4kRow("DEL", P4kValueOrigin.UNENCRYPTED);
    deleted.setP4kDeletedAt(P4K_DELETED);
    when(reader.allManufacturers()).thenReturn(List.of(plain, deleted));
    givenCorrections(deleted, correction("code"));

    assertThat(memberRows()).allSatisfy(dto -> assertThat(dto.corrections()).isEmpty());
    assertThat(publicRows()).allSatisfy(dto -> assertThat(dto.corrections()).isEmpty());
  }

  private void givenCorrections(Manufacturer row, CatalogueCorrection... markers) {
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.MANUFACTURER))
        .thenReturn(Map.of(row.getP4kUuid(), List.of(markers)));
  }

  private static CatalogueCorrection correction(String path) {
    return new CatalogueCorrection(
        path,
        path,
        null,
        StringNode.valueOf("AEGIS"),
        CORRECTED,
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Der Code lautet AEGS.",
        "The code is AEGS.",
        "https://example.org/aegs",
        new CatalogueCorrection.Build("4.4.0-live.13220821", 13_220_821L));
  }

  private List<ExchangeCatalogManufacturerDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogManufacturerRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogManufacturerDto.class);
  }

  private List<ExchangeCatalogManufacturerPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogManufacturerRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogManufacturerPublicDto.class);
  }

  private static ExchangeCatalogRetiredDto retiredOf(
      List<ExchangeCatalogManufacturerDto> rows, Manufacturer row) {
    return rows.stream()
        .filter(dto -> dto.bt().equals(row.getId()))
        .findFirst()
        .orElseThrow()
        .retired();
  }

  private static Manufacturer p4kRow(String code, P4kValueOrigin origin) {
    Manufacturer row = sourceRow(code);
    row.setP4kUuid(UUID.randomUUID());
    row.setP4kValueOrigins(P4kValueOrigins.NONE.confirm("abbreviation", code, code, origin));
    return row;
  }

  private static Manufacturer sourceRow(String code) {
    Manufacturer row = new Manufacturer();
    row.setId(UUID.randomUUID());
    row.setName("Maker " + code);
    row.setAbbreviation(code);
    return row;
  }
}

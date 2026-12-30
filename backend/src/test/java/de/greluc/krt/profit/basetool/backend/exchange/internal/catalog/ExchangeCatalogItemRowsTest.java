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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemMountFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemStatValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemMountDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPortDefinitionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemStatDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.DoubleNode;
import tools.jackson.databind.node.IntNode;
import tools.jackson.databind.node.StringNode;

/** The items domain's rows in both variants (REQ-CATX-002, REQ-CATX-013). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogItemRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant WIKI_DELETED = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant UEX_DELETED = Instant.parse("2026-12-04T00:00:00Z");
  private static final Instant WIKI_SYNCED = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant UNOBTAINABLE = Instant.parse("2026-10-01T00:00:00Z");
  private static final UUID MANUFACTURER = UUID.randomUUID();
  private static final UUID MANUFACTURER_GUID = UUID.randomUUID();
  private static final UUID VEHICLE = UUID.randomUUID();
  private static final UUID HELD_ITEM = UUID.randomUUID();
  private static final UUID HELD_GUID = UUID.randomUUID();
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");

  @Mock private CatalogueItemReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsItemsAndItsRedirectsAreItemMerges() {
    ExchangeCatalogItemRows rows = new ExchangeCatalogItemRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.ITEMS);
    assertThat(rows.domain().getSlug()).isEqualTo("items");
    assertThat(rows.redirectKind()).contains(CatalogueRedirectKind.ITEM);
  }

  @Test
  void aMemberRowCarriesEveryValueWhateverItsOrigin() {
    CatalogueItemFacts item =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.ENCRYPTED,
            null,
            null,
            WIKI_SYNCED,
            List.of(
                new CatalogueItemStatValue("COOLER_COOLANT", 12.5, "P4K", P4kValueOrigin.ENCRYPTED),
                new CatalogueItemStatValue("MASS", 3.0, "SCWIKI", P4kValueOrigin.ENCRYPTED)),
            List.of(port("hardpoint/battery", P4kValueOrigin.ENCRYPTED)),
            List.of(new CatalogueItemMountFacts(VEHICLE, 2, 1, P4kValueOrigin.ENCRYPTED)));
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(item.id());
    assertThat(member.guid()).isEqualTo(item.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K", "SC_WIKI");
    assertThat(member.className()).isEqualTo("COOL_AEGS_S01");
    assertThat(member.name()).isEqualTo("Bracer");
    assertThat(member.manufacturerBt()).isEqualTo(MANUFACTURER);
    assertThat(member.manufacturerGuid()).isEqualTo(MANUFACTURER_GUID);
    assertThat(member.type()).isEqualTo("Cooler");
    assertThat(member.subType()).isEqualTo("UNDEFINED");
    assertThat(member.size()).isEqualTo(1);
    assertThat(member.grade()).isEqualTo("C");
    assertThat(member.itemClass()).isEqualTo("MILITARY");
    assertThat(member.mass()).isEqualTo(42.0);
    assertThat(member.kind()).isEqualTo("VEHICLE_ITEM");
    assertThat(member.unobtainableSince()).isEqualTo(UNOBTAINABLE);
    assertThat(member.stats())
        .containsExactly(
            new ExchangeCatalogItemStatDto("COOLER_COOLANT", 12.5),
            new ExchangeCatalogItemStatDto("MASS", 3.0));
    assertThat(member.defaultLoadout())
        .containsExactly(
            new ExchangeCatalogLoadoutPortDto(
                "hardpoint/battery",
                1,
                2,
                List.of("Battery"),
                List.of("uneditable"),
                HELD_ITEM,
                HELD_GUID,
                null));
    assertThat(member.defaultMounts())
        .containsExactly(new ExchangeCatalogItemMountDto(VEHICLE, 2, 1));
  }

  @Test
  void theLeadingSourceDecidesTheRetirementAndTheVisibility() {
    CatalogueItemFacts p4kHidden = retiredItem(true, P4K_DELETED, P4K_HIDDEN, null, null, null);
    CatalogueItemFacts p4kDeleted =
        retiredItem(true, P4K_DELETED, null, UEX_DELETED, WIKI_DELETED, WIKI_SYNCED);
    CatalogueItemFacts wiki =
        retiredItem(false, null, null, UEX_DELETED, WIKI_DELETED, WIKI_SYNCED);
    CatalogueItemFacts uex = retiredItem(false, null, null, UEX_DELETED, null, null);
    when(reader.allItems()).thenReturn(List.of(p4kHidden, p4kDeleted, wiki, uex));

    List<ExchangeCatalogItemDto> rows = memberRows();

    assertThat(retiredOf(rows, p4kHidden))
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(retiredOf(rows, p4kDeleted))
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
    assertThat(retiredOf(rows, wiki))
        .isEqualTo(new ExchangeCatalogRetiredDto("SC_WIKI_DELETED", WIKI_DELETED));
    assertThat(retiredOf(rows, uex))
        .isEqualTo(new ExchangeCatalogRetiredDto("UEX_DELETED", UEX_DELETED));
    assertThat(rows).noneMatch(ExchangeCatalogItemDto::visibleInBasetool);
  }

  @Test
  void aRowWithoutGameSourceNamesUnknown() {
    when(reader.allItems()).thenReturn(List.of(retiredItem(false, null, null, null, null, null)));

    ExchangeCatalogItemDto member = memberRows().getFirst();

    assertThat(member.sources()).containsExactly("UNKNOWN");
    assertThat(member.guid()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
  }

  @Test
  void rowsAreOrderedByTheirIdsText() {
    CatalogueItemFacts second =
        withId(UUID.fromString("00000000-0000-0000-0000-00000000000b"), P4kValueOrigin.UNENCRYPTED);
    CatalogueItemFacts first =
        withId(UUID.fromString("00000000-0000-0000-0000-00000000000a"), P4kValueOrigin.UNENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(second, first));

    assertThat(memberRows())
        .extracting(ExchangeCatalogItemDto::bt)
        .containsExactly(first.id(), second.id());
    assertThat(publicRows())
        .extracting(ExchangeCatalogItemPublicDto::bt)
        .containsExactly(first.id(), second.id());
  }

  @Test
  void aPublicRowCarriesOnlyTheUnencryptedValuesOfEachKind() {
    CatalogueItemFacts item =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.UNENCRYPTED,
            null,
            null,
            null,
            List.of(
                new CatalogueItemStatValue(
                    "COOLER_COOLANT", 12.5, "P4K", P4kValueOrigin.UNENCRYPTED),
                new CatalogueItemStatValue("SHIELD_HP", 900.0, "P4K", P4kValueOrigin.ENCRYPTED),
                new CatalogueItemStatValue("MASS", 3.0, "SCWIKI", P4kValueOrigin.ENCRYPTED)),
            List.of(
                port("hardpoint/battery", P4kValueOrigin.UNENCRYPTED),
                port("hardpoint/secret", P4kValueOrigin.ENCRYPTED)),
            List.of(
                new CatalogueItemMountFacts(VEHICLE, 2, 1, P4kValueOrigin.UNENCRYPTED),
                new CatalogueItemMountFacts(UUID.randomUUID(), 1, 0, P4kValueOrigin.ENCRYPTED)));
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemPublicDto published = publicRows().getFirst();

    assertThat(published.bt()).isEqualTo(item.id());
    assertThat(published.guid()).isEqualTo(item.p4kUuid());
    assertThat(published.retired()).isNull();
    assertThat(published.className()).isEqualTo("COOL_AEGS_S01");
    assertThat(published.manufacturerBt()).isEqualTo(MANUFACTURER);
    assertThat(published.manufacturerGuid()).isEqualTo(MANUFACTURER_GUID);
    assertThat(published.type()).isEqualTo("Cooler");
    assertThat(published.size()).isEqualTo(1);
    assertThat(published.mass()).isEqualTo(42.0);
    assertThat(published.stats())
        .containsExactly(new ExchangeCatalogItemStatDto("COOLER_COOLANT", 12.5));
    assertThat(published.defaultLoadout())
        .containsExactly(
            new ExchangeCatalogLoadoutPortPublicDto(
                "hardpoint/battery", 1, 2, List.of("Battery"), HELD_ITEM, HELD_GUID));
    assertThat(published.defaultMounts())
        .containsExactly(new ExchangeCatalogItemMountDto(VEHICLE, 2, 1));
  }

  @Test
  void anEncryptedColumnIsNullInThePublicRowAndTheManufacturerPairFollowsItsColumn() {
    CatalogueItemFacts item =
        new CatalogueItemFacts(
            UUID.randomUUID(),
            UUID.randomUUID(),
            attested("COOL_AEGS_S01", P4kValueOrigin.UNENCRYPTED),
            attested("Bracer", P4kValueOrigin.UNENCRYPTED),
            attested(MANUFACTURER, P4kValueOrigin.ENCRYPTED),
            MANUFACTURER_GUID,
            attested("Cooler", P4kValueOrigin.ENCRYPTED),
            attested("UNDEFINED", P4kValueOrigin.UNENCRYPTED),
            attested(1, P4kValueOrigin.ENCRYPTED),
            attested("C", P4kValueOrigin.ENCRYPTED),
            attested("MILITARY", P4kValueOrigin.ENCRYPTED),
            attested(42.0, P4kValueOrigin.ENCRYPTED),
            "VEHICLE_ITEM",
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemPublicDto published = publicRows().getFirst();

    assertThat(published.className()).isEqualTo("COOL_AEGS_S01");
    assertThat(published.subType()).isEqualTo("UNDEFINED");
    assertThat(published.manufacturerBt()).isNull();
    assertThat(published.manufacturerGuid()).isNull();
    assertThat(published.type()).isNull();
    assertThat(published.size()).isNull();
    assertThat(published.grade()).isNull();
    assertThat(published.itemClass()).isNull();
    assertThat(published.mass()).isNull();
    assertThat(published.stats()).isEmpty();
    assertThat(published.defaultLoadout()).isEmpty();
    assertThat(published.defaultMounts()).isEmpty();
  }

  @Test
  void anUnencryptedNameAloneDoesNotMakeARowPublic() {
    CatalogueItemFacts item =
        new CatalogueItemFacts(
            UUID.randomUUID(),
            UUID.randomUUID(),
            attested("SECRET", P4kValueOrigin.ENCRYPTED),
            attested("Bracer", P4kValueOrigin.UNENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            null,
            attested(null, P4kValueOrigin.ENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            attested(null, P4kValueOrigin.ENCRYPTED),
            "GENERIC",
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(new CatalogueItemStatValue("MASS", 3.0, "SCWIKI", P4kValueOrigin.ENCRYPTED)),
            List.of(port("a", P4kValueOrigin.ENCRYPTED)),
            List.of(new CatalogueItemMountFacts(VEHICLE, 1, 0, P4kValueOrigin.ENCRYPTED)),
            List.of(declaredPort("hardpoint_weapon", P4kValueOrigin.ENCRYPTED)),
            List.of("$VNCL"),
            List.of(),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));

    assertThat(publicRows()).isEmpty();
    assertThat(memberRows()).hasSize(1);
  }

  @Test
  void anUnencryptedStatAloneMakesARowPublic() {
    CatalogueItemFacts item =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.ENCRYPTED,
            null,
            null,
            null,
            List.of(
                new CatalogueItemStatValue(
                    "COOLER_COOLANT", 12.5, "P4K", P4kValueOrigin.UNENCRYPTED)),
            List.of(),
            List.of());
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemPublicDto published = publicRows().getFirst();

    assertThat(published.className()).isNull();
    assertThat(published.stats())
        .containsExactly(new ExchangeCatalogItemStatDto("COOLER_COOLANT", 12.5));
  }

  @Test
  void hiddenOrOtherwiseRetiredRowsNeverReachThePublicVariantButADeletedOneKeepsItsRetirement() {
    CatalogueItemFacts p4kHidden =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.UNENCRYPTED,
            P4K_DELETED,
            P4K_HIDDEN,
            null,
            List.of(),
            List.of(),
            List.of());
    CatalogueItemFacts deleted =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.UNENCRYPTED,
            P4K_DELETED,
            null,
            null,
            List.of(),
            List.of(),
            List.of());
    CatalogueItemFacts wikiRetired =
        item(
            UUID.randomUUID(),
            null,
            P4kValueOrigin.UNENCRYPTED,
            null,
            null,
            WIKI_SYNCED,
            List.of(),
            List.of(),
            List.of());
    CatalogueItemFacts wikiDeleted = withWikiDeletion(wikiRetired);
    when(reader.allItems()).thenReturn(List.of(p4kHidden, deleted, wikiDeleted));

    List<ExchangeCatalogItemPublicDto> rows = publicRows();

    assertThat(rows).extracting(ExchangeCatalogItemPublicDto::bt).containsExactly(deleted.id());
    assertThat(rows.getFirst().retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
  }

  @Test
  void aMemberRowCarriesEveryDeclaredPortAndTheTagsWhateverTheirOrigin() {
    CatalogueItemFacts item =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED),
            List.of(
                declaredPort("hardpoint_weapon", P4kValueOrigin.ENCRYPTED),
                declaredPort("hardpoint_weapon", P4kValueOrigin.UNENCRYPTED)),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemDto member = memberRows().getFirst();

    assertThat(member.ports()).containsExactly(memberDeclaredPort(), memberDeclaredPort());
    assertThat(member.tags()).containsExactly("$VNCL", "LaserCannon");
    assertThat(member.requiredTags()).containsExactly("flightReady");
  }

  @Test
  void aPublicRowCarriesOnlyUnencryptedDeclaredPortsWithoutFlags_andTagsOnlyWhenUnencrypted() {
    CatalogueItemFacts encryptedTags =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED),
            List.of(
                declaredPort("hardpoint_weapon", P4kValueOrigin.UNENCRYPTED),
                declaredPort("hardpoint_secret", P4kValueOrigin.ENCRYPTED)),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(encryptedTags));

    ExchangeCatalogItemPublicDto published = publicRows().getFirst();

    assertThat(published.ports())
        .containsExactly(
            new ExchangeCatalogItemPortDefinitionPublicDto(
                0,
                1,
                "hardpoint_weapon",
                1,
                3,
                List.of("WeaponGun.Gun"),
                List.of("$tagA"),
                List.of("$compatible")));
    assertThat(published.tags()).isEmpty();
    assertThat(published.requiredTags()).isEmpty();
  }

  @Test
  void unencryptedTagsAloneMakeARowPublic() {
    CatalogueItemFacts item =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED),
            List.of(),
            P4kValueOrigin.UNENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));

    ExchangeCatalogItemPublicDto published = publicRows().getFirst();

    assertThat(published.className()).isNull();
    assertThat(published.tags()).containsExactly("$VNCL", "LaserCannon");
    assertThat(published.requiredTags()).containsExactly("flightReady");
  }

  @Test
  void anUnencryptedDeclaredPortAloneMakesARowPublic() {
    CatalogueItemFacts item =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED),
            List.of(declaredPort("hardpoint_weapon", P4kValueOrigin.UNENCRYPTED)),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));

    assertThat(publicRows()).singleElement().satisfies(row -> assertThat(row.ports()).hasSize(1));
  }

  @Test
  void theMemberRowMarksEveryDeliveredCorrectedValueWithReasonSourceAndBuild() {
    UUID otherVehicle = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
    CatalogueItemFacts item =
        withPortsAndTags(
            item(
                UUID.randomUUID(),
                UUID.randomUUID(),
                P4kValueOrigin.ENCRYPTED,
                null,
                null,
                null,
                List.of(
                    new CatalogueItemStatValue(
                        "COOLANT_GENERATION", 9.0, "SCWIKI", P4kValueOrigin.ENCRYPTED),
                    new CatalogueItemStatValue(
                        "COOLANT_GENERATION", 12.5, "P4K", P4kValueOrigin.ENCRYPTED)),
                List.of(),
                List.of(
                    new CatalogueItemMountFacts(otherVehicle, 1, 0, P4kValueOrigin.ENCRYPTED),
                    new CatalogueItemMountFacts(VEHICLE, 2, 1, P4kValueOrigin.ENCRYPTED))),
            List.of(),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));
    givenCorrections(
        item,
        correction("type", null, StringNode.valueOf("Radar")),
        correction("stats.cooler.coolingRate", null, DoubleNode.valueOf(10.5)),
        correction(
            "defaultMounts.vehicles[vehicleGuid=" + VEHICLE + "].fixed", null, IntNode.valueOf(3)),
        correction("tags.requiredTags", 0, StringNode.valueOf("flightready")),
        correction("name.en", null, StringNode.valueOf("Brace")),
        correction("ports.ports[0].displayName.en", null, StringNode.valueOf("Gun")));

    List<ExchangeCatalogCorrectionDto> markers = memberRows().getFirst().corrections();

    assertThat(markers)
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/type", "/stats/1/value", "/defaultMounts/1/fixed", "/requiredTags");
    assertThat(markers.getFirst())
        .isEqualTo(
            new ExchangeCatalogCorrectionDto(
                "/type",
                "type",
                null,
                StringNode.valueOf("Radar"),
                CORRECTED,
                "RAW_CHANGED",
                new ExchangeCatalogCorrectionDto.Reason("Typ korrigiert.", "Type corrected."),
                null,
                "SCMDB",
                null));
    assertThat(markers.get(3).index()).isZero();
  }

  @Test
  void thePublicRowMarksOnlyTheCorrectedValuesItDeliversAndNeverWhyOrWho() {
    CatalogueItemFacts item =
        withPortsAndTags(
            item(
                UUID.randomUUID(),
                UUID.randomUUID(),
                P4kValueOrigin.UNENCRYPTED,
                null,
                null,
                null,
                List.of(
                    new CatalogueItemStatValue(
                        "SHIELD_MAX_HEALTH", 1200.5, "P4K", P4kValueOrigin.ENCRYPTED),
                    new CatalogueItemStatValue(
                        "COOLANT_GENERATION", 12.5, "P4K", P4kValueOrigin.UNENCRYPTED)),
                List.of(),
                List.of(new CatalogueItemMountFacts(VEHICLE, 2, 1, P4kValueOrigin.ENCRYPTED))),
            List.of(),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));
    givenCorrections(
        item,
        correction("type", null, StringNode.valueOf("Radar")),
        correction("stats.shield.maxHealth", null, DoubleNode.valueOf(1000.5)),
        correction("stats.cooler.coolingRate", null, DoubleNode.valueOf(10.5)),
        correction(
            "defaultMounts.vehicles[vehicleGuid=" + VEHICLE + "].fixed", null, IntNode.valueOf(3)),
        correction("tags.tags", 0, StringNode.valueOf("$vncl")));

    assertThat(publicRows().getFirst().corrections())
        .containsExactly(
            new ExchangeCatalogCorrectionPublicDto(
                "/type", "type", null, StringNode.valueOf("Radar"), CORRECTED, "RAW_CHANGED"),
            new ExchangeCatalogCorrectionPublicDto(
                "/stats/0/value",
                "stats.cooler.coolingRate",
                null,
                DoubleNode.valueOf(10.5),
                CORRECTED,
                "RAW_CHANGED"));
  }

  @Test
  void anEncryptedColumnIsNotMarkedInThePublicRowButIsInTheMemberRow() {
    CatalogueItemFacts item =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED),
            List.of(),
            P4kValueOrigin.UNENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));
    givenCorrections(item, correction("mass", null, DoubleNode.valueOf(40.5)));

    assertThat(memberRows().getFirst().corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/mass");
    assertThat(publicRows().getFirst().corrections()).isEmpty();
  }

  @Test
  void aCorrectedDeclaredPortIsMarkedInEachVariantThatDeliversThePort() {
    CatalogueItemFacts item =
        withPortsAndTags(
            withId(UUID.randomUUID(), P4kValueOrigin.ENCRYPTED),
            List.of(
                declaredPort("hardpoint_weapon", P4kValueOrigin.ENCRYPTED),
                declaredPort("hardpoint_missile", P4kValueOrigin.UNENCRYPTED)),
            P4kValueOrigin.ENCRYPTED);
    when(reader.allItems()).thenReturn(List.of(item));
    givenCorrections(
        item,
        correction("ports.ports[0].requiredTags", 0, StringNode.valueOf("$compatible")),
        correction("ports.ports[1].maxSize", null, IntNode.valueOf(2)),
        correction("ports.ports[0].displayName.en", null, StringNode.valueOf("Gun")));

    assertThat(memberRows().getFirst().corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer, ExchangeCatalogCorrectionDto::index)
        .containsExactly(tuple("/ports/0/requiredTags", 0), tuple("/ports/1/maxSize", null));
    assertThat(publicRows().getFirst().corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/ports/0/maxSize");
  }

  @Test
  void aRowWithoutCorrectionsCarriesAnEmptyListAndAP4kDeletedRowMarksNothing() {
    CatalogueItemFacts plain = withId(UUID.randomUUID(), P4kValueOrigin.UNENCRYPTED);
    CatalogueItemFacts deleted =
        item(
            UUID.randomUUID(),
            UUID.randomUUID(),
            P4kValueOrigin.UNENCRYPTED,
            P4K_DELETED,
            null,
            null,
            List.of(),
            List.of(),
            List.of());
    when(reader.allItems()).thenReturn(List.of(plain, deleted));
    givenCorrections(deleted, correction("type", null, StringNode.valueOf("Radar")));

    assertThat(memberRows()).allSatisfy(row -> assertThat(row.corrections()).isEmpty());
    assertThat(publicRows()).allSatisfy(row -> assertThat(row.corrections()).isEmpty());
  }

  private void givenCorrections(CatalogueItemFacts item, CatalogueCorrection... markers) {
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.ITEM))
        .thenReturn(Map.of(item.p4kUuid(), List.of(markers)));
  }

  private static CatalogueCorrection correction(String path, Integer index, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        path,
        index,
        raw,
        CORRECTED,
        CatalogueCorrection.State.RAW_CHANGED,
        CatalogueCorrection.Source.SCMDB,
        "Typ korrigiert.",
        "Type corrected.",
        null,
        null);
  }

  private static CatalogueItemPortFacts declaredPort(String name, P4kValueOrigin origin) {
    return new CatalogueItemPortFacts(
        0,
        1,
        name,
        1,
        3,
        List.of("WeaponGun.Gun"),
        List.of("uneditable"),
        List.of("$tagA"),
        List.of("$compatible"),
        LoadoutSlotKind.WEAPON_GUN,
        origin);
  }

  private static ExchangeCatalogItemPortDefinitionDto memberDeclaredPort() {
    return new ExchangeCatalogItemPortDefinitionDto(
        0,
        1,
        "hardpoint_weapon",
        1,
        3,
        List.of("WeaponGun.Gun"),
        List.of("uneditable"),
        List.of("$tagA"),
        List.of("$compatible"),
        LoadoutSlotKind.WEAPON_GUN);
  }

  private static CatalogueItemFacts withPortsAndTags(
      CatalogueItemFacts base, List<CatalogueItemPortFacts> ports, P4kValueOrigin tagOrigin) {
    return new CatalogueItemFacts(
        base.id(),
        base.p4kUuid(),
        base.className(),
        base.name(),
        base.manufacturerId(),
        base.manufacturerP4kUuid(),
        base.type(),
        base.subType(),
        base.size(),
        base.grade(),
        base.itemClass(),
        base.mass(),
        base.kind(),
        base.p4kDeletedAt(),
        base.p4kHiddenAt(),
        base.uexDeletedAt(),
        base.scwikiDeletedAt(),
        base.scwikiSyncedAt(),
        base.unobtainableSince(),
        base.stats(),
        base.defaultLoadout(),
        base.defaultMounts(),
        ports,
        List.of("$VNCL", "LaserCannon"),
        List.of("flightReady"),
        tagOrigin);
  }

  private List<ExchangeCatalogItemDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogItemRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogItemDto.class);
  }

  private List<ExchangeCatalogItemPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogItemRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogItemPublicDto.class);
  }

  private static ExchangeCatalogRetiredDto retiredOf(
      List<ExchangeCatalogItemDto> rows, CatalogueItemFacts item) {
    return rows.stream()
        .filter(row -> row.bt().equals(item.id()))
        .findFirst()
        .orElseThrow()
        .retired();
  }

  private static <T> CatalogueAttested<T> attested(T value, P4kValueOrigin origin) {
    return new CatalogueAttested<>(value, origin);
  }

  private static CatalogueLoadoutPortFacts port(String path, P4kValueOrigin origin) {
    return new CatalogueLoadoutPortFacts(
        path, 1, 2, List.of("Battery"), List.of("uneditable"), HELD_ITEM, HELD_GUID, null, origin);
  }

  private static CatalogueItemFacts withId(UUID id, P4kValueOrigin origin) {
    return item(id, UUID.randomUUID(), origin, null, null, null, List.of(), List.of(), List.of());
  }

  private static CatalogueItemFacts retiredItem(
      boolean p4k,
      Instant p4kDeletedAt,
      Instant p4kHiddenAt,
      Instant uexDeletedAt,
      Instant scwikiDeletedAt,
      Instant scwikiSyncedAt) {
    CatalogueItemFacts base =
        item(
            UUID.randomUUID(),
            p4k ? UUID.randomUUID() : null,
            P4kValueOrigin.UNENCRYPTED,
            p4kDeletedAt,
            p4kHiddenAt,
            scwikiSyncedAt,
            List.of(),
            List.of(),
            List.of());
    return new CatalogueItemFacts(
        base.id(),
        base.p4kUuid(),
        base.className(),
        base.name(),
        base.manufacturerId(),
        base.manufacturerP4kUuid(),
        base.type(),
        base.subType(),
        base.size(),
        base.grade(),
        base.itemClass(),
        base.mass(),
        base.kind(),
        base.p4kDeletedAt(),
        base.p4kHiddenAt(),
        uexDeletedAt,
        scwikiDeletedAt,
        base.scwikiSyncedAt(),
        base.unobtainableSince(),
        base.stats(),
        base.defaultLoadout(),
        base.defaultMounts(),
        base.ports(),
        base.tags(),
        base.requiredTags(),
        base.tagOrigin());
  }

  private static CatalogueItemFacts withWikiDeletion(CatalogueItemFacts base) {
    return new CatalogueItemFacts(
        base.id(),
        base.p4kUuid(),
        base.className(),
        base.name(),
        base.manufacturerId(),
        base.manufacturerP4kUuid(),
        base.type(),
        base.subType(),
        base.size(),
        base.grade(),
        base.itemClass(),
        base.mass(),
        base.kind(),
        base.p4kDeletedAt(),
        base.p4kHiddenAt(),
        base.uexDeletedAt(),
        WIKI_DELETED,
        base.scwikiSyncedAt(),
        base.unobtainableSince(),
        base.stats(),
        base.defaultLoadout(),
        base.defaultMounts(),
        base.ports(),
        base.tags(),
        base.requiredTags(),
        base.tagOrigin());
  }

  private static CatalogueItemFacts item(
      UUID id,
      UUID p4kUuid,
      P4kValueOrigin columnOrigin,
      Instant p4kDeletedAt,
      Instant p4kHiddenAt,
      Instant scwikiSyncedAt,
      List<CatalogueItemStatValue> stats,
      List<CatalogueLoadoutPortFacts> ports,
      List<CatalogueItemMountFacts> mounts) {
    return new CatalogueItemFacts(
        id,
        p4kUuid,
        attested("COOL_AEGS_S01", columnOrigin),
        attested("Bracer", columnOrigin),
        attested(MANUFACTURER, columnOrigin),
        MANUFACTURER_GUID,
        attested("Cooler", columnOrigin),
        attested("UNDEFINED", columnOrigin),
        attested(1, columnOrigin),
        attested("C", columnOrigin),
        attested("MILITARY", columnOrigin),
        attested(42.0, columnOrigin),
        "VEHICLE_ITEM",
        p4kDeletedAt,
        p4kHiddenAt,
        null,
        null,
        scwikiSyncedAt,
        UNOBTAINABLE,
        stats,
        ports,
        mounts,
        List.of(),
        List.of(),
        List.of(),
        P4kValueOrigin.ENCRYPTED);
  }
}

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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutPublicDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The loadouts domain's rows in both variants (REQ-CATX-002, REQ-CATX-025). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogLoadoutRowsTest {

  private static final Instant DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final UUID HELD_ITEM = UUID.randomUUID();
  private static final UUID HELD_GUID = UUID.randomUUID();

  @Mock private CatalogueShipReader reader;

  @Test
  void theDomainIsLoadoutsAndItsRedirectsAreTheShipTypes() {
    ExchangeCatalogLoadoutRows rows = new ExchangeCatalogLoadoutRows(reader);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.LOADOUTS);
    assertThat(rows.domain().getSlug()).isEqualTo("loadouts");
    assertThat(rows.redirectKind()).contains(CatalogueRedirectKind.SHIP_TYPE);
  }

  @Test
  void aMemberRowIsTheShipsWholeLoadoutUnderTheShipsIdsWhateverThePortsOrigin() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));
    when(reader.defaultLoadouts())
        .thenReturn(
            Map.of(
                ship.id(),
                List.of(
                    port("hardpoint_shield", P4kValueOrigin.ENCRYPTED),
                    port("hardpoint_weapon", P4kValueOrigin.UNENCRYPTED))));

    ExchangeCatalogShipLoadoutDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(ship.id());
    assertThat(member.guid()).isEqualTo(ship.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K", "SC_WIKI");
    assertThat(member.ports())
        .containsExactly(
            new ExchangeCatalogLoadoutPortDto(
                "hardpoint_shield",
                1,
                2,
                List.of("WeaponGun"),
                List.of("uneditable"),
                HELD_ITEM,
                HELD_GUID,
                LoadoutSlotKind.WEAPON_GUN),
            new ExchangeCatalogLoadoutPortDto(
                "hardpoint_weapon",
                1,
                2,
                List.of("WeaponGun"),
                List.of("uneditable"),
                HELD_ITEM,
                HELD_GUID,
                LoadoutSlotKind.WEAPON_GUN));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aShipWithoutAStoredLoadoutHasNoRow() {
    CatalogueShipFacts with = ship(UUID.randomUUID(), true, null, null);
    CatalogueShipFacts without = ship(UUID.randomUUID(), true, null, null);
    when(reader.allShips()).thenReturn(List.of(with, without));
    when(reader.defaultLoadouts())
        .thenReturn(Map.of(with.id(), List.of(port("seat", P4kValueOrigin.UNENCRYPTED))));

    assertThat(memberRows())
        .extracting(ExchangeCatalogShipLoadoutDto::bt)
        .containsExactly(with.id());
    assertThat(publicRows())
        .extracting(ExchangeCatalogShipLoadoutPublicDto::bt)
        .containsExactly(with.id());
  }

  @Test
  void aPublicRowCarriesOnlyTheAttestedPortsWithoutTheirFlags() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));
    when(reader.defaultLoadouts())
        .thenReturn(
            Map.of(
                ship.id(),
                List.of(
                    port("hardpoint_shield", P4kValueOrigin.ENCRYPTED),
                    port("hardpoint_weapon", P4kValueOrigin.UNENCRYPTED))));

    ExchangeCatalogShipLoadoutPublicDto row = publicRows().getFirst();

    assertThat(row.bt()).isEqualTo(ship.id());
    assertThat(row.ports())
        .containsExactly(
            new ExchangeCatalogLoadoutPortPublicDto(
                "hardpoint_weapon", 1, 2, List.of("WeaponGun"), HELD_ITEM, HELD_GUID));
    assertThat(row.corrections()).isEmpty();
  }

  @Test
  void aLoadoutWithoutAnAttestedPortIsNotPublic() {
    CatalogueShipFacts ship = ship(UUID.randomUUID(), true, null, null);
    when(reader.allShips()).thenReturn(List.of(ship));
    when(reader.defaultLoadouts())
        .thenReturn(Map.of(ship.id(), List.of(port("seat", P4kValueOrigin.ENCRYPTED))));

    assertThat(publicRows()).isEmpty();
  }

  @Test
  void aHiddenOrReviewHiddenShipsLoadoutIsNotPublicAndADeletedOneIsRetired() {
    CatalogueShipFacts adminHidden = ship(UUID.randomUUID(), false, null, null);
    CatalogueShipFacts reviewHidden = ship(UUID.randomUUID(), true, null, HIDDEN);
    CatalogueShipFacts deleted = ship(UUID.randomUUID(), true, DELETED, null);
    when(reader.allShips()).thenReturn(List.of(adminHidden, reviewHidden, deleted));
    List<CatalogueLoadoutPortFacts> ports = List.of(port("seat", P4kValueOrigin.UNENCRYPTED));
    when(reader.defaultLoadouts())
        .thenReturn(Map.of(adminHidden.id(), ports, reviewHidden.id(), ports, deleted.id(), ports));

    List<ExchangeCatalogShipLoadoutDto> members = memberRows();
    assertThat(byBt(members, adminHidden.id()).visibleInBasetool()).isFalse();
    assertThat(byBt(members, reviewHidden.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", HIDDEN));
    assertThat(byBt(members, deleted.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", DELETED));
    assertThat(publicRows())
        .extracting(ExchangeCatalogShipLoadoutPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void rowsAreOrderedByTheShipsIdText() {
    CatalogueShipFacts high =
        ship(UUID.fromString("ffffffff-0000-0000-0000-000000000001"), true, null, null);
    CatalogueShipFacts low =
        ship(UUID.fromString("00000000-0000-0000-0000-000000000001"), true, null, null);
    when(reader.allShips()).thenReturn(List.of(high, low));
    List<CatalogueLoadoutPortFacts> ports = List.of(port("seat", P4kValueOrigin.UNENCRYPTED));
    when(reader.defaultLoadouts()).thenReturn(Map.of(high.id(), ports, low.id(), ports));

    assertThat(memberRows())
        .extracting(ExchangeCatalogShipLoadoutDto::bt)
        .containsExactly(low.id(), high.id());
  }

  private List<ExchangeCatalogShipLoadoutDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogLoadoutRows(reader),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogShipLoadoutDto.class);
  }

  private List<ExchangeCatalogShipLoadoutPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogLoadoutRows(reader),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogShipLoadoutPublicDto.class);
  }

  private static ExchangeCatalogShipLoadoutDto byBt(
      List<ExchangeCatalogShipLoadoutDto> rows, UUID bt) {
    return rows.stream().filter(row -> row.bt().equals(bt)).findFirst().orElseThrow();
  }

  private static CatalogueLoadoutPortFacts port(String path, P4kValueOrigin origin) {
    return new CatalogueLoadoutPortFacts(
        path,
        1,
        2,
        List.of("WeaponGun"),
        List.of("uneditable"),
        HELD_ITEM,
        HELD_GUID,
        LoadoutSlotKind.WEAPON_GUN,
        origin);
  }

  private static <T> CatalogueAttested<T> encrypted(@Nullable T value) {
    return new CatalogueAttested<>(value, P4kValueOrigin.ENCRYPTED);
  }

  private static CatalogueShipFacts ship(
      UUID id, boolean shown, @Nullable Instant p4kDeletedAt, @Nullable Instant p4kHiddenAt) {
    return new CatalogueShipFacts(
        id,
        UUID.randomUUID(),
        "Avenger Titan",
        encrypted("AEGS_Avenger_Titan"),
        encrypted(null),
        null,
        encrypted(null),
        encrypted(null),
        null,
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        encrypted(null),
        List.of(),
        shown,
        p4kDeletedAt,
        p4kHiddenAt,
        true,
        null,
        null);
  }
}

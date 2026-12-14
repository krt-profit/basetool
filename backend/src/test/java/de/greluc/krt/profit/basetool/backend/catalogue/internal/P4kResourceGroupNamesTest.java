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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Resource groups sharing a name stay distinguishable by their class name (REQ-P4K-025), and each
 * written name carries the origin of what it is built from (REQ-P4K-085).
 */
class P4kResourceGroupNamesTest {

  private static final String DATABASE =
      "libs/foundry/records/resourcetypedatabase/resourcetypedatabase";

  private static final String SYNTHETIC_GUID = "361e993d-9b2e-450c-9315-0fd1bfd3af20";

  private static final String BULK_GUID = "5ae71dc9-d210-42bc-9f2a-1188c3de0aec";

  private static final P4kResourceGroupDto SYNTHETIC =
      group(SYNTHETIC_GUID, "SyntheticMaterials", "Man-made");

  private static final P4kResourceGroupDto BULK = group(BULK_GUID, "Bulk_Supplies", "man-made");

  private static final P4kResourceGroupDto METAL =
      group("9b28b2e4-7df3-43f3-a69a-d82b119e25bf", "Metal", "Metal");

  private static P4kResourceGroupDto group(String guid, String className, String name) {
    return group(guid, className, P4kValueOrigin.ENCRYPTED, name, P4kValueOrigin.ENCRYPTED);
  }

  private static P4kResourceGroupDto group(
      String guid,
      String className,
      P4kValueOrigin identityOrigin,
      String name,
      P4kValueOrigin nameOrigin) {
    return new P4kResourceGroupDto(
        guid,
        className,
        DATABASE,
        identityOrigin,
        new P4kLocalisedText("@test", name, "Hergestellte Produkte", nameOrigin),
        P4kSourced.absent());
  }

  @Test
  void ofGroupsSharingAName_theLowestGuidKeepsItAndTheOthersTakeTheirClassName() {
    P4kResourceGroupNames names = P4kResourceGroupNames.of(List.of(BULK, METAL, SYNTHETIC));

    assertThat(names.english(SYNTHETIC).value()).isEqualTo("Man-made");
    assertThat(names.english(BULK).value()).isEqualTo("man-made (Bulk Supplies)");
    assertThat(names.english(METAL).value()).isEqualTo("Metal");
    assertThat(names.german(SYNTHETIC).value()).isEqualTo("Hergestellte Produkte");
    assertThat(names.german(BULK).value()).isEqualTo("Hergestellte Produkte (Bulk Supplies)");
    assertThat(names.german(METAL).value()).isEqualTo("Hergestellte Produkte (Metal)");
  }

  @Test
  void theOrderOfTheCatalogue_doesNotDecideWhichGroupKeepsThePlainName() {
    P4kResourceGroupNames forward = P4kResourceGroupNames.of(List.of(SYNTHETIC, BULK));
    P4kResourceGroupNames backward = P4kResourceGroupNames.of(List.of(BULK, SYNTHETIC));

    assertThat(backward.english(BULK)).isEqualTo(forward.english(BULK));
    assertThat(backward.english(SYNTHETIC)).isEqualTo(forward.english(SYNTHETIC));
  }

  @Test
  void aPlainName_carriesTheNamesOrigin_andANameTheClassNameTellsApart_theClassNamesToo() {
    P4kResourceGroupDto synthetic =
        group(
            SYNTHETIC_GUID,
            "SyntheticMaterials",
            P4kValueOrigin.ENCRYPTED,
            "Man-made",
            P4kValueOrigin.UNENCRYPTED);
    P4kResourceGroupDto bulk =
        group(
            BULK_GUID,
            "Bulk_Supplies",
            P4kValueOrigin.ENCRYPTED,
            "man-made",
            P4kValueOrigin.UNENCRYPTED);

    P4kResourceGroupNames names = P4kResourceGroupNames.of(List.of(synthetic, bulk));

    assertThat(names.english(synthetic))
        .isEqualTo(new P4kSourced<>("Man-made", P4kValueOrigin.UNENCRYPTED));
    assertThat(names.german(synthetic))
        .isEqualTo(new P4kSourced<>("Hergestellte Produkte", P4kValueOrigin.UNENCRYPTED));
    assertThat(names.english(bulk))
        .isEqualTo(new P4kSourced<>("man-made (Bulk Supplies)", P4kValueOrigin.ENCRYPTED));
    assertThat(names.german(bulk))
        .isEqualTo(
            new P4kSourced<>("Hergestellte Produkte (Bulk Supplies)", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aGroupWithoutAName_takesItsClassNameWithTheIdentitysOrigin() {
    P4kResourceGroupDto placeholder =
        new P4kResourceGroupDto(
            BULK_GUID,
            "HeatPlaceholder",
            DATABASE,
            P4kValueOrigin.UNENCRYPTED,
            new P4kLocalisedText("@LOC_PLACEHOLDER", null, null, P4kValueOrigin.ENCRYPTED),
            P4kSourced.absent());

    P4kResourceGroupNames names = P4kResourceGroupNames.of(List.of(placeholder));

    assertThat(names.english(placeholder))
        .isEqualTo(new P4kSourced<>("HeatPlaceholder", P4kValueOrigin.UNENCRYPTED));
    assertThat(names.german(placeholder)).isEqualTo(P4kSourced.absent());
  }

  @Test
  void aClassNameReadsAsWords() {
    assertThat(P4kResourceGroupNames.readable("Bulk_Supplies")).isEqualTo("Bulk Supplies");
    assertThat(P4kResourceGroupNames.readable("SyntheticMaterials"))
        .isEqualTo("Synthetic Materials");
    assertThat(P4kResourceGroupNames.readable("ShipAmmoSize1")).isEqualTo("Ship Ammo Size1");
  }
}

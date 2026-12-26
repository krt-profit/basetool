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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A shop has one name on every page: UEX's when it is linked, else the tidied one of the game. */
class ShopNamesTest {

  @ParameterizedTest
  @CsvSource({
    "CryAstro_Resupply_All, Lorville, CryAstro Resupply All",
    "TammanyAndSons_Lorville, Lorville, TammanyAndSons",
    "KelTo_NewBabbage, New Babbage, KelTo",
    "Skutters_GrimHex, GrimHEX, Skutters",
    "Covalex-Orison, Orison, Covalex",
    "Orison_CrusaderTour, Orison, CrusaderTour",
    "L_TDD_Transfers_Lorville, Lorville, TDD Transfers",
    "SCShop_RestStop_Bar_Rund, Checkmate, RestStop Bar Rund",
    "RS_RefineryStore_JP, , RefineryStore JP",
    "XS_S2c_indy_miner_001_frost, , S2c indy miner 001 frost",
    "Pharmacy_RestStop_ARC-L1, , Pharmacy RestStop ARC-L1",
  })
  @DisplayName("prefix, place and underscores go, words written together stay")
  void aNameOfTheGameIsTidied(String gameName, String place, String shown) {
    assertThat(ShopNames.shown(null, gameName, place)).isEqualTo(shown);
  }

  @ParameterizedTest
  @CsvSource({
    "OrisonProvidenceSurplus, Orison, OrisonProvidenceSurplus",
    "Store_Area181, Area18, Store Area181",
    "SCShopping_Mall, , SCShopping Mall",
    "Luxury_L_Wing, , Luxury L Wing",
  })
  @DisplayName("a part of a word is neither a prefix nor the place")
  void onlyWholeWordsGo(String gameName, String place, String shown) {
    assertThat(ShopNames.shown(null, gameName, place)).isEqualTo(shown);
  }

  @Test
  @DisplayName("a name that would vanish stays as the game has it")
  void aNameThatWouldVanishStays() {
    assertThat(ShopNames.shown(null, "L_Lorville", "Lorville")).isEqualTo("L_Lorville");
    assertThat(ShopNames.shown(null, "S_", null)).isEqualTo("S_");
  }

  @Test
  @DisplayName("a linked shop keeps the name of UEX")
  void aLinkedShopKeepsItsUexName() {
    assertThat(ShopNames.shown("Admin - Lorville", "L_AdminOffice_Lorville", "Lorville"))
        .isEqualTo("Admin - Lorville");
  }
}

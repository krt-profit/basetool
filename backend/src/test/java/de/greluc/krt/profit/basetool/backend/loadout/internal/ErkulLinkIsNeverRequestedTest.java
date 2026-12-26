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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import de.greluc.krt.profit.basetool.backend.architecture.ModuleSubjects;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import org.junit.jupiter.api.Test;

/**
 * No code path requests an Erkul link (REQ-LOADOUT-012, ADR-0492): the module that stores the links
 * uses no HTTP client, and no other module reads one.
 */
class ErkulLinkIsNeverRequestedTest {

  private static final String LOADOUT = "de.greluc.krt.profit.basetool.backend.loadout..";

  private static final JavaClasses PRODUCTION = ModuleSubjects.importBackendMainClasses();

  @Test
  void theLoadoutModule_opensNoConnection() {
    noClasses()
        .that()
        .resideInAPackage(LOADOUT)
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "java.net.http..",
            "org.springframework.http.client..",
            "org.springframework.web.client..",
            "org.springframework.web.reactive..",
            "org.springframework.web.service..")
        .orShould()
        .dependOnClassesThat()
        .belongToAnyOf(URL.class, URLConnection.class, HttpURLConnection.class, Socket.class)
        .check(PRODUCTION);
  }

  @Test
  void noOtherModule_readsALoadoutsLink() {
    noClasses()
        .that()
        .resideOutsideOfPackage(LOADOUT)
        .should()
        .callMethod(Loadout.class, "getErkulUrl")
        .orShould()
        .callMethod(LoadoutDto.class, "erkulUrl")
        .check(PRODUCTION);
  }
}

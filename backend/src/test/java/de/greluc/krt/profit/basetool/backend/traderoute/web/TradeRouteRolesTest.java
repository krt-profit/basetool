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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.RoleGates;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who reaches the endpoints of the route tool (REQ-TRADE-165). */
class TradeRouteRolesTest {

  @Test
  void anAccountWithBankRolesOnlyIsRefusedByEveryEndpoint() {
    List<Method> endpoints = endpoints();

    assertThat(endpoints.stream().<Object>map(Method::getDeclaringClass))
        .contains(TradeRouteStateController.class, TradeRouteAdminController.class);
    assertThat(endpoints)
        .allMatch(endpoint -> RoleGates.granted(endpoint, Roles.authority(Roles.ADMIN)))
        .noneMatch(endpoint ->
            RoleGates.granted(
                endpoint,
                Roles.authority(Roles.BANK_EMPLOYEE),
                Roles.authority(Roles.BANK_MANAGEMENT)));
  }

  private static List<Method> endpoints() {
    ClassPathScanningCandidateComponentProvider controllers =
        new ClassPathScanningCandidateComponentProvider(false);
    controllers.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    return controllers.findCandidateComponents(TradeRouteGate.class.getPackageName()).stream()
        .map(found -> ClassUtils.resolveClassName(found.getBeanClassName(), null))
        .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
        .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
        .toList();
  }
}

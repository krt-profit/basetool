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

package de.greluc.krt.profit.basetool.backend.operation.web;

import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationAccessPolicy;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationPayoutService;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Who may read the trade routes of an operation they can see (REQ-TRADE-104, REQ-TRADE-165). It
 * mocks the beans of {@link OperationPayoutPaidOutSecurityTest} to run in the same context.
 */
@SpringBootTest
class OperationRoutesControllerTest {

  private static final UUID OPERATION = UUID.randomUUID();
  private static final String DISABLED = "TRADE_ROUTES_DISABLED";

  @Autowired private WebApplicationContext context;
  @MockitoBean private OperationPayoutService operationPayoutService;
  @MockitoBean private OperationAccessPolicy operationAccessPolicy;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private SystemSettings settings;

  private MockMvc mockMvc;
  private RouteToolSwitchRow routeTool;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    routeTool = new RouteToolSwitchRow(jdbc);
  }

  @AfterEach
  void restoreTheSwitch() {
    routeTool.restore();
  }

  /** The operation does not exist, which only a caller past the gate learns. */
  @Test
  void bankRolesAloneAreRefusedAnOperationTheyCanSee() throws Exception {
    when(operationAccessPolicy.canSeeOperation(OPERATION)).thenReturn(true);
    switchTool(true);

    routesFor(Roles.BANK_EMPLOYEE, Roles.BANK_MANAGEMENT).andExpect(status().isForbidden());
    routesFor(Roles.KRT_MEMBER)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value(not(DISABLED)));
  }

  @Test
  void theRoutesCloseWithTheTool() throws Exception {
    when(operationAccessPolicy.canSeeOperation(OPERATION)).thenReturn(true);
    switchTool(false);

    routesFor(Roles.KRT_MEMBER)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value(DISABLED));
  }

  private void switchTool(boolean on) {
    settings.putSettingValue(RouteToolSwitchRow.KEY, String.valueOf(on));
  }

  private ResultActions routesFor(String... roles) throws Exception {
    String[] authorities = Arrays.stream(roles).map(Roles::authority).toArray(String[]::new);
    return mockMvc.perform(
        get("/api/v1/operations/{id}/trade-routes", OPERATION)
            .with(jwt().authorities(AuthorityUtils.createAuthorityList(authorities))));
  }
}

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

package de.greluc.krt.profit.basetool.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditReportService;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Binds the audit viewer's {@code eventType} parameter (REQ-AUDIT-001, ADR-0430): a stored name
 * filters on that type, an empty value filters on nothing, and a name no area declares is a bad
 * request.
 */
@SpringBootTest
class AuditAdminControllerEventTypeBindingTest {

  @Autowired private WebApplicationContext context;
  private MockMvc mockMvc;

  @MockitoBean private AuditService auditService;
  @MockitoBean private AuditReportService auditReportService;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(auditService.getEvents(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(Page.empty());
  }

  @Test
  void aStoredName_filtersOnThatType() throws Exception {
    mockMvc
        .perform(asAdmin(get("/api/v1/audit/HANGAR").param("eventType", "HANGAR_SHIP_CREATED")))
        .andExpect(status().isOk());

    verify(auditService)
        .getEvents(
            eq(AuditDomain.HANGAR),
            isNull(),
            isNull(),
            isNull(),
            eq(HangarAuditEventType.HANGAR_SHIP_CREATED),
            isNull(),
            any());
  }

  @Test
  void anEmptyValue_filtersOnNothing() throws Exception {
    mockMvc
        .perform(asAdmin(get("/api/v1/audit/HANGAR").param("eventType", "")))
        .andExpect(status().isOk());

    verify(auditService)
        .getEvents(eq(AuditDomain.HANGAR), isNull(), isNull(), isNull(), isNull(), isNull(), any());
  }

  @Test
  void aNameNoAreaDeclares_isABadRequest() throws Exception {
    mockMvc
        .perform(asAdmin(get("/api/v1/audit/HANGAR").param("eventType", "NO_SUCH_AUDIT_EVENT")))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(auditService);
  }

  private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
    return request.with(
        jwt()
            .jwt(j -> j.subject(UUID.randomUUID().toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")));
  }
}

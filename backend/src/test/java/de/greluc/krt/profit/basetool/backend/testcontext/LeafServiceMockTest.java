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

package de.greluc.krt.profit.basetool.backend.testcontext;

import de.greluc.krt.profit.basetool.backend.bank.internal.BankReportRenderer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDataClient;
import de.greluc.krt.profit.basetool.backend.privacy.api.DataExportReportService;
import de.greluc.krt.profit.basetool.backend.privacy.api.DataExportService;
import de.greluc.krt.profit.basetool.backend.privacy.api.DeletionRequestService;
import de.greluc.krt.profit.basetool.backend.privacy.api.PersonSearchService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryImportService;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Boots the whole application with one agreed set of leaf-service mocks, so every test that mocks
 * some of them shares a single cached context (REQ-OPS-041).
 *
 * <p>A test obtains a mock with {@code @Autowired} and stubs it explicitly. Only a bean that no
 * security bean, filter, converter or argument resolver reaches may join the set; {@code
 * LeafServiceMockSecurityTest} fails the build otherwise.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@MockitoBean(
    types = {
      BankReportRenderer.class,
      DataExportReportService.class,
      DataExportService.class,
      DeletionRequestService.class,
      MaterialExternalAliasService.class,
      PersonSearchService.class,
      RefineryImportService.class,
      ScmdbDataClient.class,
      SyncReportService.class,
      UexClient.class
    })
public @interface LeafServiceMockTest {}

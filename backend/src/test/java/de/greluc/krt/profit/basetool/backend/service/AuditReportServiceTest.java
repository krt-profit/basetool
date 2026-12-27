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

package de.greluc.krt.profit.basetool.backend.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventMapper;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditReportService;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.BlueprintAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.ConnectedAppsAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.InventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.MarketAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.OperationAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.PatchChangeAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.PersonalInventoryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.PurchasingAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.RefineryAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.ReputationAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.RoleAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.SupplyAuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.platform.api.pdf.KrtPdfDocuments;
import de.greluc.krt.profit.basetool.backend.support.BackendPdfDocuments;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.context.MessageSource;

/**
 * Unit tests for {@link AuditReportService}: the period PDF carries the area's events (raw event
 * code + subject label, asserted via {@code PdfTextExtractor}), each export records the matching
 * {@code *_AUDIT_EXPORTED} audit event, and an inverted period is rejected (REQ-AUDIT-003). The PDF
 * render is static (no Spring context needed); the message bundle is stubbed to return the key.
 */
@ExtendWith(MockitoExtension.class)
class AuditReportServiceTest {

  @Mock private AuditEventRepository auditEventRepository;
  @Mock private AuditService auditService;
  @Mock private AuditEventMapper auditEventMapper;
  @Mock private MessageSource messageSource;

  @InjectMocks private AuditReportService auditReportService;

  @Spy private KrtPdfDocuments pdfDocuments = BackendPdfDocuments.pinned();

  /**
   * Expected {@code AuditDomain -> *_AUDIT_EXPORTED} mapping, kept independent of the production
   * switch so a wrong arm is caught.
   */
  private static final Map<AuditDomain, AuditEventType> EXPECTED_EXPORT_TYPE =
      Map.ofEntries(
          Map.entry(AuditDomain.INVENTORY, InventoryAuditEventType.INVENTORY_AUDIT_EXPORTED),
          Map.entry(AuditDomain.JOB_ORDER, JobOrderAuditEventType.JOB_ORDER_AUDIT_EXPORTED),
          Map.entry(AuditDomain.REFINERY, RefineryAuditEventType.REFINERY_AUDIT_EXPORTED),
          Map.entry(
              AuditDomain.PERSONAL_INVENTORY,
              PersonalInventoryAuditEventType.PERSONAL_INVENTORY_AUDIT_EXPORTED),
          Map.entry(AuditDomain.MISSION, MissionAuditEventType.MISSION_AUDIT_EXPORTED),
          Map.entry(AuditDomain.OPERATION, OperationAuditEventType.OPERATION_AUDIT_EXPORTED),
          Map.entry(AuditDomain.ROLE, RoleAuditEventType.ROLE_AUDIT_EXPORTED),
          Map.entry(AuditDomain.MARKET, MarketAuditEventType.MARKET_AUDIT_EXPORTED),
          Map.entry(AuditDomain.HANGAR, HangarAuditEventType.HANGAR_AUDIT_EXPORTED),
          Map.entry(AuditDomain.BLUEPRINT, BlueprintAuditEventType.BLUEPRINT_AUDIT_EXPORTED),
          Map.entry(
              AuditDomain.CONNECTED_APPS,
              ConnectedAppsAuditEventType.CONNECTED_APPS_AUDIT_EXPORTED),
          Map.entry(AuditDomain.SUPPLY, SupplyAuditEventType.SUPPLY_AUDIT_EXPORTED),
          Map.entry(AuditDomain.PURCHASING, PurchasingAuditEventType.PURCHASING_AUDIT_EXPORTED),
          Map.entry(AuditDomain.CATALOGUE, CatalogueAuditEventType.CATALOGUE_AUDIT_EXPORTED),
          Map.entry(
              AuditDomain.PATCH_CHANGE, PatchChangeAuditEventType.PATCH_CHANGE_AUDIT_EXPORTED),
          Map.entry(AuditDomain.REPUTATION, ReputationAuditEventType.REPUTATION_AUDIT_EXPORTED),
          Map.entry(AuditDomain.TRADE_ROUTE, TradeRouteAuditEventType.TRADE_ROUTE_AUDIT_EXPORTED),
          Map.entry(AuditDomain.LOADOUT, LoadoutAuditEventType.LOADOUT_AUDIT_EXPORTED));

  @Test
  void export_rendersEventsAndRecordsExportEvent() throws IOException {
    lenient()
        .when(messageSource.getMessage(any(String.class), isNull(), eq(Locale.GERMAN)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
    Instant to = Instant.now().plus(1, ChronoUnit.HOURS);
    AuditEvent event =
        AuditEvent.builder()
            .occurredAt(Instant.now())
            .domain(AuditDomain.INVENTORY)
            .eventType(InventoryAuditEventType.INVENTORY_ITEM_CREATED)
            .actorHandle("logi_jo")
            .subjectLabel("Quantanium @ Port Olisar")
            .details("qty=5.0")
            .build();
    when(auditEventRepository.findForExport(AuditDomain.INVENTORY, from, to))
        .thenReturn(List.of(event));

    byte[] pdf = auditReportService.generateAuditLogPdf(AuditDomain.INVENTORY, from, to, null);

    String compact = extractText(pdf).replaceAll("\\s+", "");
    assertTrue(compact.contains("INVENTORY_ITEM_CREATED"), "raw event code present");
    assertTrue(compact.contains("logi_jo"), "actor handle present");
    assertTrue(compact.contains("Quantanium@PortOlisar"), "subject label present");
    verify(auditService)
        .record(
            eq(InventoryAuditEventType.INVENTORY_AUDIT_EXPORTED),
            isNull(),
            isNull(),
            isNull(),
            any());
  }

  @Test
  void exportJson_mapsEventsAndRecordsExportEvent() {
    Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
    Instant to = Instant.now().plus(1, ChronoUnit.HOURS);
    AuditEvent event =
        AuditEvent.builder()
            .domain(AuditDomain.JOB_ORDER)
            .eventType(JobOrderAuditEventType.JOB_ORDER_CREATED)
            .build();
    AuditEventDto dto =
        new AuditEventDto(
            null,
            Instant.now(),
            AuditDomain.JOB_ORDER,
            JobOrderAuditEventType.JOB_ORDER_CREATED,
            "logi_jo",
            null,
            "#7 'X'",
            null,
            "d",
            "basetool-frontend");
    when(auditEventRepository.findForExport(AuditDomain.JOB_ORDER, from, to))
        .thenReturn(List.of(event));
    when(auditEventMapper.toDto(event)).thenReturn(dto);

    List<AuditEventDto> result =
        auditReportService.generateAuditLogJson(AuditDomain.JOB_ORDER, from, to);

    org.junit.jupiter.api.Assertions.assertEquals(List.of(dto), result);
    verify(auditService)
        .record(
            eq(JobOrderAuditEventType.JOB_ORDER_AUDIT_EXPORTED),
            isNull(),
            isNull(),
            isNull(),
            any());
  }

  @Test
  void export_rejectsInvertedPeriod() {
    Instant from = Instant.now();
    Instant to = from.minus(1, ChronoUnit.HOURS);
    assertThrows(
        BadRequestException.class,
        () -> auditReportService.generateAuditLogPdf(AuditDomain.REFINERY, from, to, null));
    assertThrows(
        BadRequestException.class,
        () -> auditReportService.generateAuditLogJson(AuditDomain.REFINERY, from, to));
  }

  @Test
  void export_rejectsOversizedPeriod() {
    Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
    Instant to = Instant.now().plus(1, ChronoUnit.HOURS);

    when(auditEventRepository.countForExport(AuditDomain.INVENTORY, from, to)).thenReturn(100_001L);
    assertThrows(
        BadRequestException.class,
        () -> auditReportService.generateAuditLogPdf(AuditDomain.INVENTORY, from, to, null));

    when(auditEventRepository.countForExport(AuditDomain.JOB_ORDER, from, to)).thenReturn(100_001L);
    assertThrows(
        BadRequestException.class,
        () -> auditReportService.generateAuditLogJson(AuditDomain.JOB_ORDER, from, to));
  }

  @Test
  void export_acceptsExactlyTheCapRowCount() {
    lenient()
        .when(messageSource.getMessage(any(String.class), isNull(), eq(Locale.GERMAN)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
    Instant to = Instant.now().plus(1, ChronoUnit.HOURS);
    when(auditEventRepository.countForExport(AuditDomain.REFINERY, from, to)).thenReturn(100_000L);
    when(auditEventRepository.findForExport(AuditDomain.REFINERY, from, to)).thenReturn(List.of());

    byte[] pdf = auditReportService.generateAuditLogPdf(AuditDomain.REFINERY, from, to, null);
    org.junit.jupiter.api.Assertions.assertNotNull(pdf);
    verify(auditService)
        .record(
            eq(RefineryAuditEventType.REFINERY_AUDIT_EXPORTED),
            isNull(),
            isNull(),
            isNull(),
            any());
  }

  @ParameterizedTest
  @EnumSource(AuditDomain.class)
  void export_recordsDomainSpecificExportEventType(AuditDomain domain) {
    lenient()
        .when(messageSource.getMessage(any(String.class), isNull(), eq(Locale.GERMAN)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    Instant from = Instant.now().minus(1, ChronoUnit.HOURS);
    Instant to = Instant.now().plus(1, ChronoUnit.HOURS);
    when(auditEventRepository.countForExport(domain, from, to)).thenReturn(0L);
    when(auditEventRepository.findForExport(domain, from, to)).thenReturn(List.of());

    auditReportService.generateAuditLogPdf(domain, from, to, null);

    AuditEventType expected = EXPECTED_EXPORT_TYPE.get(domain);
    org.junit.jupiter.api.Assertions.assertNotNull(
        expected, "no expected export event type mapped for domain " + domain);
    verify(auditService).record(eq(expected), isNull(), isNull(), isNull(), any());
  }

  private static String extractText(byte[] pdf) throws IOException {
    PdfReader reader = new PdfReader(pdf);
    try {
      StringBuilder text = new StringBuilder();
      PdfTextExtractor extractor = new PdfTextExtractor(reader);
      for (int page = 1; page <= reader.getNumberOfPages(); page++) {
        text.append(extractor.getTextFromPage(page)).append('\n');
      }
      return text.toString();
    } finally {
      reader.close();
    }
  }
}

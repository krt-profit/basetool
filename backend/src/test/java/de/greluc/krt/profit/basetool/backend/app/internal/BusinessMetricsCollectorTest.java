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

package de.greluc.krt.profit.basetool.backend.app.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.bank.api.BankMetricNames;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRequestRepository;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRequestStatus;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBusinessGauges;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintMetricNames;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintAliasBusinessGauges;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintExternalAliasRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueStatBusinessGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptOverrideBusinessGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemFactValueRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemPortRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueBusinessGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueRevision;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportBusinessGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportChangeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportDueService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewCaseRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStampedRows;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UnobtainableItemBusinessGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFlagGauges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairsService;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.IdentityMetricNames;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.internal.ErasedAccountRepository;
import de.greluc.krt.profit.basetool.backend.identity.internal.IdentityBusinessGauges;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMetricNames;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderBusinessGauges;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ActiveLoadoutRepository;
import de.greluc.krt.profit.basetool.backend.loadout.internal.DisputedValueRepository;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutBusinessGauges;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculator;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutConditionCounts;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutRepository;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareReportRepository;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutStatusRecheckGauge;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutStatusRecheckRepository;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValueReportRepository;
import de.greluc.krt.profit.basetool.backend.materialexchange.api.MaterialExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.materialexchange.internal.MaterialExchangeBusinessGauges;
import de.greluc.krt.profit.basetool.backend.materialexchange.internal.MaterialExchangeOfferRepository;
import de.greluc.krt.profit.basetool.backend.materialexchange.internal.MaterialExchangeOfferStatus;
import de.greluc.krt.profit.basetool.backend.materialexchange.internal.MaterialExchangeRequestRepository;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationBusinessGauges;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import de.greluc.krt.profit.basetool.backend.privacy.api.DeletionRequestRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.DeletionRequestStatus;
import de.greluc.krt.profit.basetool.backend.privacy.api.PrivacyMetricNames;
import de.greluc.krt.profit.basetool.backend.privacy.internal.DeletionRequestBusinessGauges;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryBusinessGauges;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderRepository;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationRepository;
import de.greluc.krt.profit.basetool.backend.reputation.internal.MemberReputationSharingRepository;
import de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationBusinessGauges;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.internal.SharingBanRepository;
import de.greluc.krt.profit.basetool.backend.sharing.internal.SharingBusinessGauges;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapBusinessGauges;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapResponse;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapService;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link BusinessMetricsCollector}: the fixed-cadence sweep populates the
 * queue-depth and oldest-pending-age gauges from the repository counts, an empty queue reports
 * {@code 0}, and the {@code status}-tagged gauges are keyed by the bounded lifecycle enum.
 */
@ExtendWith(MockitoExtension.class)
class BusinessMetricsCollectorTest {

  @Mock private UserRepository userRepository;
  @Mock private BlueprintExternalAliasRepository blueprintAliases;
  @Mock private LoadoutRepository loadouts;
  @Mock private ActiveLoadoutRepository activeLoadouts;
  @Mock private LoadoutShareReportRepository loadoutShareReports;
  @Mock private LoadoutValueReportRepository loadoutValueReports;
  @Mock private DisputedValueRepository disputedValues;
  @Mock private LoadoutCalculator loadoutCalculator;
  @Mock private LoadoutConditionCounts loadoutConditions;
  @Mock private LoadoutStatusRecheckRepository loadoutRechecks;
  @Mock private ShareCodes shareCodes;
  @Mock private SharingBanRepository sharingBans;
  @Mock private MemberReputationRepository memberReputations;
  @Mock private MemberReputationSharingRepository memberReputationSharings;
  @Mock private BankBookingRequestRepository bankBookingRequestRepository;
  @Mock private JobOrderRepository jobOrderRepository;
  @Mock private DeletionRequestRepository deletionRequestRepository;
  @Mock private ErasedAccountRepository erasedAccountRepository;
  @Mock private OperationRepository operationRepository;
  @Mock private RefineryOrderRepository refineryOrderRepository;
  @Mock private P4kImportJobRepository p4kImportJobRepository;
  @Mock private P4kImportRunRepository p4kImportRunRepository;
  @Mock private ExternalSyncRunRepository externalSyncRunRepository;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private P4kImportChangeRepository p4kImportChangeRepository;
  @Mock private P4kReviewCaseRepository p4kReviewCaseRepository;
  @Mock private P4kStampedRows p4kStampedRows;
  @Mock private MaterialExchangeOfferRepository materialExchangeOfferRepository;
  @Mock private MaterialExchangeRequestRepository materialExchangeRequestRepository;
  @Mock private GameItemStatRepository gameItemStatRepository;
  @Mock private GameItemWeaponModeRepository gameItemWeaponModeRepository;
  @Mock private GameItemFactValueRepository gameItemFactValueRepository;
  @Mock private GameItemPortRepository gameItemPortRepository;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private LoanerMatrixTextRepository loanerMatrixTextRepository;
  @Mock private LoanerPairsService loanerPairsService;
  @Mock private StarmapService starmapService;

  private SimpleMeterRegistry registry;
  private BusinessMetricsCollector collector;

  @BeforeEach
  void setUp() {
    lenient()
        .when(loadoutConditions.current())
        .thenReturn(new LoadoutConditionCounts.Counts(Instant.EPOCH, 0, 0));
    lenient().when(starmapService.read()).thenReturn(new StarmapResponse(List.of(), List.of(), 10));
    registry = new SimpleMeterRegistry();
    collector =
        new BusinessMetricsCollector(
            registry,
            List.of(
                new IdentityBusinessGauges(userRepository, erasedAccountRepository),
                new DeletionRequestBusinessGauges(deletionRequestRepository),
                new BlueprintAliasBusinessGauges(blueprintAliases),
                new LoadoutBusinessGauges(
                    loadouts,
                    activeLoadouts,
                    loadoutConditions,
                    shareCodes,
                    loadoutShareReports,
                    loadoutValueReports,
                    disputedValues,
                    loadoutCalculator,
                    Clock.systemUTC()),
                new SharingBusinessGauges(sharingBans),
                new LoadoutStatusRecheckGauge(loadoutRechecks),
                new ReputationBusinessGauges(memberReputations, memberReputationSharings),
                new BankBusinessGauges(bankBookingRequestRepository),
                new JobOrderBusinessGauges(jobOrderRepository),
                new OperationBusinessGauges(operationRepository),
                new RefineryBusinessGauges(refineryOrderRepository),
                new P4kImportBusinessGauges(p4kImportJobRepository),
                new P4kCatalogueBusinessGauges(
                    new P4kImportDueService(
                        p4kImportRunRepository, externalSyncRunRepository, gameItemRepository),
                    p4kImportRunRepository,
                    p4kImportChangeRepository,
                    p4kReviewCaseRepository,
                    p4kStampedRows,
                    new P4kCatalogueRevision()),
                new MaterialExchangeBusinessGauges(
                    materialExchangeOfferRepository, materialExchangeRequestRepository),
                new CatalogueStatBusinessGauges(
                    gameItemStatRepository,
                    gameItemWeaponModeRepository,
                    gameItemFactValueRepository,
                    gameItemPortRepository),
                new UnobtainableItemBusinessGauges(gameItemRepository),
                new ConceptOverrideBusinessGauges(shipTypeRepository),
                new LoanerMatrixFlagGauges(
                    loanerMatrixTextRepository, shipTypeRepository, loanerPairsService),
                new StarmapBusinessGauges(starmapService, Clock.systemUTC())),
            new TaskMetrics(registry));
    collector.registerGauges();
  }

  @Test
  void refresh_populatesQueueDepthAndOldestAgeGaugesFromRepositories() {
    when(blueprintAliases.countPendingReviews()).thenReturn(6L);
    when(userRepository.countByApprovalStatus(ApprovalStatus.PENDING)).thenReturn(3L);
    when(userRepository.findOldestCreatedAtByApprovalStatus(ApprovalStatus.PENDING))
        .thenReturn(Instant.now().minusSeconds(120));
    when(bankBookingRequestRepository.countByStatus(BankBookingRequestStatus.PENDING))
        .thenReturn(4L);
    when(jobOrderRepository.countByStatus(JobOrderStatus.OPEN)).thenReturn(5L);
    when(jobOrderRepository.countByStatus(JobOrderStatus.IN_PROGRESS)).thenReturn(2L);
    when(p4kImportJobRepository.countByStatus(P4kImportJobStatus.PENDING)).thenReturn(1L);
    when(materialExchangeOfferRepository.countByStatus(MaterialExchangeOfferStatus.ACTIVE))
        .thenReturn(7L);

    collector.refresh();

    assertThat(gauge(BlueprintMetricNames.ALIAS_REVIEWS_PENDING)).isEqualTo(6.0d);
    assertThat(gauge(IdentityMetricNames.REGISTRATION_PENDING)).isEqualTo(3.0d);
    assertThat(gauge(IdentityMetricNames.REGISTRATION_PENDING_OLDEST_AGE))
        .isGreaterThanOrEqualTo(119.0d);
    assertThat(gauge(BankMetricNames.BANK_BOOKING_REQUEST_PENDING)).isEqualTo(4.0d);
    assertThat(statusGauge(JobOrderMetricNames.JOB_ORDER_OPEN, JobOrderStatus.OPEN.name()))
        .isEqualTo(5.0d);
    assertThat(statusGauge(JobOrderMetricNames.JOB_ORDER_OPEN, JobOrderStatus.IN_PROGRESS.name()))
        .isEqualTo(2.0d);
    assertThat(
            statusGauge(
                CatalogueMetricNames.P4K_IMPORT_JOB_PENDING, P4kImportJobStatus.PENDING.name()))
        .isEqualTo(1.0d);
    assertThat(
            statusGauge(
                MaterialExchangeMetricNames.MATERIAL_EXCHANGE_ACTIVE,
                MaterialExchangeOfferStatus.ACTIVE.name()))
        .isEqualTo(7.0d);
  }

  @Test
  void refresh_reportsZeroForEmptyQueuesAndAges() {
    collector.refresh();

    assertThat(gauge(IdentityMetricNames.REGISTRATION_PENDING)).isEqualTo(0.0d);
    assertThat(gauge(BankMetricNames.BANK_BOOKING_REQUEST_PENDING_OLDEST_AGE)).isEqualTo(0.0d);
    assertThat(statusGauge(JobOrderMetricNames.JOB_ORDER_OPEN, JobOrderStatus.OPEN.name()))
        .isEqualTo(0.0d);
    assertThat(gauge(IdentityMetricNames.USERS_PENDING_DELETION)).isEqualTo(0.0d);
    assertThat(gauge(IdentityMetricNames.USERS_PENDING_DELETION_OLDEST_AGE)).isEqualTo(0.0d);
    assertThat(gauge(PrivacyMetricNames.DELETION_REQUEST_PENDING)).isEqualTo(0.0d);
    assertThat(gauge(PrivacyMetricNames.DELETION_REQUEST_PENDING_OLDEST_AGE)).isEqualTo(0.0d);
  }

  @Test
  void refresh_populatesTheDeletionRequestQueueGauges() {
    when(deletionRequestRepository.countByStatus(DeletionRequestStatus.PENDING)).thenReturn(1L);
    when(deletionRequestRepository.findOldestCreatedAtByStatus(DeletionRequestStatus.PENDING))
        .thenReturn(Instant.now().minus(20, ChronoUnit.DAYS));

    collector.refresh();

    assertThat(gauge(PrivacyMetricNames.DELETION_REQUEST_PENDING)).isEqualTo(1.0d);
    assertThat(gauge(PrivacyMetricNames.DELETION_REQUEST_PENDING_OLDEST_AGE))
        .isGreaterThan(1209600.0d);
  }

  @Test
  void refresh_populatesTheUnfinishedDeletionGauges() {
    when(userRepository.countOrphanedMemberAccounts()).thenReturn(2L);
    when(userRepository.findOldestOrphanedMemberAbsenceStamp())
        .thenReturn(Instant.now().minus(9, ChronoUnit.DAYS));

    collector.refresh();

    assertThat(gauge(IdentityMetricNames.USERS_PENDING_DELETION)).isEqualTo(2.0d);
    assertThat(gauge(IdentityMetricNames.USERS_PENDING_DELETION_OLDEST_AGE))
        .isGreaterThan(604800.0d);
  }

  @Test
  void refresh_populatesTheErasureRegisterGauge() {
    assertThat(gauge(IdentityMetricNames.ERASURE_REGISTER_PENDING)).isEqualTo(0.0d);
    when(erasedAccountRepository.countWithAccountRow()).thenReturn(3L);

    collector.refresh();

    assertThat(gauge(IdentityMetricNames.ERASURE_REGISTER_PENDING)).isEqualTo(3.0d);
  }

  @Test
  void refresh_readsTheOrphanQueriesThatExcludeServiceAccounts() {
    collector.refresh();

    verify(userRepository).countOrphanedMemberAccounts();
    verify(userRepository).findOldestOrphanedMemberAbsenceStamp();
  }

  @Test
  void refresh_recordsSuccessfulRunThroughTaskMetrics() {
    collector.refresh();

    assertThat(execCount(MetricNames.OUTCOME_SUCCESS)).isEqualTo(1.0d);
    assertThat(lastSuccess()).isGreaterThan(0.0d);
  }

  @Test
  void refresh_recordsFailureAndDoesNotPropagate_whenAQueryThrows() {
    when(userRepository.countByApprovalStatus(ApprovalStatus.PENDING))
        .thenThrow(new RuntimeException("DB down"));

    collector.refresh();

    assertThat(execCount(MetricNames.OUTCOME_FAILURE)).isEqualTo(1.0d);
    assertThat(
            registry
                .find(MetricNames.SCHEDULED_JOB_LAST_SUCCESS)
                .tag(MetricNames.TAG_JOB, ScheduledJob.BUSINESS_METRICS.label())
                .gauge())
        .isNull();
  }

  private double gauge(String name) {
    return registry.get(name).gauge().value();
  }

  private double statusGauge(String name, String status) {
    return registry.get(name).tag(MetricNames.TAG_STATUS, status).gauge().value();
  }

  private double execCount(String outcome) {
    return registry
        .get(MetricNames.SCHEDULED_JOB_EXECUTIONS)
        .tag(MetricNames.TAG_JOB, ScheduledJob.BUSINESS_METRICS.label())
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .counter()
        .count();
  }

  private double lastSuccess() {
    return registry
        .get(MetricNames.SCHEDULED_JOB_LAST_SUCCESS)
        .tag(MetricNames.TAG_JOB, ScheduledJob.BUSINESS_METRICS.label())
        .gauge()
        .value();
  }

  @Test
  void theRegisteredMeterSetIsTheOneTheDashboardsAndAlertRulesRead() throws IOException {
    List<String> actual = new ArrayList<>();
    for (Meter meter : registry.getMeters()) {
      TreeMap<String, String> tags = new TreeMap<>();
      for (Tag tag : meter.getId().getTags()) {
        tags.put(tag.getKey(), tag.getValue());
      }
      actual.add(
          meter.getId().getType()
              + "|"
              + meter.getId().getName()
              + "|"
              + tags
              + "|"
              + meter.getId().getBaseUnit());
    }
    Collections.sort(actual);

    List<String> expected;
    try (var in = getClass().getResourceAsStream("/monitoring/business-gauges.txt")) {
      expected = List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R"));
    }

    assertThat(actual).isEqualTo(expected);
  }
}

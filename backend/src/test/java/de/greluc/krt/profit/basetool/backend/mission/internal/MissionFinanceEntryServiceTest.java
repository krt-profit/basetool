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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.mission.api.FinanceEntryAggregate;
import de.greluc.krt.profit.basetool.backend.mission.api.FinanceType;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceContribution;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceContributor;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntry;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionMapper;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Unit tests for {@link MissionFinanceEntryService}, covering every branch of {@link
 * MissionFinanceEntryService#calculateTotalSum} and the create, update and delete paths.
 */
@ExtendWith(MockitoExtension.class)
class MissionFinanceEntryServiceTest {

  @Mock private MissionFinanceEntryRepository financeEntryRepository;
  @Mock private MissionParticipantRepository participantRepository;
  @Mock private MissionRepository missionRepository;
  @Mock private MissionFinanceContributor financeContributor;
  @Mock private MissionMapper missionMapper;

  @Mock private AuditService auditService;

  @InjectMocks private MissionFinanceEntryService service;

  private static final UUID MISSION_ID = UUID.randomUUID();
  private static final UUID PARTICIPANT_ID = UUID.randomUUID();
  private static final UUID ENTRY_ID = UUID.randomUUID();

  @Test
  void getEntriesByMission_mapsRepositoryPage_throughMissionMapper() {
    MissionFinanceEntry entry = entry(FinanceType.INCOME, new BigDecimal("100"));
    MissionFinanceEntryDto dto =
        new MissionFinanceEntryDto(
            ENTRY_ID, MISSION_ID, null, null, FinanceType.INCOME, new BigDecimal("100"), 0L);
    Page<MissionFinanceEntry> page = new PageImpl<>(List.of(entry));

    when(financeEntryRepository.findAllByMissionId(MISSION_ID, PageRequest.of(0, 10)))
        .thenReturn(page);
    when(missionMapper.toDto(entry)).thenReturn(dto);

    Page<MissionFinanceEntryDto> result =
        service.getEntriesByMission(MISSION_ID, PageRequest.of(0, 10));

    assertEquals(1, result.getTotalElements());
    assertSame(dto, result.getContent().get(0));
  }

  @Nested
  class CalculateTotalSumTests {

    @Test
    void noEntriesAndNoContribution_returnsZero() {
      stubEmpty();

      assertEquals(BigDecimal.ZERO, service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void singleIncomeEntry_isAdded() {
      stubEntries(entry(FinanceType.INCOME, new BigDecimal("250.00")));
      stubNoContribution();

      assertEquals(new BigDecimal("250.00"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void singleExpenseEntry_isSubtracted() {
      stubEntries(entry(FinanceType.EXPENSE, new BigDecimal("100.00")));
      stubNoContribution();

      assertEquals(new BigDecimal("-100.00"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void mixedIncomeAndExpense_aggregateToNetResult() {
      stubEntries(
          entry(FinanceType.INCOME, new BigDecimal("500.00")),
          entry(FinanceType.EXPENSE, new BigDecimal("150.00")),
          entry(FinanceType.INCOME, new BigDecimal("75.00")));
      stubNoContribution();

      assertEquals(new BigDecimal("425.00"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void contributedProfit_isAddedToTotal() {
      stubEntries();
      stubContribution(new BigDecimal("750.0"), BigDecimal.ZERO, 0L);

      assertEquals(new BigDecimal("750.0"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void contributedLoss_isAddedAsNegative() {
      stubEntries();
      stubContribution(new BigDecimal("-250.0"), BigDecimal.ZERO, 0L);

      assertEquals(new BigDecimal("-250.0"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void zeroContributedProfit_keepsTheEntriesScale() {
      stubEntries(entry(FinanceType.INCOME, new BigDecimal("100.0000")));
      stubNoContribution();

      BigDecimal result = service.calculateTotalSum(MISSION_ID);
      assertEquals(new BigDecimal("100.0000"), result);
      assertEquals(4, result.scale());
    }

    @Test
    void contributedProfit_addsToTheEntriesNetResult() {
      stubEntries(entry(FinanceType.EXPENSE, new BigDecimal("100")));
      stubContribution(new BigDecimal("900.0"), BigDecimal.ZERO, 0L);

      assertEquals(new BigDecimal("800.0"), service.calculateTotalSum(MISSION_ID));
    }

    @Test
    void calculateTotals_exposesPerTypeSumsAndCounts() {
      stubEntries(
          entry(FinanceType.INCOME, new BigDecimal("500.00")),
          entry(FinanceType.INCOME, new BigDecimal("75.00")),
          entry(FinanceType.EXPENSE, new BigDecimal("150.00")));
      stubNoContribution();

      MissionFinanceTotalsDto totals = service.calculateTotals(MISSION_ID);

      assertEquals(new BigDecimal("425.00"), totals.total());
      assertEquals(new BigDecimal("575.00"), totals.incomeSum());
      assertEquals(2L, totals.incomeCount());
      assertEquals(new BigDecimal("150.00"), totals.expenseSum());
      assertEquals(1L, totals.expenseCount());
    }

    @Test
    void calculateTotals_foldsContributedExpensesIntoBucket_butProfitIntoTotal() {
      stubEntries(
          entry(FinanceType.INCOME, new BigDecimal("1000")),
          entry(FinanceType.EXPENSE, new BigDecimal("20")));
      stubContribution(new BigDecimal("150.0"), new BigDecimal("300.0"), 2L);

      MissionFinanceTotalsDto totals = service.calculateTotals(MISSION_ID);

      assertEquals(new BigDecimal("1130.0"), totals.total());
      assertEquals(new BigDecimal("1000"), totals.incomeSum());
      assertEquals(1L, totals.incomeCount());
      assertEquals(new BigDecimal("320.0"), totals.expenseSum());
      assertEquals(3L, totals.expenseCount());
    }

    @Test
    void calculateTotals_emptyMission_returnsZeros() {
      stubEmpty();

      MissionFinanceTotalsDto totals = service.calculateTotals(MISSION_ID);

      assertEquals(BigDecimal.ZERO, totals.total());
      assertEquals(BigDecimal.ZERO, totals.incomeSum());
      assertEquals(0L, totals.incomeCount());
      assertEquals(BigDecimal.ZERO, totals.expenseSum());
      assertEquals(0L, totals.expenseCount());
    }

    private void stubEmpty() {
      stubEntries();
      stubNoContribution();
    }

    private void stubEntries(MissionFinanceEntry... entries) {
      BigDecimal incomeSum = null;
      long incomeCount = 0L;
      BigDecimal expenseSum = null;
      long expenseCount = 0L;
      for (MissionFinanceEntry e : entries) {
        if (e.getType() == FinanceType.INCOME) {
          incomeSum = incomeSum == null ? e.getAmount() : incomeSum.add(e.getAmount());
          incomeCount++;
        } else if (e.getType() == FinanceType.EXPENSE) {
          expenseSum = expenseSum == null ? e.getAmount() : expenseSum.add(e.getAmount());
          expenseCount++;
        }
      }
      when(financeEntryRepository.aggregateFinanceByMission(MISSION_ID))
          .thenReturn(new FinanceEntryAggregate(incomeSum, incomeCount, expenseSum, expenseCount));
    }

    private void stubNoContribution() {
      when(financeContributor.contributionTo(MISSION_ID))
          .thenReturn(MissionFinanceContribution.NONE);
    }

    private void stubContribution(BigDecimal profit, BigDecimal expenseSum, long expenseCount) {
      when(financeContributor.contributionTo(MISSION_ID))
          .thenReturn(new MissionFinanceContribution(profit, expenseSum, expenseCount));
    }
  }

  @Nested
  class CreateEntryTests {

    private final MissionFinanceEntryCreateDto validDto =
        new MissionFinanceEntryCreateDto(
            MISSION_ID, PARTICIPANT_ID, "note", FinanceType.INCOME, new BigDecimal("123.45"));

    @Test
    void throwsNotFound_whenMissionDoesNotExist() {
      when(missionRepository.findById(MISSION_ID)).thenReturn(Optional.empty());

      assertThrows(NotFoundException.class, () -> service.createEntry(validDto));
      verify(financeEntryRepository, never()).save(any());
    }

    @Test
    void throwsNotFound_whenParticipantDoesNotExist() {
      when(missionRepository.findById(MISSION_ID)).thenReturn(Optional.of(mission(MISSION_ID)));
      when(participantRepository.findById(PARTICIPANT_ID)).thenReturn(Optional.empty());

      assertThrows(NotFoundException.class, () -> service.createEntry(validDto));
      verify(financeEntryRepository, never()).save(any());
    }

    @Test
    void throwsBadRequest_whenParticipantBelongsToDifferentMission() {
      Mission requestedMission = mission(MISSION_ID);
      Mission otherMission = mission(UUID.randomUUID());
      MissionParticipant alienParticipant = new MissionParticipant();
      alienParticipant.setId(PARTICIPANT_ID);
      alienParticipant.setMission(otherMission);

      when(missionRepository.findById(MISSION_ID)).thenReturn(Optional.of(requestedMission));
      when(participantRepository.findById(PARTICIPANT_ID))
          .thenReturn(Optional.of(alienParticipant));

      assertThrows(BadRequestException.class, () -> service.createEntry(validDto));
      verify(financeEntryRepository, never()).save(any());
    }

    @Test
    void happyPath_persistsAndMapsToDto() {
      Mission m = mission(MISSION_ID);
      MissionParticipant p = participant(PARTICIPANT_ID, m);
      when(missionRepository.findById(MISSION_ID)).thenReturn(Optional.of(m));
      when(participantRepository.findById(PARTICIPANT_ID)).thenReturn(Optional.of(p));
      when(financeEntryRepository.save(any(MissionFinanceEntry.class)))
          .thenAnswer(inv -> inv.getArgument(0));
      MissionFinanceEntryDto outDto =
          new MissionFinanceEntryDto(
              null, MISSION_ID, null, "note", FinanceType.INCOME, new BigDecimal("123.45"), 0L);
      when(missionMapper.toDto(any(MissionFinanceEntry.class))).thenReturn(outDto);

      MissionFinanceEntryDto result = service.createEntry(validDto);

      assertSame(outDto, result);
      ArgumentCaptor<MissionFinanceEntry> captor =
          ArgumentCaptor.forClass(MissionFinanceEntry.class);
      verify(financeEntryRepository, times(1)).save(captor.capture());
      MissionFinanceEntry saved = captor.getValue();
      assertSame(m, saved.getMission(), "the saved entry must reference the looked-up Mission");
      assertSame(p, saved.getParticipant());
      assertEquals("note", saved.getNote());
      assertEquals(FinanceType.INCOME, saved.getType());
      assertEquals(new BigDecimal("123.45"), saved.getAmount());
      verify(auditService, times(1))
          .record(
              eq(
                  de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType
                      .MISSION_FINANCE_ENTRY_CREATED),
              any(),
              any(),
              any(),
              any());
    }
  }

  @Nested
  class UpdateEntryTests {

    @Test
    void throwsNotFound_whenEntryDoesNotExist() {
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.empty());

      assertThrows(
          NotFoundException.class,
          () ->
              service.updateEntry(
                  MISSION_ID,
                  ENTRY_ID,
                  new MissionFinanceEntryUpdateDto(
                      "note", FinanceType.INCOME, new BigDecimal("1"), 0L)));
    }

    @Test
    void throwsBusinessConflict_whenVersionMismatch() {
      MissionFinanceEntry existing = entry(FinanceType.INCOME, new BigDecimal("100"));
      existing.setVersion(7L);
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.of(existing));

      MissionFinanceEntryUpdateDto staleDto =
          new MissionFinanceEntryUpdateDto("note", FinanceType.INCOME, new BigDecimal("1"), 3L);

      BusinessConflictException ex =
          assertThrows(
              BusinessConflictException.class,
              () -> service.updateEntry(MISSION_ID, ENTRY_ID, staleDto));
      assert ex.getMessage().contains("updated by someone else");
      verify(financeEntryRepository, never()).save(any());
    }

    @Test
    void happyPath_updatesAllFieldsAndReturnsDto() {
      MissionFinanceEntry existing = entry(FinanceType.INCOME, new BigDecimal("100"));
      existing.setNote("old-note");
      existing.setVersion(2L);
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.of(existing));
      when(financeEntryRepository.save(existing)).thenReturn(existing);
      MissionFinanceEntryDto outDto =
          new MissionFinanceEntryDto(
              ENTRY_ID,
              MISSION_ID,
              null,
              "new-note",
              FinanceType.EXPENSE,
              new BigDecimal("999.99"),
              3L);
      when(missionMapper.toDto(existing)).thenReturn(outDto);

      MissionFinanceEntryDto result =
          service.updateEntry(
              MISSION_ID,
              ENTRY_ID,
              new MissionFinanceEntryUpdateDto(
                  "new-note", FinanceType.EXPENSE, new BigDecimal("999.99"), 2L));

      assertSame(outDto, result);
      assertEquals(
          "new-note", existing.getNote(), "entity note must be updated in place before save");
      assertEquals(FinanceType.EXPENSE, existing.getType());
      assertEquals(new BigDecimal("999.99"), existing.getAmount());
    }
  }

  @Nested
  class DeleteEntryTests {

    @Test
    void throwsNotFound_whenEntryDoesNotExist() {
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.empty());

      assertThrows(NotFoundException.class, () -> service.deleteEntry(MISSION_ID, ENTRY_ID));
      verify(financeEntryRepository, never()).delete(any());
    }

    @Test
    void throwsNotFound_whenEntryBelongsToAnotherMission() {
      MissionFinanceEntry entry = entry(FinanceType.INCOME, new BigDecimal("1"));
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.of(entry));

      assertThrows(NotFoundException.class, () -> service.deleteEntry(UUID.randomUUID(), ENTRY_ID));
      verify(financeEntryRepository, never()).delete(any());
    }

    @Test
    void happyPath_deletesEntry() {
      MissionFinanceEntry entry = entry(FinanceType.INCOME, new BigDecimal("1"));
      when(financeEntryRepository.findById(ENTRY_ID)).thenReturn(Optional.of(entry));

      service.deleteEntry(MISSION_ID, ENTRY_ID);

      verify(financeEntryRepository, times(1)).delete(entry);
    }
  }

  private static MissionFinanceEntry entry(FinanceType type, BigDecimal amount) {
    MissionFinanceEntry e = new MissionFinanceEntry();
    e.setMission(mission(MISSION_ID));
    e.setType(type);
    e.setAmount(amount);
    return e;
  }

  private static Mission mission(UUID id) {
    Mission m = new Mission();
    m.setId(id);
    return m;
  }

  private static MissionParticipant participant(UUID id, Mission mission) {
    MissionParticipant p = new MissionParticipant();
    p.setId(id);
    p.setMission(mission);
    return p;
  }
}

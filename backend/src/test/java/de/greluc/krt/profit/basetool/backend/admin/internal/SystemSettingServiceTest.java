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

package de.greluc.krt.profit.basetool.backend.admin.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.admin.api.ModuleOwnedSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.VersionedSetting;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class SystemSettingServiceTest {

  private static final String FEE_RATE = "operation.transfer_fee_rate";

  @Mock private SystemSettingRepository systemSettingRepository;

  @Mock private SystemSettingMapper systemSettingMapper;

  @Mock private ObjectProvider<ModuleOwnedSettings> moduleOwned;

  @InjectMocks private SystemSettingService systemSettingService;

  private SystemSetting setting;
  private SystemSettingDto settingDto;

  @BeforeEach
  void setUp() {
    setting = new SystemSetting();
    setting.setId("test_key");
    setting.setValue("test_value");
    setting.setVersion(1L);

    settingDto = new SystemSettingDto("test_key", "test_value", 1L);
  }

  @Test
  void getSetting_ShouldReturnDto() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));
    when(systemSettingMapper.toDto(setting)).thenReturn(settingDto);

    SystemSettingDto result = systemSettingService.getSetting("test_key");

    assertNotNull(result);
    assertEquals("test_value", result.value());
  }

  @Test
  void getSetting_NotFound_ShouldThrowException() {
    when(systemSettingRepository.findById("unknown_key")).thenReturn(Optional.empty());

    assertThrows(NotFoundException.class, () -> systemSettingService.getSetting("unknown_key"));
  }

  @Test
  void updateSetting_refusesASettingItsModuleChangesItself() {
    when(moduleOwned.stream()).thenReturn(Stream.of(() -> Set.of("test_key")));

    assertThrows(
        BadRequestException.class,
        () ->
            systemSettingService.updateSetting(
                "test_key", new SystemSettingUpdateDto("new_value", 1L)));

    verify(systemSettingRepository, never()).saveAndFlush(any());
  }

  @Test
  void replaceSetting_storesUnderTheEchoedVersionOnly() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));
    when(systemSettingRepository.saveAndFlush(setting)).thenReturn(setting);

    assertEquals(
        new VersionedSetting("new_value", 1L),
        systemSettingService.replaceSetting("test_key", "new_value", 1L));
    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> systemSettingService.replaceSetting("test_key", "other", 0L));
  }

  @Test
  void updateSetting_ShouldUpdateValue() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));
    when(systemSettingRepository.saveAndFlush(any())).thenReturn(setting);
    when(systemSettingMapper.toDto(any()))
        .thenReturn(new SystemSettingDto("test_key", "new_value", 2L));

    SystemSettingUpdateDto updateDto = new SystemSettingUpdateDto("new_value", 1L);
    SystemSettingDto result = systemSettingService.updateSetting("test_key", updateDto);

    assertEquals("new_value", result.value());
    verify(systemSettingRepository).saveAndFlush(setting);
  }

  /**
   * Pins that {@code updateSetting} maps its response DTO from a {@code saveAndFlush}, not a plain
   * {@code save}: the admin-settings form writes the returned {@code @Version} straight back into
   * its hidden input in place (no reload), so a plain {@code save} would hand back the stale
   * pre-flush version and the next consecutive save of the same setting would 409.
   */
  @Test
  void updateSetting_flushesBeforeMappingSoVersionIsFresh() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));
    when(systemSettingRepository.saveAndFlush(setting)).thenReturn(setting);
    when(systemSettingMapper.toDto(setting))
        .thenReturn(new SystemSettingDto("test_key", "new_value", 2L));

    systemSettingService.updateSetting("test_key", new SystemSettingUpdateDto("new_value", 1L));

    verify(systemSettingRepository).saveAndFlush(setting);
    verify(systemSettingRepository, never()).save(setting);
  }

  @Test
  void updateSetting_OptimisticLocking_ShouldThrowException() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));

    SystemSettingUpdateDto updateDto = new SystemSettingUpdateDto("new_value", 2L);

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> systemSettingService.updateSetting("test_key", updateDto));
    verify(systemSettingRepository, never()).save(any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "0.005", "0.000001", "0.999999", " 0.00500000 "})
  void updateSetting_storesATransferFeeRateTheFormCanProduce(String rate) {
    setting.setId(FEE_RATE);
    when(systemSettingRepository.findById(FEE_RATE)).thenReturn(Optional.of(setting));
    when(systemSettingRepository.saveAndFlush(setting)).thenReturn(setting);

    systemSettingService.updateSetting(FEE_RATE, new SystemSettingUpdateDto(rate, 1L));

    assertEquals(rate, setting.getValue());
    verify(systemSettingRepository).saveAndFlush(setting);
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0.01", "1", "0.0000001", "1E-326", "0E-326", "half"})
  void updateSetting_refusesAnyOtherTransferFeeRate(String rate) {
    setting.setId(FEE_RATE);
    lenient().when(systemSettingRepository.findById(FEE_RATE)).thenReturn(Optional.of(setting));

    assertThrows(
        BadRequestException.class,
        () -> systemSettingService.updateSetting(FEE_RATE, new SystemSettingUpdateDto(rate, 1L)));

    assertEquals("test_value", setting.getValue());
    verify(systemSettingRepository, never()).saveAndFlush(any());
  }

  @Test
  void getSettingValue_returnsTheRawValueOrEmpty() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));
    when(systemSettingRepository.findById("unknown_key")).thenReturn(Optional.empty());

    assertEquals(Optional.of("test_value"), systemSettingService.getSettingValue("test_key"));
    assertEquals(Optional.empty(), systemSettingService.getSettingValue("unknown_key"));
  }

  @Test
  void putSettingValue_overwritesAnExistingRowWithoutAVersionCheck() {
    when(systemSettingRepository.findById("test_key")).thenReturn(Optional.of(setting));

    systemSettingService.putSettingValue("test_key", "true");

    assertEquals("true", setting.getValue());
    assertEquals(1L, setting.getVersion());
    verify(systemSettingRepository).save(setting);
  }

  @Test
  void putSettingValue_createsTheRowWhenTheKeyIsAbsent() {
    when(systemSettingRepository.findById("new_key")).thenReturn(Optional.empty());

    systemSettingService.putSettingValue("new_key", "true");

    verify(systemSettingRepository)
        .save(
            argThat((SystemSetting saved) ->
                "new_key".equals(saved.getId()) && "true".equals(saved.getValue())));
  }
}

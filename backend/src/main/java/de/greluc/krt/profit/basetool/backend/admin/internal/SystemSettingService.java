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

import de.greluc.krt.profit.basetool.backend.admin.api.ModuleOwnedSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.VersionedSetting;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Key/value store for runtime-configurable settings (job-order age thresholds, refinery rounding
 * mode, …). Each row carries an optimistic-lock version so two admins editing the same key
 * concurrently can't silently overwrite each other.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class SystemSettingService implements SystemSettings {

  private final SystemSettingRepository systemSettingRepository;
  private final SystemSettingMapper systemSettingMapper;
  private final ObjectProvider<ModuleOwnedSettings> moduleOwned;

  /**
   * Returns all settings as DTOs.
   *
   * @return all settings as DTOs
   */
  public List<SystemSettingDto> getAllSettings() {
    return systemSettingRepository.findAll().stream().map(systemSettingMapper::toDto).toList();
  }

  /**
   * Returns the setting DTO.
   *
   * @param key setting key (the table's PK)
   * @return the setting DTO
   * @throws NotFoundException when the key is not present
   */
  public SystemSettingDto getSetting(String key) {
    return Entities.require(
        systemSettingRepository.findById(key).map(systemSettingMapper::toDto),
        () -> "Setting not found: " + key);
  }

  /**
   * Convenience accessor for code paths that only need the raw string value (e.g. parsing the
   * refinery rounding mode in the order pricing).
   *
   * @param key setting key
   * @return the string value, or empty when the key is absent
   */
  @Override
  public @NotNull Optional<String> getSettingValue(@NotNull String key) {
    return systemSettingRepository.findById(key).map(SystemSetting::getValue);
  }

  /**
   * Stores a value under a key, creating the row when the key is absent; joins the caller's
   * transaction and skips the optimistic-lock check, for system-owned keys.
   *
   * @param key setting key
   * @param value the new value
   */
  @Override
  @Transactional
  public void putSettingValue(@NotNull String key, @NotNull String value) {
    SystemSetting setting =
        systemSettingRepository
            .findById(key)
            .orElseGet(() -> {
              SystemSetting created = new SystemSetting();
              created.setId(key);
              return created;
            });
    setting.setValue(value);
    systemSettingRepository.save(setting);
  }

  @Override
  public @NotNull Optional<VersionedSetting> findSetting(@NotNull String key) {
    return systemSettingRepository.findById(key).map(SystemSettingService::versioned);
  }

  @Override
  @Transactional
  public @NotNull VersionedSetting replaceSetting(
      @NotNull String key, @NotNull String value, long version) {
    return versioned(replace(key, value, version));
  }

  @NotNull
  private SystemSetting replace(@NotNull String key, @NotNull String value, long version) {
    SystemSetting setting =
        Entities.require(systemSettingRepository.findById(key), () -> "Setting not found: " + key);
    OptimisticLock.check(setting.getVersion(), version, SystemSetting.class, key);
    setting.setValue(value);
    return systemSettingRepository.saveAndFlush(setting);
  }

  @NotNull
  private static VersionedSetting versioned(@NotNull SystemSetting setting) {
    return new VersionedSetting(setting.getValue(), setting.getVersion());
  }

  /**
   * Updates the value of a setting. Optimistic-lock check is explicit (the DTO carries the expected
   * version), not Hibernate's automatic check — the setting is identified by key (not by id) and
   * the form post pre-loads the version separately.
   *
   * @param key setting key
   * @param dto new value + expected version
   * @return the persisted setting DTO
   * @throws NotFoundException when the key is absent
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the value is no
   *     storable transfer-fee rate under that key, or a module changes the key itself
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the supplied
   *     version no longer matches
   */
  @Transactional
  public SystemSettingDto updateSetting(String key, SystemSettingUpdateDto dto) {
    if (moduleOwned.stream().anyMatch(module -> module.keys().contains(key))) {
      throw new BadRequestException("error.admin.setting.moduleOwned");
    }
    if (TransferFeeRateSetting.KEY.equals(key)) {
      TransferFeeRateSetting.requireStorable(dto.value());
    }
    return systemSettingMapper.toDto(replace(key, dto.value(), dto.version()));
  }
}

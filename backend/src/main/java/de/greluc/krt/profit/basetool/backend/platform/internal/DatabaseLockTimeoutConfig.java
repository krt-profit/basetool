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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import com.zaxxer.hikari.HikariDataSource;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Bounds every lock wait of the serving backend's connections (REQ-DATA-009).
 *
 * <p>The query timeout reaches Hibernate's queries only; the session's {@code lock_timeout} also
 * bounds the INSERT, UPDATE and DELETE of a flush and the statements of a {@code JdbcTemplate}. A
 * transaction-local {@code lock_timeout} still overrides it until the transaction ends.
 */
@Configuration
public class DatabaseLockTimeoutConfig {

  /**
   * Registers a {@link BeanPostProcessor} that makes the serving pool set {@code lock_timeout} on
   * each connection it opens. Migrations connect outside this pool and wait without a bound.
   *
   * @param propertiesProvider lazy provider of the bound timeout, resolved only when the pool is
   *     initialized, so the binding post-processor has bound and validated it
   * @return the registered post-processor
   */
  @NotNull
  @Bean
  public static BeanPostProcessor lockTimeoutBeanPostProcessor(
      ObjectProvider<DatabaseLockProperties> propertiesProvider) {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessBeforeInitialization(Object bean, String beanName) {
        if (bean instanceof HikariDataSource pool) {
          pool.setConnectionInitSql(
              "SET lock_timeout = " + propertiesProvider.getObject().timeout().toMillis());
        }
        return bean;
      }
    };
  }
}

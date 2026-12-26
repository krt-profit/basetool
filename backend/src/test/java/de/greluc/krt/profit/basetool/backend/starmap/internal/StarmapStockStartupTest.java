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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.util.ClassUtils;

/**
 * The stock service starts without a database: it is built from the transactional proxies of the
 * real sources while every transaction is refused, as in the image's AOT training run (ADR-0209).
 */
class StarmapStockStartupTest {

  private static final String BACKEND = "de.greluc.krt.profit.basetool.backend";

  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext();

  @BeforeEach
  void refuseTransactions() {
    when(transactions.getTransaction(any()))
        .thenThrow(new CannotCreateTransactionException("no database"));
    context.registerBean(PlatformTransactionManager.class, () -> transactions);
    context.register(Transactions.class, StarmapStockService.class, StarmapPlaces.class);
    registerMock(MapPlaceReader.class);
    ClassPathScanningCandidateComponentProvider scan =
        new ClassPathScanningCandidateComponentProvider(false);
    scan.addIncludeFilter(new AssignableTypeFilter(MapStockSource.class));
    scan.findCandidateComponents(BACKEND).forEach(this::registerSource);
  }

  @AfterEach
  void close() {
    context.close();
  }

  @Test
  @DisplayName("building the stock service opens no transaction, reading a source does")
  void theServiceStartsWithoutTransaction() {
    context.refresh();

    assertThat(context.getBean(StarmapStockService.class)).isNotNull();
    verifyNoInteractions(transactions);
    Collection<MapStockSource> sources = context.getBeansOfType(MapStockSource.class).values();
    assertThat(sources)
        .allMatch(AopUtils::isAopProxy)
        .extracting(MapStockSource::section)
        .containsExactlyInAnyOrder(MapStockSection.values());
    for (MapStockSource source : sources) {
      assertThatExceptionOfType(CannotCreateTransactionException.class)
          .isThrownBy(() -> source.read(UUID.randomUUID(), PageRequest.ofSize(1)));
      assertThatExceptionOfType(CannotCreateTransactionException.class).isThrownBy(source::places);
    }
    verify(transactions, times(2 * sources.size())).getTransaction(any());
  }

  /** Registers a source and a mock for each collaborator its constructor takes. */
  private void registerSource(@NotNull BeanDefinition source) {
    Class<?> type =
        ClassUtils.resolveClassName(
            String.valueOf(source.getBeanClassName()), getClass().getClassLoader());
    context.register(type);
    for (Class<?> collaborator : type.getDeclaredConstructors()[0].getParameterTypes()) {
      registerMock(collaborator);
    }
  }

  private <T> void registerMock(@NotNull Class<T> type) {
    if (!context.containsBeanDefinition(type.getName())) {
      context.registerBean(type.getName(), type, () -> mock(type));
    }
  }

  /** Proxies transactional beans by class, as the application does. */
  @Configuration(proxyBeanMethods = false)
  @EnableTransactionManagement(proxyTargetClass = true)
  static class Transactions {}
}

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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.mockito.stubbing.Answer;
import org.springframework.beans.BeanUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Lets something happen between the plan of a flown route and the write that stores it. */
public final class WhilePlanned {

  private WhilePlanned() {}

  /**
   * Builds a service that stores flown routes, with every other collaborator from the application.
   *
   * @param context the application under test
   * @param service the service
   * @param meanwhile what happens once the plan is made, outside every transaction
   * @return the service
   */
  @NotNull
  public static <T> T service(
      @NotNull ApplicationContext context, @NotNull Class<T> service, @NotNull Runnable meanwhile) {
    SourceRoutes real = context.getBean(SourceRoutes.class);
    SourceRoutes sources = mock(SourceRoutes.class, delegatesTo(real));
    doAnswer(planned(call -> real.contentOf(call.getArgument(0), call.getArgument(1)), meanwhile))
        .when(sources)
        .contentOf(any(), any());
    doAnswer(
            planned(
                call -> real.flownContentOf(call.getArgument(0), call.getArgument(1)), meanwhile))
        .when(sources)
        .flownContentOf(any(), any());
    Constructor<T> constructor = BeanUtils.getResolvableConstructor(service);
    return BeanUtils.instantiateClass(
        constructor,
        Arrays.stream(constructor.getParameterTypes())
            .map(type -> type == SourceRoutes.class ? sources : context.getBean(type))
            .toArray());
  }

  @NotNull
  private static Answer<Object> planned(@NotNull Answer<Object> plan, @NotNull Runnable meanwhile) {
    return call -> {
      assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
      Object content = plan.answer(call);
      meanwhile.run();
      return content;
    };
  }
}

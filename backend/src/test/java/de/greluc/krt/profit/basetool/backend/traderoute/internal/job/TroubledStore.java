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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

/** A shared store that is unreachable for the commands a test names, and notes every command. */
final class TroubledStore {

  /** What happens to a command. */
  enum Trouble {
    /** It never arrives. */
    LOST,
    /** It is carried out, but the answer does not arrive. */
    UNANSWERED
  }

  final List<String> refused = new CopyOnWriteArrayList<>();
  final List<String> asked = new CopyOnWriteArrayList<>();
  private final SharedStore real;
  private volatile Trouble trouble = Trouble.LOST;
  private volatile BiPredicate<String, String> hit = (_, _) -> false;
  private final AtomicReference<Interruption> next = new AtomicReference<>();

  TroubledStore(SharedStore real) {
    this.real = real;
  }

  /** Lets commands fail from now on, told by the name of the command and its key. */
  void fail(Trouble how, BiPredicate<String, String> which) {
    trouble = how;
    hit = which;
  }

  void recover() {
    hit = (_, _) -> false;
  }

  /** Runs something once, right before the next command of that name on that key. */
  void justBefore(String command, String key, Runnable step) {
    next.set(new Interruption(command + " " + key, step));
  }

  SharedStore store() {
    return (SharedStore)
        Proxy.newProxyInstance(
            SharedStore.class.getClassLoader(), new Class<?>[] {SharedStore.class}, this::answer);
  }

  private Object answer(Object proxy, Method command, Object[] arguments) throws Throwable {
    String key = (String) arguments[0];
    String name = command.getName() + " " + key;
    asked.add(name);
    Interruption due = next.get();
    if (due != null && due.name().equals(name) && next.compareAndSet(due, null)) {
      due.step().run();
    }
    boolean fails = hit.test(command.getName(), key);
    if (fails && trouble == Trouble.LOST) {
      throw refusal(name);
    }
    Object answer = carriedOut(command, arguments);
    if (fails) {
      throw refusal(name);
    }
    return answer;
  }

  private Object carriedOut(Method command, Object[] arguments) throws Throwable {
    try {
      return command.invoke(real, arguments);
    } catch (InvocationTargetException e) {
      throw e.getCause();
    }
  }

  private RouteJobsUnavailableException refusal(String name) {
    refused.add(name);
    return new RouteJobsUnavailableException(new IllegalStateException(name));
  }

  /**
   * What happens right before a command.
   *
   * @param name the command with its key
   * @param step what is run
   */
  private record Interruption(String name, Runnable step) {}
}

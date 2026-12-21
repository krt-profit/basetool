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

package de.greluc.krt.profit.basetool.ingest.edge;

import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogMetrics;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The access log and the metrics of the public catalogue (REQ-CATX-017, REQ-OBS-027): one line per
 * request with the route kind, the domain, the status, the outcome and the network's day pseudonym,
 * never the address, the path's version or the query. It is the outermost filter of the public
 * chain, so it sees the answers of the switch and the limits too.
 */
@Slf4j
@RequiredArgsConstructor
public class PublicCatalogAccessLogFilter extends OncePerRequestFilter {

  /** The pseudonym logged while the route has no key, which only a switched-off route lacks. */
  static final String NO_PSEUDONYM = "-";

  /** Computes the network's day pseudonym. */
  private final PublicCatalogPseudonyms pseudonyms;

  /** Counts the request. */
  private final PublicCatalogMetrics metrics;

  /** The time source of the pseudonym's day. */
  private final Clock clock;

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    long start = System.nanoTime();
    CountingResponse counting = new CountingResponse(response);
    try {
      filterChain.doFilter(request, counting);
    } finally {
      String path = request.getRequestURI().substring(request.getContextPath().length());
      int status = counting.getStatus();
      PublicCatalogOutcome outcome = PublicCatalogOutcome.of(request, status);
      boolean entry = PublicCatalogRoutes.isEntry(path);
      metrics.record(path, outcome, entry, counting.bytes());
      if (log.isInfoEnabled()) {
        log.info(
            "Public catalogue {} {} -> {} {} p={} in {} ms",
            kind(entry, path),
            PublicCatalogRoutes.domainOf(path),
            status,
            outcome.label(),
            pseudonym(request),
            (System.nanoTime() - start) / 1_000_000L);
      }
    }
  }

  /**
   * Names the kind of route a path is.
   *
   * @param entry whether the path is an entry point
   * @param path the path
   * @return {@code entry}, {@code page} or {@code other}
   */
  private static @NotNull String kind(boolean entry, @NotNull String path) {
    if (entry) {
      return "entry";
    }
    return path.contains("/v/") ? "page" : "other";
  }

  /**
   * Returns the network's pseudonym for today.
   *
   * @param request the request
   * @return the pseudonym, or {@link #NO_PSEUDONYM} without a key
   */
  private @NotNull String pseudonym(@NotNull HttpServletRequest request) {
    if (!pseudonyms.isKeyed()) {
      return NO_PSEUDONYM;
    }
    LocalDate day = LocalDate.now(clock.withZone(ZoneOffset.UTC));
    return pseudonyms.of(day, ClientNetworks.of(request.getRemoteAddr()));
  }

  /** A response that counts the body bytes written through its output stream. */
  private static final class CountingResponse extends HttpServletResponseWrapper {

    private long written;
    private ServletOutputStream stream;

    /**
     * Wraps a response.
     *
     * @param response the response
     */
    CountingResponse(@NotNull HttpServletResponse response) {
      super(response);
    }

    /**
     * Returns the body bytes written so far.
     *
     * @return the count
     */
    long bytes() {
      return written;
    }

    @Override
    public @NotNull ServletOutputStream getOutputStream() throws IOException {
      if (stream == null) {
        ServletOutputStream delegate = super.getOutputStream();
        stream =
            new ServletOutputStream() {
              @Override
              public boolean isReady() {
                return delegate.isReady();
              }

              @Override
              public void setWriteListener(WriteListener listener) {
                delegate.setWriteListener(listener);
              }

              @Override
              public void write(int b) throws IOException {
                delegate.write(b);
                written++;
              }

              @Override
              public void write(byte[] b, int off, int len) throws IOException {
                delegate.write(b, off, len);
                written += len;
              }

              @Override
              public void flush() throws IOException {
                delegate.flush();
              }

              @Override
              public void close() throws IOException {
                delegate.close();
              }
            };
      }
      return stream;
    }
  }
}

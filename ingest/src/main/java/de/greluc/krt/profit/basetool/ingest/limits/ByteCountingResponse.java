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

package de.greluc.krt.profit.basetool.ingest.limits;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A response that counts the body bytes written through it, as they leave the application and
 * before any compression of the connector or the edge. Nothing is buffered; a reset of the buffer
 * starts the count again.
 */
final class ByteCountingResponse extends HttpServletResponseWrapper {

  private @Nullable CountingStream stream;
  private @Nullable PrintWriter writer;
  private long bytes;

  /**
   * Wraps a response.
   *
   * @param response the response to count
   */
  ByteCountingResponse(@NotNull HttpServletResponse response) {
    super(response);
  }

  /**
   * Returns the body bytes written so far.
   *
   * @return the count, after flushing a writer the application used
   */
  long bytes() {
    if (writer != null) {
      writer.flush();
    }
    return bytes;
  }

  @Override
  public @NotNull ServletOutputStream getOutputStream() throws IOException {
    if (stream == null) {
      stream = new CountingStream(super.getOutputStream());
    }
    return stream;
  }

  @Override
  public @NotNull PrintWriter getWriter() throws IOException {
    if (writer == null) {
      writer =
          new PrintWriter(
              new OutputStreamWriter(getOutputStream(), Charset.forName(getCharacterEncoding())));
    }
    return writer;
  }

  @Override
  public void flushBuffer() throws IOException {
    if (writer != null) {
      writer.flush();
    }
    super.flushBuffer();
  }

  @Override
  public void resetBuffer() {
    super.resetBuffer();
    bytes = 0;
  }

  @Override
  public void reset() {
    super.reset();
    bytes = 0;
  }

  /** The output stream that counts what passes through it. */
  private final class CountingStream extends ServletOutputStream {

    private final ServletOutputStream delegate;

    /**
     * Wraps a stream.
     *
     * @param delegate the response's own stream
     */
    private CountingStream(@NotNull ServletOutputStream delegate) {
      this.delegate = delegate;
    }

    @Override
    public void write(int b) throws IOException {
      delegate.write(b);
      bytes++;
    }

    @Override
    public void write(byte @NotNull [] b, int off, int len) throws IOException {
      delegate.write(b, off, len);
      bytes += len;
    }

    @Override
    public void flush() throws IOException {
      delegate.flush();
    }

    @Override
    public void close() throws IOException {
      delegate.close();
    }

    @Override
    public boolean isReady() {
      return delegate.isReady();
    }

    @Override
    public void setWriteListener(@NotNull WriteListener listener) {
      delegate.setWriteListener(listener);
    }
  }
}

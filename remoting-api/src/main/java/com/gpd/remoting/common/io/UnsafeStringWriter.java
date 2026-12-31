package com.gpd.remoting.common.io;

import java.io.IOException;
import java.io.Writer;

/**
 * Thread unsafed StringWriter.
 * 
 */

public class UnsafeStringWriter extends Writer {
  // The buffer is mutated without synchronization, so callers must confine the writer to
  // one thread or coordinate access themselves.
  private StringBuilder mBuffer;

  public UnsafeStringWriter() {
    lock = mBuffer = new StringBuilder();
  }

  /**
   * Accepts the size argument used by writer callers and rejects negative sizes.
   * The backing builder uses its default capacity.
   * @param size requested capacity
   */
  public UnsafeStringWriter(int size) {
    if (size < 0) throw new IllegalArgumentException("Negative buffer size");

    lock = mBuffer = new StringBuilder();
  }

  /**
   * Appends the low 16 bits as a single Java character, following the Writer contract.
   */
  @Override
  public void write(int c) {
    mBuffer.append((char) c);
  }

  @Override
  public void write(char[] cs) throws IOException {
    mBuffer.append(cs, 0, cs.length);
  }

  @Override
  public void write(char[] cs, int off, int len) throws IOException {
    // Validate the requested slice, including overflow of offset plus length, before
    // mutating the buffer.
    if ((off < 0) || (off > cs.length) || (len < 0) || ((off + len) > cs.length)
        || ((off + len) < 0)) throw new IndexOutOfBoundsException();

    if (len > 0) mBuffer.append(cs, off, len);
  }

  @Override
  public void write(String str) {
    mBuffer.append(str);
  }

  /**
   * Appends a range measured in Java character positions.
   * @param len number of characters to copy from the supplied offset
   */
  @Override
  public void write(String str, int off, int len) {
    mBuffer.append(str.substring(off, off + len));
  }

  /**
   * Appends the sequence or the literal text "null" and returns this writer for chaining.
   */
  @Override
  public Writer append(CharSequence csq) {
    if (csq == null)
      write("null");
    else
      write(csq.toString());
    return this;
  }

  /**
   * Appends a sequence slice using an exclusive end index.
   * For a null sequence the indices apply to the literal text "null".
   */
  @Override
  public Writer append(CharSequence csq, int start, int end) {
    CharSequence cs = (csq == null ? "null" : csq);
    write(cs.subSequence(start, end).toString());
    return this;
  }

  @Override
  public Writer append(char c) {
    mBuffer.append(c);
    return this;
  }

  /**
   * Releases no resources because the buffer lives in memory. The accumulated text remains
   * available after close.
   */
  @Override
  public void close() {}

  /**
   * Has no effect because writes are visible in the in-memory buffer immediately.
   */
  @Override
  public void flush() {}

  /**
   * Returns a string snapshot of the accumulated characters, independent of later writes.
   */
  @Override
  public String toString() {
    return mBuffer.toString();
  }
}

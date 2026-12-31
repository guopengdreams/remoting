package com.gpd.remoting.common.io;

import java.io.IOException;
import java.io.Reader;

/**
 * Thread unsafed StringReader.
 * 
 */
public class UnsafeStringReader extends Reader {
  // The backing string also serves as the open flag. Clearing it on close releases the
  // data and makes later I/O fail through ensureOpen.
  private String mString;

  private int mPosition;

  // Exclusive end of the original input, cached so cursor bounds stay fixed.
  private final int mLimit;

  private int mMark;

  /**
   * Creates a reader with both cursor and mark at the beginning of the string.
   * @param str non-null input owned by the caller and shared as immutable data
   */
  public UnsafeStringReader(String str) {
    mString = str;
    mLimit = str.length();
    mPosition = mMark = 0;
  }

  @Override
  public int read() throws IOException {
    ensureOpen();
    if (mPosition >= mLimit) return -1;

    return mString.charAt(mPosition++);
  }

  @Override
  public int read(char[] cs, int off, int len) throws IOException {
    ensureOpen();
    // Reject invalid slices and integer overflow before checking for EOF, so bounds errors
    // are reported independently of the cursor.
    if ((off < 0) || (off > cs.length) || (len < 0) || ((off + len) > cs.length)
        || ((off + len) < 0)) throw new IndexOutOfBoundsException();

    // A valid zero-length read returns zero even when the cursor is at EOF.
    if (len == 0) return 0;

    if (mPosition >= mLimit) return -1;

    // Copy only the remainder of the input if the destination asks for more characters
    // than are available.
    int n = Math.min(mLimit - mPosition, len);
    mString.getChars(mPosition, mPosition + n, cs, off);
    mPosition += n;
    return n;
  }

  /**
   * Moves the cursor within the input bounds. A negative count moves backwards while the
   * reader is short of EOF.
   * @return the signed distance actually moved
   */
  @Override
  public long skip(long ns) throws IOException {
    ensureOpen();
    if (mPosition >= mLimit) return 0;

    long n = Math.min(mLimit - mPosition, ns);
    n = Math.max(-mPosition, n);
    mPosition += n;
    return n;
  }

  /**
   * An open in-memory reader can answer a read immediately, including at EOF.
   */
  @Override
  public boolean ready() throws IOException {
    ensureOpen();
    return true;
  }

  @Override
  public boolean markSupported() {
    return true;
  }

  /**
   * Saves the current cursor without discarding the mark after subsequent reads.
   * The read-ahead argument is checked for validity but does not limit reset on this
   * string-backed reader.
   */
  @Override
  public void mark(int readAheadLimit) throws IOException {
    if (readAheadLimit < 0) throw new IllegalArgumentException("Read-ahead limit < 0");

    ensureOpen();
    mMark = mPosition;
  }

  /**
   * Restores the saved cursor, which defaults to the beginning before any explicit mark.
   */
  @Override
  public void reset() throws IOException {
    ensureOpen();
    mPosition = mMark;
  }

  @Override
  public void close() throws IOException {
    mString = null;
  }

  private void ensureOpen() throws IOException {
    if (mString == null) throw new IOException("Stream closed");
  }
}

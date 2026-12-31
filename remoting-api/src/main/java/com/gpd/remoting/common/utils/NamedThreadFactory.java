package com.gpd.remoting.common.utils;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public class NamedThreadFactory implements ThreadFactory {
  // Default prefixes are unique across factories. The separate per-factory sequence
  // distinguishes workers within one pool.
  private static final AtomicInteger POOL_SEQ = new AtomicInteger(1);
  private final AtomicInteger mThreadNum = new AtomicInteger(1);
  private final String mPrefix;
  private final boolean mDaemo;
  private final ThreadGroup mGroup;

  public NamedThreadFactory() {
    this("pool-" + POOL_SEQ.getAndIncrement(), false);
  }

  public NamedThreadFactory(String prefix) {
    this(prefix, false);
  }

  /**
   * Captures the thread group at factory creation so workers from different submitters use
   * one group.
   * @param prefix pool name to include in each worker's name
   * @param daemo whether created workers allow the JVM to exit
   */
  public NamedThreadFactory(String prefix, boolean daemo) {
    mPrefix = prefix + "-thread-";
    mDaemo = daemo;
    SecurityManager s = System.getSecurityManager();
    mGroup = (s == null) ? Thread.currentThread().getThreadGroup() : s.getThreadGroup();
  }

  /**
   * Creates an unstarted thread with its pool prefix, sequence number and configured
   * daemon status.
   */
  @Override
  public Thread newThread(Runnable runnable) {
    String name = mPrefix + mThreadNum.getAndIncrement();
    Thread ret = new Thread(mGroup, runnable, name, 0);
    ret.setDaemon(mDaemo);
    return ret;
  }

  public ThreadGroup getThreadGroup() {
    return mGroup;
  }

}

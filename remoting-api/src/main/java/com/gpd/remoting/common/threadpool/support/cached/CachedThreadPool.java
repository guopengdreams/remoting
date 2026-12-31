package com.gpd.remoting.common.threadpool.support.cached;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.common.threadpool.ThreadPool;
import com.gpd.remoting.common.threadpool.support.AbortPolicyWithReport;
import com.gpd.remoting.common.utils.NamedThreadFactory;

/**
 * 此线程池可伸缩，线程空闲一分钟后回收，新请求重新创建线程，来源于：<code>Executors.newCachedThreadPool()</code>
 * 
 * @see java.util.concurrent.Executors#newCachedThreadPool()
 */
public class CachedThreadPool implements ThreadPool {

  /**
   * Creates a dispatch executor using the endpoint's thread and queue settings.
   * Non-core workers can expire after the configured idle interval.
   * Workers are daemon threads, and rejected work is logged and propagated to the caller.
   */
  @Override
  public Executor getExecutor(URL url) {
    String name = url.getParameter(Constants.THREAD_NAME_KEY, Constants.DEFAULT_THREAD_NAME);
    int cores = url.getParameter(Constants.CORE_THREADS_KEY, Constants.DEFAULT_CORE_THREADS);
    int threads = url.getParameter(Constants.THREADS_KEY, Integer.MAX_VALUE);
    int queues = url.getParameter(Constants.QUEUES_KEY, Constants.DEFAULT_QUEUES);
    int alive = url.getParameter(Constants.ALIVE_KEY, Constants.DEFAULT_ALIVE);
    // Zero capacity hands work directly to a worker. A negative size selects an unbounded
    // queue and a positive size sets the queue capacity.
    return new ThreadPoolExecutor(cores, threads, alive, TimeUnit.MILLISECONDS, queues == 0
        ? new SynchronousQueue<Runnable>()
        : (queues < 0 ? new LinkedBlockingQueue<Runnable>() : new LinkedBlockingQueue<Runnable>(
            queues)), new NamedThreadFactory(name, true), new AbortPolicyWithReport(name, url));
  }

}

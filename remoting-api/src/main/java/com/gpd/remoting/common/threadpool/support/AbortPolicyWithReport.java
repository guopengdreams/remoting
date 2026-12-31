package com.gpd.remoting.common.threadpool.support;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.common.URL;

/**
 * Abort Policy. Log warn info when abort.
 * 
 */
public class AbortPolicyWithReport extends ThreadPoolExecutor.AbortPolicy {

  protected static final Logger logger = LoggerFactory.getLogger(AbortPolicyWithReport.class);

  private final String threadName;

  private final URL url;

  /**
   * Associates rejection diagnostics with the executor name and endpoint.
   * @param threadName configured name prefix shared by the executor's workers
   * @param url endpoint whose dispatch pool uses this policy
   */
  public AbortPolicyWithReport(String threadName, URL url) {
    this.threadName = threadName;
    this.url = url;
  }

  /**
   * Logs the pool snapshot and rejects the task using the same diagnostic text.
   * @param r task the executor could not accept
   * @param e executor reporting saturation or shutdown
   */
  @Override
  public void rejectedExecution(Runnable r, ThreadPoolExecutor e) {
    // Include both load and lifecycle counters so a caller can distinguish overload from
    // rejection during shutdown.
    String msg =
        String
            .format(
                "Thread pool is EXHAUSTED!"
                    + " Thread Name: %s, Pool Size: %d (active: %d, core: %d, max: %d, largest: %d), Task: %d (completed: %d),"
                    + " Executor status:(isShutdown:%s, isTerminated:%s, isTerminating:%s), in %s://%s:%d!",
                threadName, e.getPoolSize(), e.getActiveCount(), e.getCorePoolSize(),
                e.getMaximumPoolSize(), e.getLargestPoolSize(), e.getTaskCount(),
                e.getCompletedTaskCount(), e.isShutdown(), e.isTerminated(), e.isTerminating(),
                url.getProtocol(), url.getIp(), url.getPort());
    logger.warn(msg);
    throw new RejectedExecutionException(msg);
  }

}

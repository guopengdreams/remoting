package com.gpd.remoting.common.utils;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;

public class ExecutorUtil {
  private static final Logger logger = LoggerFactory.getLogger(ExecutorUtil.class);
  // The fallback uses one daemon worker and a bounded queue so retrying shutdown does not
  // create a thread per executor.
  private static final ThreadPoolExecutor shutdownExecutor = new ThreadPoolExecutor(0, 1, 0L,
      TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>(100), new NamedThreadFactory(
          "Close-ExecutorService-Timer", true));

  /**
   * Checks whether an executor service has entered shutdown.
   * A plain Executor exposes no lifecycle query and returns false here.
   * @return true after shutdown begins, even before all workers have terminated
   */
  public static boolean isShutdown(Executor executor) {
    if (executor instanceof ExecutorService) {
      if (((ExecutorService) executor).isShutdown()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Gives running and queued tasks time to finish before requesting interruption.
   * Already shut down executors and plain Executor implementations return immediately.
   * @param executor executor to stop if it supports lifecycle operations
   * @param timeout maximum wait for graceful termination, in milliseconds
   */
  public static void gracefulShutdown(Executor executor, int timeout) {
    if (!(executor instanceof ExecutorService) || isShutdown(executor)) {
      return;
    }
    final ExecutorService es = (ExecutorService) executor;
    try {
      es.shutdown(); // Disable new tasks from being submitted
    } catch (SecurityException ex2) {
      return;
    } catch (NullPointerException ex2) {
      return;
    }
    try {
      // The graceful wait has expired, so discard queued work and request interruption of
      // running tasks.
      if (!es.awaitTermination(timeout, TimeUnit.MILLISECONDS)) {
        es.shutdownNow();
      }
    // Escalate shutdown when this wait is interrupted and preserve the caller's interrupt
    // status.
    } catch (InterruptedException ex) {
      es.shutdownNow();
      Thread.currentThread().interrupt();
    }
    if (!isShutdown(es)) {
      newThreadToCloseExecutor(es);
    }
  }

  /**
   * Requests immediate shutdown and then waits within the caller's time budget.
   * @param executor executor to stop if it supports lifecycle operations
   * @param timeout maximum wait for termination, in milliseconds
   */
  public static void shutdownNow(Executor executor, final int timeout) {
    if (!(executor instanceof ExecutorService) || isShutdown(executor)) {
      return;
    }
    final ExecutorService es = (ExecutorService) executor;
    try {
      es.shutdownNow();
    } catch (SecurityException ex2) {
      return;
    } catch (NullPointerException ex2) {
      return;
    }
    try {
      es.awaitTermination(timeout, TimeUnit.MILLISECONDS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
    if (!isShutdown(es)) {
      newThreadToCloseExecutor(es);
    }
  }

  // Schedules bounded retries only if the service still reports that shutdown has not
  // started.
  private static void newThreadToCloseExecutor(final ExecutorService es) {
    if (!isShutdown(es)) {
      shutdownExecutor.execute(new Runnable() {
        @Override
        public void run() {
          try {
            // Give each stop request a brief window to terminate the service before
            // retrying, and cap the number of attempts.
            for (int i = 0; i < 1000; i++) {
              es.shutdownNow();
              if (es.awaitTermination(10, TimeUnit.MILLISECONDS)) {
                break;
              }
            }
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
          } catch (Throwable e) {
            logger.warn(e.getMessage(), e);
          }
        }
      });
    }
  }

  /**
   * append thread name with url address
   * 
   * @return new url with updated thread name
   */
  public static URL setThreadName(URL url, String defaultName) {
    // Use any configured prefix first, then append the endpoint address to distinguish
    // workers serving different endpoints.
    String name = url.getParameter(Constants.THREAD_NAME_KEY, defaultName);
    name = new StringBuilder(32).append(name).append("-").append(url.getAddress()).toString();
    url = url.addParameter(Constants.THREAD_NAME_KEY, name);
    return url;
  }
}

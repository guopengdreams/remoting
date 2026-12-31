package com.gpd.remoting.transport.netty4;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import junit.framework.TestCase;

import org.junit.Test;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;

/**
 * PerformanceClientTest
 * 
 */
public class PerformanceClientTest extends TestCase {

    /**
     * Runs the client side of the manual performance harness against a separately running
     * PerformanceServerTest.
     * Workload parameters come from JVM properties and the result is reported to standard
     * output.
     * A run count at or below zero selects an effectively unbounded workload.
     * Each worker sends the same generated payload and verifies that the server echoes it.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testClient() throws Throwable {
        final String transporter = PerformanceUtils.getProperty("transporter", "netty4");
        final String serialization = PerformanceUtils.getProperty("serialization", "java");
        // The general timeout option is included in the endpoint before connections are
        // established.
        final int timeout =
                PerformanceUtils.getIntProperty(Constants.TIMEOUT_KEY, Constants.DEFAULT_TIMEOUT);
        final int length = PerformanceUtils.getIntProperty("length", 1024);
        final int connections = PerformanceUtils.getIntProperty("connections", 1);
        final int concurrent = PerformanceUtils.getIntProperty("concurrent", 10);
        int r = PerformanceUtils.getIntProperty("runs", 1);
        // Use the positive per-worker run limit as supplied. A nonpositive setting
        // substitutes the largest int.
        final int runs = r > 0 ? r : Integer.MAX_VALUE;
        // Worker failure policy is configurable: continue, return from the loop, exit the
        // JVM, or pause before retrying subsequent iterations.
        final String onerror = PerformanceUtils.getProperty("onerror", "continue");

        // Use the fixed address shared with the server harness. A separate benchmark
        // server must be reachable there before starting the client.
        URL url =
                URL.valueOf("netty4://192.168.2.234").setPort(9911)
                        .addParameter("timeout", timeout);
        PeformanceTestHandler peformanceTestHandler = new PeformanceTestHandler();
        // 创建客户端
        // Create the pool of connections before timing starts. Each worker reuses these
        // connections instead of paying setup costs for each request.
        final NettyClient[] nettyClients = new NettyClient[connections];
        for (int i = 0; i < connections; i++) {
            nettyClients[i] = new NettyClient(url, peformanceTestHandler);
        }

        // Request server environment and scenario details outside the timed workload so
        // the final report can include both sides of the run.
        List<String> serverEnvironment =
                (List<String>) nettyClients[0].request("environment").get();
        List<String> serverScene = (List<String>) nettyClients[0].request("scene").get();

        // 制造数据
        // Use a deterministic payload so workers can detect an incorrect response by
        // direct comparison.
        StringBuilder buf = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            buf.append("A");
        }
        final String data = buf.toString();

        // 计数器
        // Keep attempts, failures, successful response duration, and total worker duration
        // in separate shared counters.
        final AtomicLong count = new AtomicLong();
        final AtomicLong error = new AtomicLong();
        final AtomicLong time = new AtomicLong();
        final AtomicLong all = new AtomicLong();

        // 并发调用
        // The main test waits on one completion signal from each worker before closing
        // sockets or computing totals.
        final CountDownLatch latch = new CountDownLatch(concurrent);
        for (int i = 0; i < concurrent; i++) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        // Each worker keeps its own index and cycles through the same
                        // shared connections in round-robin order.
                        AtomicInteger index = new AtomicInteger();
                        // Measure each worker's entire loop separately from per-request
                        // response waits to estimate time spent outside successful
                        // exchanges.
                        long init = System.currentTimeMillis();
                        for (int i = 0; i < runs; i++) {
                            try {
                                // Count every attempted request, including any later
                                // rejected for a bad result or an exception.
                                count.incrementAndGet();
                                NettyClient client =
                                        nettyClients[index.getAndIncrement() % connections];
                                long start = System.currentTimeMillis();
                                // Request and wait synchronously in each worker so
                                // concurrency comes from the number of worker threads.
                                String result = (String) client.request(data).get();
                                long end = System.currentTimeMillis();
                                // Treat corrupted echo data as a failed request before
                                // adding its elapsed time to the successful latency total.
                                if (!data.equals(result)) {
                                    throw new IllegalStateException("Invalid result " + result);
                                }
                                time.addAndGet(end - start);
                            } catch (Exception e) {
                                error.incrementAndGet();
                                e.printStackTrace();
                                // The exit policy terminates the whole benchmark process,
                                // while break stops only this worker.
                                if ("exit".equals(onerror)) {
                                    System.exit(-1);
                                } else if ("break".equals(onerror)) {
                                    break;
                                } else if ("sleep".equals(onerror)) {
                                    try {
                                        Thread.sleep(30000);
                                    } catch (InterruptedException e1) {}
                                }
                            }
                        }
                        // Accumulate wall-clock duration across workers, to capture time
                        // spent across concurrent workers.
                        all.addAndGet(System.currentTimeMillis() - init);
                    } finally {
                        // Signal even if a worker aborts its loop, so the reporting thread
                        // can finish.
                        latch.countDown();
                    }
                }
            }).start();
        }

        // 输出，tps不精确，但大概反映情况
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    SimpleDateFormat dateFormat = new SimpleDateFormat("HH:mm:ss");
                    // Sample attempts by taking the difference from the previous count
                    // over the nominal sampling interval.
                    long lastCount = count.get();
                    long sleepTime = 2000;
                    long elapsd = sleepTime / 1000;
                    boolean bfirst = true;
                    while (latch.getCount() > 0) {
                        long c = count.get() - lastCount;
                        // Wait for one sampling interval before printing a rate, because
                        // the first sample has no preceding interval.
                        if (!bfirst) // 第一次不准
                            System.out.println("[" + dateFormat.format(new Date()) + "] count: "
                                    + count.get() + ", error: " + error.get() + ",tps:"
                                    + (c / elapsd));

                        bfirst = false;
                        lastCount = count.get();
                        Thread.sleep(sleepTime);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }).start();

        // Wait for requests to finish before closing connections, so teardown cannot
        // interrupt the timed workload.
        latch.await();

        for (NettyClient client : nettyClients) {
            if (client.isConnected()) {
                client.close();
            }
        }

        long total = count.get();
        long failed = error.get();
        long succeeded = total - failed;
        long elapsed = time.get();
        long allElapsed = all.get();
        // Subtract summed successful request durations from summed worker durations. The
        // remainder also includes time spent on failed attempts.
        long clientElapsed = allElapsed - elapsed;
        long art = 0;
        long qps = 0;
        long throughput = 0;
        // Avoid computing latency or throughput when the measured successful request
        // duration is zero.
        if (elapsed > 0) {
            art = elapsed / succeeded;
            // Scale the rate computed from summed response durations by the worker count.
            // Throughput assumes both a request and echo carrying the configured payload
            // size.
            qps = concurrent * succeeded * 1000 / elapsed;
            throughput = concurrent * succeeded * length * 2 * 1000 / elapsed;
        }

        PerformanceUtils.printBorder();
        PerformanceUtils.printHeader("Remoting Performance Test Report");
        PerformanceUtils.printBorder();
        PerformanceUtils.printHeader("Test Environment");
        PerformanceUtils.printSeparator();
        for (String item : serverEnvironment) {
            PerformanceUtils.printBody("Server " + item);
        }
        PerformanceUtils.printSeparator();
        List<String> clientEnvironment = PerformanceUtils.getEnvironment();
        for (String item : clientEnvironment) {
            PerformanceUtils.printBody("Client " + item);
        }
        PerformanceUtils.printSeparator();
        PerformanceUtils.printHeader("Test Scene");
        PerformanceUtils.printSeparator();
        for (String item : serverScene) {
            PerformanceUtils.printBody("Server " + item);
        }
        PerformanceUtils.printBody("Client Transporter: " + transporter);
        PerformanceUtils.printBody("Serialization: " + serialization);
        PerformanceUtils.printBody("Response Timeout: " + timeout + " ms");
        PerformanceUtils.printBody("Data Length: " + length + " bytes");
        PerformanceUtils.printBody("Client Shared Connections: " + connections);
        PerformanceUtils.printBody("Client Concurrent Threads: " + concurrent);
        PerformanceUtils.printBody("Run Times Per Thread: " + runs);
        PerformanceUtils.printSeparator();
        PerformanceUtils.printHeader("Test Result");
        PerformanceUtils.printSeparator();
        PerformanceUtils.printBody("Succeeded Requests: "
                + DecimalFormat.getIntegerInstance().format(succeeded));
        PerformanceUtils.printBody("Failed Requests: " + failed);
        PerformanceUtils.printBody("Client Elapsed Time: " + clientElapsed + " ms");
        PerformanceUtils.printBody("Average Response Time: " + art + " ms");
        PerformanceUtils.printBody("Requests Per Second: " + qps + "/s");
        PerformanceUtils.printBody("Throughput Per Second: "
                + DecimalFormat.getIntegerInstance().format(throughput) + " bytes/s");
        PerformanceUtils.printBorder();
    }

    // Logs client callbacks for the manual run. The client handler itself completes the
    // response future used by each worker.
    static class PeformanceTestHandler implements ChannelHandler {
        @Override
        public void connected(Channel channel) throws RemotingException {
            System.out.println("connected event,chanel;" + channel);
        }

        @Override
        public void disconnected(Channel channel) throws RemotingException {
            System.out.println("disconnected event,chanel;" + channel);
        }

        @Override
        public void sent(Channel channel, Object message) throws RemotingException {
            System.out.println("sent event,chanel;" + channel + ",object " + message);
        }

        @Override
        public void received(Channel channel, Object message) throws RemotingException {
            System.out.println("received event,chanel;" + channel + ",object " + message);
        }

        @Override
        // Report asynchronous transport failures to the console for diagnosis alongside
        // the per-request failure counts.
        public void caught(Channel channel, Throwable exception) throws RemotingException {
            System.out.println("caught event,chanel;" + channel);
            exception.printStackTrace();
        }
    }
}

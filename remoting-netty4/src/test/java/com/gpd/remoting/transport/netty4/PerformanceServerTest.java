package com.gpd.remoting.transport.netty4;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import org.junit.Test;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.Constants;
import com.gpd.remoting.common.URL;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.Response;
import com.gpd.remoting.transport.dispatcher.base.DefaultChannelHandler;

/**
 * PerformanceServer
 * 
 */
public class PerformanceServerTest extends TestCase {
    @SuppressWarnings("unused")
    private static NettyServer server;

    /**
     * Starts the server side of the performance harness and keeps it available for a
     * client launched separately.
     * There is no automatic stop condition. The benchmark operator ends the server process
     * after the client run.
     */
    @Test
    public void testServer() throws Exception {
        server = statServer();
        synchronized (PerformanceServerTest.class) {
            // Keep the test process alive across spurious wakeups and interruptions while
            // it serves benchmark requests.
            while (true) {
                try {
                    PerformanceServerTest.class.wait();
                } catch (InterruptedException e) {}
            }
        }
    }

    // Configures the fixed benchmark address, a high worker limit, and a large pending
    // task queue.
    // The default dispatcher lets the echo handler simulate service work outside Netty's
    // I/O loop.
    private static NettyServer statServer() throws Exception {
        URL url =
                URL.valueOf("netty4://192.168.2.234").setPort(9911).addParameter("threads", 1000)
                        .addParameter("queues", 10000);
        NettyServer server =
                new NettyServer(url, new DefaultChannelHandler(new PeformanceTestHandler(), url));

        // NettyServer server = new NettyServer(url, new PeformanceTestHandler());

        return server;
    }

    // Supports metadata probes as well as an echo workload. Metadata probes allow the
    // client report to capture the server's environment and scenario.
    static class PeformanceTestHandler implements ChannelHandler {
        final String transporter = PerformanceUtils.getProperty("transporter", "netty4");
        // The reported thread count comes from JVM properties, independently of the URL's
        // queue and worker configuration.
        final int threads = PerformanceUtils.getIntProperty(Constants.THREADS_KEY,
                Constants.DEFAULT_THREADS);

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

        /**
         * Responds to metadata probes immediately and echoes ordinary payloads after
         * simulated service latency.
         * @param channel connection that carried the request and will carry the response
         * @param message decoded request from the benchmark client
         */
        @Override
        public void received(Channel channel, Object message) throws RemotingException {
            System.out.println("received event,chanel;" + channel + ",object" + message);
            Request req = (Request) message;
            // Carry the original request ID so the client can complete the matching
            // future.
            Response resp = new Response(req.getId());
            // The environment probe returns machine and JVM details before timing the echo
            // workload.
            if ("environment".equals(req.getData())) {
                resp.setResult(PerformanceUtils.getEnvironment());
                channel.send(resp);
                return;
            }
            // The scene probe returns the server settings used in the client's benchmark
            // report.
            if ("scene".equals(req.getData())) {
                List<String> scene = new ArrayList<String>();
                scene.add("Transporter: " + transporter);
                scene.add("Service Threads: " + threads);
                resp.setResult(scene);
                channel.send(resp);
                return;
            }

            try {
                // Introduce a fixed service delay on regular echo requests so the harness
                // exercises concurrent request waiting.
                Thread.sleep(10000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            // Echo the original payload so the client can validate the round trip as part
            // of each measured request.
            resp.setResult(req.getData());
            channel.send(resp);
        }

        @Override
        public void caught(Channel channel, Throwable exception) throws RemotingException {
            System.out.println("caught event,chanel;" + channel);
            exception.printStackTrace();
        }
    }
}

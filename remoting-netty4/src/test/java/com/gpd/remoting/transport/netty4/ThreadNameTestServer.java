package com.gpd.remoting.transport.netty4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.gpd.remoting.common.URL;

/**
 * Manual listener fixture for viewing callback thread names when a companion client
 * connects.
 */
public class ThreadNameTestServer {

    private NettyServer server;

    private URL serverURL;

    private ThreadNameVerifyHandlerServer serverHandler;

    /**
     * Starts the fixed-port listener with a direct callback delegate so events can be
     * observed on transport threads.
     */
    @Before
    public void before() throws Exception {
        int port = 55555;
        serverURL = URL.valueOf("netty4://localhost").setPort(port);
        serverHandler = new ThreadNameVerifyHandlerServer("thread");
        // 不使用线程池模式
        server = new NettyServer(serverURL, serverHandler);
        // 使用线程池模式
        // server = new NettyServer(serverURL, new DefaultChannelHandler(serverHandler, serverURL));
    }

    @After
    public void after() throws Exception {
        if (server != null) {
            server.close();
            server = null;
        }
    }

    /**
     * Keeps the listener alive for an independently launched ThreadNameTestClient.
     * The long sleep is the fixture's observation window, and the fixture makes no timing
     * assertion.
     */
    @Test
    public void testThreadName() throws Exception {
        Thread.sleep(1000000000000L * 2L);
    }

}

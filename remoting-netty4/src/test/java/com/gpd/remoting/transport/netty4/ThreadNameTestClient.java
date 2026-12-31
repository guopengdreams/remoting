package com.gpd.remoting.transport.netty4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.gpd.remoting.RemotingException;
import com.gpd.remoting.common.URL;

/**
 * Manual client fixture for observing which Netty threads deliver request lifecycle
 * events.
 * Start the companion ThreadNameTestServer before constructing this client.
 */
public class ThreadNameTestClient {

    private NettyClient client;

    private URL clientURL;

    private ThreadNameVerifyHandlerClient clientHandler;

    /**
     * Connects to the companion fixture on its fixed port and installs the thread-name
     * logging handler.
     */
    @Before
    public void before() throws Exception {
        int port = 55555;
        clientURL = URL.valueOf("netty4://localhost").setPort(port);
        clientHandler = new ThreadNameVerifyHandlerClient("thread");
        client = new NettyClient(clientURL, clientHandler);
    }

    /**
     * Closes the client if setup reached the point of creating a connection.
     */
    @After
    public void after() throws Exception {
        if (client != null) {
            client.close();
            client = null;
        }
    }

    /**
     * Sends a request and prints the reply.
     * When the exchange succeeds, the long sleep leaves the connection open for further
     * observation.
     */
    @Test
    public void testThreadName() {
        String response = null;
        try {
            // The request path triggers sent and received callbacks so the fixture can
            // show their thread names.
            response = (String) client.request("hello").get();
            System.out.println(">>>>>>>>>>>>>>>>>>>>>>>>" + response);
            try {
                // Keep the socket open after the response for manual inspection of later
                // events such as heartbeat traffic.
                Thread.sleep(1000000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        } catch (RemotingException e) {
            e.printStackTrace();
        }
    }

}

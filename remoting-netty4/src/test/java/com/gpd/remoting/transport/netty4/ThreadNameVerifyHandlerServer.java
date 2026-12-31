package com.gpd.remoting.transport.netty4;

import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;
import com.gpd.remoting.exchange.Request;
import com.gpd.remoting.exchange.Response;

/**
 * Records callback thread names for the manual server fixture.
 * Once a callback thread name contains the expected substring, the success flag stays set
 * for later inspection.
 */
public class ThreadNameVerifyHandlerServer implements ChannelHandler {
    private final String message;
    private boolean success;

    /**
     * Reports whether at least one observed callback thread has matched the configured
     * substring.
     */
    public boolean isSuccess() {
        return success;
    }

    // The fixture supplies a substring so generated thread names can match despite worker-
    // specific numbering.
    ThreadNameVerifyHandlerServer(String msg) {
        message = msg;
    }

    // Check the thread actually delivering the callback. Preserve a previous match even if
    // later callbacks use different threads.
    private void checkThreadName() {
        if (!success) {
            success = Thread.currentThread().getName().contains(message);
        }
    }

    // Print the current thread, endpoint side, and event together so an operator can
    // compare delivery across lifecycle events.
    private void output(String method) {
        System.out.println(Thread.currentThread().getName() + " " + ("server " + method));
    }

    @Override
    public void connected(Channel channel) throws RemotingException {
        output("connected");
        checkThreadName();
    }

    @Override
    public void disconnected(Channel channel) throws RemotingException {
        output("disconnected");
        checkThreadName();
    }

    @Override
    // Include the outbound payload alongside the thread name so this event can be
    // associated with its request or response.
    public void sent(Channel channel, Object message) throws RemotingException {
        output("sent");
        System.out.println(message);
        checkThreadName();
    }

    /**
     * Echoes a fixed success result while logging the receive callback's thread.
     * The response carries the incoming request ID to complete the companion client's
     * pending request.
     */
    @Override
    public void received(Channel channel, Object message) throws RemotingException {
        output("received");
        System.out.println(message);
        Request req = (Request) message;
        Response resp = new Response();
        resp.setId(req.getId());
        resp.setStatus(Response.OK);
        resp.setResult("hahaha");
        // try {
        // Thread.sleep(1000);
        // } catch (InterruptedException e) {
        // e.printStackTrace();
        // }
        channel.send(resp);
        checkThreadName();
    }

    @Override
    public void caught(Channel channel, Throwable exception) throws RemotingException {
        output("caught");
        checkThreadName();
    }
}

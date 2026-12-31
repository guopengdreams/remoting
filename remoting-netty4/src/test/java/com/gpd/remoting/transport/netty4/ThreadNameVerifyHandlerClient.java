package com.gpd.remoting.transport.netty4;


import com.gpd.remoting.Channel;
import com.gpd.remoting.ChannelHandler;
import com.gpd.remoting.RemotingException;

/**
 * Records callback thread names for the manual client fixture.
 * Once a callback thread name contains the expected substring, the success flag stays set
 * for later inspection.
 */
public class ThreadNameVerifyHandlerClient implements ChannelHandler {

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
    ThreadNameVerifyHandlerClient(String msg) {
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
        System.out.println(Thread.currentThread().getName() + " " + ("client " + method));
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

    @Override
    // Logs the response on the callback thread before updating the match flag.
    public void received(Channel channel, Object message) throws RemotingException {
        output("received");
        System.out.println(message);
        checkThreadName();
    }

    @Override
    // Include failed exchanges in the set of observed callback threads.
    public void caught(Channel channel, Throwable exception) throws RemotingException {
        output("caught");
        checkThreadName();
    }
}

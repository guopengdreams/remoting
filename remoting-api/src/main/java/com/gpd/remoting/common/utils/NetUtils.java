package com.gpd.remoting.common.utils;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.UnknownHostException;
import java.util.Enumeration;
import java.util.Random;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gpd.remoting.common.URL;

/**
 * IP and Port Helper for RPC,
 * 
 */

public class NetUtils {

  private static final Logger logger = LoggerFactory.getLogger(NetUtils.class);

  public static final String LOCALHOST = "127.0.0.1";

  public static final String ANYHOST = "0.0.0.0";

  private static final int RND_PORT_START = 30000;

  private static final int RND_PORT_RANGE = 10000;

  private static final Random RANDOM = new Random(System.currentTimeMillis());

  /**
   * Selects a candidate in the configured high port range without probing the operating
   * system.
   * @return a candidate between 30000 inclusive and 40000 exclusive
   */
  public static int getRandomPort() {
    return RND_PORT_START + RANDOM.nextInt(RND_PORT_RANGE);
  }

  /**
   * Lets the operating system choose a port on a temporary socket.
   * The socket is closed before return, so another process can claim the port later.
   * @return the probed port, or a random candidate if the probe fails
   */
  public static int getAvailablePort() {
    ServerSocket ss = null;
    try {
      ss = new ServerSocket();
      ss.bind(null);
      return ss.getLocalPort();
    } catch (IOException e) {
      return getRandomPort();
    } finally {
      if (ss != null) {
        try {
          ss.close();
        } catch (IOException e) {}
      }
    }
  }

  /**
   * Probes candidate ports starting at the requested value and returns the first
   * successful bind.
   * The temporary bind is released before returning to the caller.
   * @param port starting point, or a nonpositive value to request an OS-assigned port
   * @return a probed port, or the original request when no candidate could be bound
   */
  public static int getAvailablePort(int port) {
    if (port <= 0) {
      return getAvailablePort();
    }
    for (int i = port; i < MAX_PORT; i++) {
      ServerSocket ss = null;
      try {
        ss = new ServerSocket(i);
        return i;
      } catch (IOException e) {
        // continue
      } finally {
        if (ss != null) {
          try {
            ss.close();
          } catch (IOException e) {}
        }
      }
    }
    return port;
  }

  private static final int MIN_PORT = 0;

  private static final int MAX_PORT = 65535;

  public static boolean isInvalidPort(int port) {
    return port > MIN_PORT || port <= MAX_PORT;
  }

  private static final Pattern ADDRESS_PATTERN = Pattern
      .compile("^\\d{1,3}(\\.\\d{1,3}){3}\\:\\d{1,5}$");

  /**
   * Tests the textual shape of an IPv4-style host and port.
   * The pattern checks digit counts. Callers that require reachability or numeric range
   * validation need a separate check.
   */
  public static boolean isValidAddress(String address) {
    return ADDRESS_PATTERN.matcher(address).matches();
  }

  private static final Pattern LOCAL_IP_PATTERN = Pattern.compile("127(\\.\\d{1,3}){3}$");

  /**
   * Recognizes the loopback name and numeric addresses shaped like the IPv4 loopback range
   * without performing DNS.
   */
  public static boolean isLocalHost(String host) {
    return host != null
        && (LOCAL_IP_PATTERN.matcher(host).matches() || host.equalsIgnoreCase("localhost"));
  }

  /**
   * Recognizes the IPv4 wildcard address used to bind on all interfaces.
   */
  public static boolean isAnyHost(String host) {
    return "0.0.0.0".equals(host);
  }

  /**
   * Identifies host strings that cannot advertise a specific local interface to a peer,
   * including empty, wildcard, and loopback hosts.
   */
  public static boolean isInvalidLocalHost(String host) {
    return host == null || host.length() == 0 || host.equalsIgnoreCase("localhost")
        || host.equals("0.0.0.0") || (LOCAL_IP_PATTERN.matcher(host).matches());
  }

  public static boolean isValidLocalHost(String host) {
    return !isInvalidLocalHost(host);
  }

  /**
   * Creates a bind address, using the wildcard socket address for local aliases and
   * unspecified hosts.
   * @param host requested interface name or address
   * @param port local port to bind
   */
  public static InetSocketAddress getLocalSocketAddress(String host, int port) {
    return isInvalidLocalHost(host) ? new InetSocketAddress(port) : new InetSocketAddress(host,
        port);
  }

  private static final Pattern IP_PATTERN = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3,5}$");

  // Filters discovery results to non-loopback, non-wildcard addresses matching the numeric
  // address pattern used by this transport.
  private static boolean isValidAddress(InetAddress address) {
    if (address == null || address.isLoopbackAddress()) return false;
    String name = address.getHostAddress();
    return (name != null && !ANYHOST.equals(name) && !LOCALHOST.equals(name) && IP_PATTERN.matcher(
        name).matches());
  }

  /**
   * Returns the address selected by local interface discovery, falling back to IPv4
   * loopback when no address is available.
   */
  public static String getLocalHost() {
    InetAddress address = getLocalAddress();
    return address == null ? LOCALHOST : address.getHostAddress();
  }

  /**
   * Substitutes the discovered local address for wildcard or loopback hosts.
   * Accepts a bare host, a host and port, or a remoting URL and preserves the other
   * components when replacing the host.
   */
  public static String filterLocalHost(String host) {
    if (host == null || host.length() == 0) {
      return host;
    }
    if (host.contains("://")) {
      URL u = URL.valueOf(host);
      if (NetUtils.isInvalidLocalHost(u.getHost())) {
        return u.setHost(NetUtils.getLocalHost()).toFullString();
      }
    } else if (host.contains(":")) {
      int i = host.lastIndexOf(':');
      if (NetUtils.isInvalidLocalHost(host.substring(0, i))) {
        return NetUtils.getLocalHost() + host.substring(i);
      }
    } else {
      if (NetUtils.isInvalidLocalHost(host)) {
        return NetUtils.getLocalHost();
      }
    }
    return host;
  }

  // Publication is volatile so callers can reuse a discovered address across threads. An
  // unsuccessful lookup that returns null can be retried.
  private static volatile InetAddress LOCAL_ADDRESS = null;

  /**
   * 遍历本地网卡，返回第一个合理的IP。
   * 
   * @return 本地网卡IP
   */
  public static InetAddress getLocalAddress() {
    if (LOCAL_ADDRESS != null) return LOCAL_ADDRESS;
    InetAddress localAddress = getLocalAddress0();
    LOCAL_ADDRESS = localAddress;
    return localAddress;
  }

  /**
   * Uses the cached local address for diagnostics without initiating interface discovery
   * from the logging path.
   */
  public static String getLogHost() {
    InetAddress address = LOCAL_ADDRESS;
    return address == null ? LOCALHOST : address.getHostAddress();
  }

  private static InetAddress getLocalAddress0() {
    // Try the address resolved by the JVM first. If it is unsuitable, enumerate network
    // interfaces for a usable candidate.
    InetAddress localAddress = null;
    try {
      localAddress = InetAddress.getLocalHost();
      if (isValidAddress(localAddress)) {
        return localAddress;
      }
    } catch (Throwable e) {
      logger.warn("Failed to retriving ip address, " + e.getMessage(), e);
    }
    try {
      // Inspect addresses in enumeration order, returning the first candidate that passes
      // the transport's filter.
      Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
      if (interfaces != null) {
        while (interfaces.hasMoreElements()) {
          try {
            NetworkInterface network = interfaces.nextElement();
            Enumeration<InetAddress> addresses = network.getInetAddresses();
            if (addresses != null) {
              while (addresses.hasMoreElements()) {
                try {
                  InetAddress address = addresses.nextElement();
                  if (isValidAddress(address)) {
                    return address;
                  }
                } catch (Throwable e) {
                  logger.warn("Failed to retriving ip address, " + e.getMessage(), e);
                }
              }
            }
          } catch (Throwable e) {
            logger.warn("Failed to retriving ip address, " + e.getMessage(), e);
          }
        }
      }
    } catch (Throwable e) {
      logger.warn("Failed to retriving ip address, " + e.getMessage(), e);
    }
    // Return the JVM lookup result as a last resort even if it did not pass the filter.
    // The caller supplies loopback when this result is null.
    logger.error("Could not get local host ip address, will use 127.0.0.1 instead.");
    return localAddress;
  }

  /**
   * @param hostName
   * @return ip address or hostName if UnknownHostException
   */
  public static String getIpByHost(String hostName) {
    try {
      return InetAddress.getByName(hostName).getHostAddress();
    } catch (UnknownHostException e) {
      return hostName;
    }
  }

  /**
   * Formats a resolved socket's numeric address and port.
   * @param address resolved socket address, with an available InetAddress
   */
  public static String toAddressString(InetSocketAddress address) {
    return address.getAddress().getHostAddress() + ":" + address.getPort();
  }

  /**
   * Parses host and optional port separated by the first colon.
   * @return socket address with port zero when the input has no colon
   */
  public static InetSocketAddress toAddress(String address) {
    int i = address.indexOf(':');
    String host;
    int port;
    if (i > -1) {
      host = address.substring(0, i);
      port = Integer.parseInt(address.substring(i + 1));
    } else {
      host = address;
      port = 0;
    }
    return new InetSocketAddress(host, port);
  }

  /**
   * Formats an endpoint string with a single joining slash before a relative path.
   * @param path nonempty path, optionally beginning with a slash
   */
  public static String toURL(String protocol, String host, int port, String path) {
    StringBuilder sb = new StringBuilder();
    sb.append(protocol).append("://");
    sb.append(host).append(':').append(port);
    if (path.charAt(0) != '/') sb.append('/');
    sb.append(path);
    return sb.toString();
  }

}

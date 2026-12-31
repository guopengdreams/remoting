package com.gpd.remoting.transport.netty4;

import java.net.NetworkInterface;
import java.net.SocketException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/**
 * PerformanceUtils
 * 
 */
public class PerformanceUtils {

    /**
     * Reads a string setting from the benchmark JVM's system properties.
     * Absent or whitespace-only values and unresolved dollar-prefixed placeholders use the
     * supplied default.
     * @return the trimmed override or the caller's default
     */
    public static String getProperty(String key, String defaultValue) {
        String value = System.getProperty(key);
        if (value == null || value.trim().length() == 0 || value.startsWith("$")) {
            return defaultValue;
        }
        return value.trim();
    }

    /**
     * Reads a decimal integer override using the same fallback rules as the string
     * settings.
     * @throws NumberFormatException if a supplied override is malformed or out of range
     */
    public static int getIntProperty(String key, int defaultValue) {
        String value = System.getProperty(key);
        if (value == null || value.trim().length() == 0 || value.startsWith("$")) {
            return defaultValue;
        }
        return Integer.parseInt(value.trim());
    }

    /**
     * Reads a boolean override from the benchmark's system properties.
     * Only a case-insensitive true is parsed as true. Missing settings use the supplied
     * default.
     */
    public static boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = System.getProperty(key);
        if (value == null || value.trim().length() == 0 || value.startsWith("$")) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value.trim());
    }

    /**
     * Builds the environment section of the performance report from operating system and
     * JVM data.
     * A network row is included only if interface enumeration yields an entry.
     */
    public static List<String> getEnvironment() {
        List<String> environment = new ArrayList<String>();
        environment.add("OS: " + System.getProperty("os.name") + " "
                + System.getProperty("os.version") + " " + System.getProperty("os.arch", ""));
        environment.add("CPU: " + Runtime.getRuntime().availableProcessors() + " cores");
        environment.add("JVM: " + System.getProperty("java.vm.name") + " "
                + System.getProperty("java.runtime.version"));
        // Report current JVM heap allocation and maximum heap capacity so runs can be
        // compared with their memory settings.
        environment.add("Memory: "
                + DecimalFormat.getIntegerInstance().format(Runtime.getRuntime().totalMemory())
                + " bytes (Max: "
                + DecimalFormat.getIntegerInstance().format(Runtime.getRuntime().maxMemory())
                + " bytes)");
        NetworkInterface ni = PerformanceUtils.getNetworkInterface();
        if (ni != null) {
            environment.add("Network: " + ni.getDisplayName());
        }
        return environment;
    }

    // Shared interior width for console report borders, separators, and padded text rows.
    private static final int WIDTH = 64;

    /**
     * Prints a single-line divider between related groups of benchmark rows.
     */
    public static void printSeparator() {
        StringBuilder pad = new StringBuilder();
        for (int i = 0; i < WIDTH; i++) {
            pad.append("-");
        }
        System.out.println("+" + pad + "+");
    }

    /**
     * Prints the heavier border used around headings and the report.
     */
    public static void printBorder() {
        StringBuilder pad = new StringBuilder();
        for (int i = 0; i < WIDTH; i++) {
            pad.append("=");
        }
        System.out.println("+" + pad + "+");
    }

    /**
     * Prints a left-aligned value with one leading space and enough trailing padding to
     * reach the report width.
     * Values longer than the available width are printed in full.
     */
    public static void printBody(String msg) {
        StringBuilder pad = new StringBuilder();
        int len = WIDTH - msg.length() - 1;
        if (len > 0) {
            for (int i = 0; i < len; i++) {
                pad.append(" ");
            }
        }
        System.out.println("| " + msg + pad + "|");
    }

    /**
     * Centers a heading within the report width when it fits.
     * An extra space on the right accounts for odd remaining padding.
     */
    public static void printHeader(String msg) {
        StringBuilder pad = new StringBuilder();
        int len = WIDTH - msg.length();
        if (len > 0) {
            int half = len / 2;
            for (int i = 0; i < half; i++) {
                pad.append(" ");
            }
        }
        System.out.println("|" + pad + msg + pad + ((len % 2 == 0) ? "" : " ") + "|");
    }

    /**
     * Returns the first interface the JVM enumerates for descriptive reporting.
     * @return a network interface, or null if enumeration fails or returns none
     */
    public static NetworkInterface getNetworkInterface() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces != null) {
                while (interfaces.hasMoreElements()) {
                    try {
                        // The report uses enumeration order and does not attempt to
                        // identify the interface used by the benchmark socket.
                        return interfaces.nextElement();
                    } catch (Throwable e) {}
                }
            }
        } catch (SocketException e) {}
        return null;
    }

}

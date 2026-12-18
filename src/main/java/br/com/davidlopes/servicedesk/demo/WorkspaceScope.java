package br.com.davidlopes.servicedesk.demo;

/** The value is set by server-side workspace admission, never by request parameters. */
public final class WorkspaceScope {
    public static final String BASE = "sd_demo_base";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private WorkspaceScope() {}

    public static String schema() {
        String value = CURRENT.get();
        return value == null ? BASE : value;
    }

    public static boolean active() {
        return CURRENT.get() != null;
    }

    static AutoCloseable enter(String schema) {
        String previous = CURRENT.get();
        if (!schema.matches("sd_ws_[0-9a-f]{32}")) throw new IllegalArgumentException("Invalid workspace");
        CURRENT.set(schema);
        return () -> {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        };
    }
}

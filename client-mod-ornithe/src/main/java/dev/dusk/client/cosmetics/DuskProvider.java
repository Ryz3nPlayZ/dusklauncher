package dev.dusk.client.cosmetics;

/** Where the Dusk service is; Dusk+ reads {@link #apiBase()} by name. */
public final class DuskProvider {
    public static final String DEFAULT_API = "https://dusk.129-213-43-152.sslip.io";

    private DuskProvider() {}

    /** From {@code -Ddusk.api=...} (the launcher passes it), else the production host. */
    public static String apiBase() {
        String s = System.getProperty("dusk.api", DEFAULT_API).trim();
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}

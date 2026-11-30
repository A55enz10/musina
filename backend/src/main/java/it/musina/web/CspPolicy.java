package it.musina.web;

public final class CspPolicy {
    private CspPolicy() {}

    public static final String NONCE_ATTRIBUTE = "it.musina.styleNonce";

    public static String header(Object nonce) {
        String style = nonce instanceof String value ? " 'nonce-" + value + "'" : "";
        return "default-src 'self'; script-src 'self'; style-src 'self'" + style
                + "; object-src 'none'; base-uri 'self'; frame-ancestors 'none'";
    }
}

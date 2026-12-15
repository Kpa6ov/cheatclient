package com.he.cheatclient.relay;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.HexFormat;

/** System PKIX and hostname verification, except for the known self-signed relay.
 * Its public leaf is pinned exactly, including its IP SAN; rotate via reviewed update. */
final class RelayTrust {
    static final String DEFAULT_HOST = "31.76.8.160";
    private static final byte[] PIN = HexFormat.of().parseHex(
            "2a192c30d6e923e7595037a3ffcf4fdb131af2b00b0926c186c558957f16ca8f");

    private RelayTrust() {}

    static HttpClient client(String host) throws GeneralSecurityException {
        SSLParameters params = new SSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        HttpClient.Builder builder = HttpClient.newBuilder().sslParameters(params)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(8));
        if (DEFAULT_HOST.equals(host)) {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new PinnedRelay()}, null);
            builder.sslContext(ctx);
        }
        return builder.build();
    }

    private static final class PinnedRelay implements X509TrustManager {
        @Override public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            throw new CertificateException("Client authentication not supported");
        }
        @Override public void checkServerTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            if (chain == null || chain.length == 0) throw new CertificateException("No peer certificate");
            X509Certificate leaf = chain[0];
            leaf.checkValidity();
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded());
                if (MessageDigest.isEqual(PIN, hash) && leaf.getSubjectAlternativeNames() != null
                        && leaf.getSubjectAlternativeNames().stream().anyMatch(
                        san -> san.size() >= 2 && Integer.valueOf(7).equals(san.get(0))
                                && DEFAULT_HOST.equals(san.get(1)))) return;
            } catch (GeneralSecurityException error) {
                throw new CertificateException("Relay certificate unavailable", error);
            }
            throw new CertificateException("Relay certificate mismatch");
        }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}

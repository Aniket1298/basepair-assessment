package basepair;

import org.apache.hc.client5.http.DnsResolver;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

final class HttpDestinationPolicy implements DnsResolver {
    private final Set<String> blockedHosts;

    HttpDestinationPolicy(String blockedHosts) {
        this.blockedHosts = Arrays.stream(blockedHosts.split(","))
                .map(String::strip).filter(host -> !host.isEmpty())
                .map(HttpDestinationPolicy::normalize).collect(Collectors.toUnmodifiableSet());
    }

    void checkUrl(URI uri) {
        String host = normalize(uri.getHost());
        String topLevel = host.substring(host.lastIndexOf('.') + 1);
        if (!host.contains(".") || !topLevel.matches("[a-z][a-z0-9-]*")) {
            throw new IllegalArgumentException("HTTP tasks require a public DNS hostname");
        }
        int defaultPort = "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
        if (uri.getPort() != -1 && uri.getPort() != defaultPort) {
            throw new IllegalArgumentException("HTTP tasks use port 80 for HTTP or 443 for HTTPS");
        }
        if (isBlocked(host)) {
            throw new IllegalArgumentException("HTTP hostname is blocked by the server");
        }
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        if (isBlocked(normalize(host))) {
            throw new UnknownHostException("HTTP hostname is blocked by the server");
        }
        return publicAddresses(InetAddress.getAllByName(host));
    }

    @Override
    public String resolveCanonicalHostname(String host) {
        return host;
    }

    static InetAddress[] publicAddresses(InetAddress[] addresses) throws UnknownHostException {
        var ipv4 = Arrays.stream(addresses).filter(Inet4Address.class::isInstance).toArray(InetAddress[]::new);
        if (ipv4.length == 0 || Arrays.stream(ipv4).anyMatch(address -> {
            byte[] ip = address.getAddress();
            return isReserved(ip[0] & 255, ip[1] & 255, ip[2] & 255);
        })) {
            throw new UnknownHostException("HTTP hostname must resolve to public IPv4 addresses");
        }
        return ipv4;
    }

    private static boolean isReserved(int a, int b, int c) {
        return a == 0 || a == 10 || a == 127 || a >= 224
                || (a == 100 && b >= 64 && b <= 127)
                || (a == 169 && b == 254)
                || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && (b == 168 || (b == 0 && (c == 0 || c == 2)) || (b == 88 && c == 99)))
                || (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                || (a == 203 && b == 0 && c == 113);
    }

    private boolean isBlocked(String host) {
        return blockedHosts.stream().anyMatch(blocked -> host.equals(blocked) || host.endsWith("." + blocked));
    }

    private static String normalize(String host) {
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.endsWith(".") ? lower.substring(0, lower.length() - 1) : lower;
    }
}

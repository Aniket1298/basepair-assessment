package basepair;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.*;

class HttpDestinationPolicyTest {
    @Test
    void blocksConfiguredHostsAndTheirSubdomains() {
        var policy = new HttpDestinationPolicy("Blocked.Example.");
        assertThrows(IllegalArgumentException.class, () -> policy.checkUrl(URI.create("https://blocked.example/")));
        assertThrows(IllegalArgumentException.class, () -> policy.checkUrl(URI.create("https://sub.blocked.example/")));
        assertDoesNotThrow(() -> policy.checkUrl(URI.create("https://unblocked.example/")));
    }

    @Test
    void restrictsRequestsToWebPortsAndPublicAddresses() throws Exception {
        var policy = new HttpDestinationPolicy("");
        assertThrows(IllegalArgumentException.class, () -> policy.checkUrl(URI.create("http://127.0.0.1/")));
        assertThrows(IllegalArgumentException.class, () -> policy.checkUrl(URI.create("http://example.com:8080/")));
        var publicIp = InetAddress.getByAddress(new byte[]{8, 8, 8, 8});
        assertArrayEquals(new InetAddress[]{publicIp},
                HttpDestinationPolicy.publicAddresses(new InetAddress[]{publicIp}));
        var loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        assertThrows(UnknownHostException.class,
                () -> HttpDestinationPolicy.publicAddresses(new InetAddress[]{publicIp, loopback}));
    }
}

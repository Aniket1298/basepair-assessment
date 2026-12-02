package basepair;

import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import basepair.Models.TaskExecution;

@Component
class HttpTaskRunner implements AutoCloseable {
    private final Consumer<URI> checkDestination;
    private final CloseableHttpClient client;
    private final ScheduledThreadPoolExecutor deadlines =
            new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().daemon().factory());

    @Autowired
    HttpTaskRunner(@Value("${basepair.http.blocked-hosts:}") String blockedHosts) {
        this(new HttpDestinationPolicy(blockedHosts));
    }

    private HttpTaskRunner(HttpDestinationPolicy policy) {
        this(policy::checkUrl, policy);
    }

    HttpTaskRunner(Consumer<URI> checkDestination, DnsResolver resolver) {
        this.checkDestination = checkDestination;
        this.client = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(resolver)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(10)).build())
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableAuthCaching()
                .build();
        deadlines.setRemoveOnCancelPolicy(true);
    }

    static URI validate(String url, Integer timeout) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Enter a valid HTTP or HTTPS URL");
        }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Enter a valid HTTP or HTTPS URL without credentials or a fragment");
        }
        if (timeout == null || timeout < 1 || timeout > 60) {
            throw new IllegalArgumentException("HTTP timeout must be between 1 and 60 seconds");
        }
        return uri;
    }

    CompletableFuture<Result> start(TaskExecution task) {
        long start = System.nanoTime();
        try {
            URI url = validate(task.url, task.timeoutSeconds);
            checkDestination.accept(url);
            var request = new HttpGet(url);
            Timeout timeout = Timeout.ofSeconds(task.timeoutSeconds);
            request.setConfig(RequestConfig.custom()
                    .setConnectionRequestTimeout(timeout).setResponseTimeout(timeout).build());
            var deadline = deadlines.schedule(() -> request.cancel(), task.timeoutSeconds, TimeUnit.SECONDS);
            return CompletableFuture.supplyAsync(() -> {
                try {
                    var response = CloseableHttpResponse.adapt(client.executeOpen(null, request, null));
                    try {
                        int status = response.getCode();
                        return result(start, status, status == 200 ? null : "Expected HTTP 200, received " + status);
                    } finally {
                        response.close(CloseMode.IMMEDIATE);
                    }
                } catch (UnknownHostException exception) {
                    return result(start, null, "HTTP hostname could not be resolved to a permitted address");
                } catch (IOException | RuntimeException exception) {
                    return result(start, null, request.isCancelled() || exception instanceof SocketTimeoutException
                            ? "HTTP request timed out" : "HTTP request failed");
                } finally {
                    deadline.cancel(false);
                }
            }, Thread::startVirtualThread);
        } catch (IllegalArgumentException exception) {
            return CompletableFuture.completedFuture(result(start, null, exception.getMessage()));
        }
    }

    @PreDestroy
    @Override
    public void close() {
        client.close(CloseMode.IMMEDIATE);
        deadlines.shutdownNow();
    }

    private static Result result(long start, Integer status, String error) {
        return new Result(status, error, (System.nanoTime() - start) / 1_000_000.0);
    }

    record Result(Integer status, String error, double durationMs) {}
}

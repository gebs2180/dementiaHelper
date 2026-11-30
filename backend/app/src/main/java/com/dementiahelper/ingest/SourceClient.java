package com.dementiahelper.ingest;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads JSON from the official APIs. One request at a time per host, at least the API's minimum interval apart; 429
 * and 5xx answers are retried a few times with a growing pause (honoring Retry-After). Every request carries the
 * app's User-Agent and nothing about any user. Tests replace this bean with recorded fixtures.
 */
class SourceClient {

    /** A request that failed for good: the run fails and its source's listings go stale. */
    static class FetchException extends RuntimeException {
        FetchException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final int ATTEMPTS = 4;

    private final RestClient http;
    private final JsonMapper json;
    private final Map<String, Instant> lastRequest = new HashMap<>();

    SourceClient(IngestProperties properties, JsonMapper json) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build());
        requests.setReadTimeout(properties.readTimeout());
        this.http = RestClient.builder()
                .requestFactory(requests)
                .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.json = json;
    }

    /** GETs {@code uri} and parses the answer, waiting at least {@code minInterval} since the last request to its host. */
    JsonNode get(URI uri, Duration minInterval) {
        FetchException last = null;
        Duration pause = Duration.ofSeconds(2);
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            waitTurn(uri.getHost(), minInterval);
            try {
                String body = http.get().uri(uri).retrieve().body(String.class);
                if (body == null || body.isBlank()) {
                    throw new FetchException("Empty answer from " + uri.getHost(), null);
                }
                return json.readTree(body);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                last = new FetchException("HTTP " + status + " from " + describe(uri), e);
                if (status != 429 && status < 500) {
                    throw last;
                }
                String retryAfter = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
                if (retryAfter != null && retryAfter.matches("\\d{1,4}")) {
                    pause = Duration.ofSeconds(Long.parseLong(retryAfter));
                }
            } catch (ResourceAccessException e) {
                last = new FetchException("No answer from " + describe(uri) + ": " + e.getMessage(), e);
            } catch (RestClientException | tools.jackson.core.JacksonException e) {
                throw new FetchException("Unreadable answer from " + describe(uri) + ": " + e.getMessage(), e);
            }
            if (attempt < ATTEMPTS) {
                sleep(pause);
                pause = pause.multipliedBy(2);
            }
        }
        throw last;
    }

    private synchronized void waitTurn(String host, Duration minInterval) {
        Instant previous = lastRequest.get(host);
        if (previous != null) {
            Duration since = Duration.between(previous, Instant.now());
            if (since.compareTo(minInterval) < 0) {
                sleep(minInterval.minus(since));
            }
        }
        lastRequest.put(host, Instant.now());
    }

    private static String describe(URI uri) {
        return uri.getHost() + uri.getPath();
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException("Interrupted", e);
        }
    }
}

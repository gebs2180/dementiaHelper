package com.dementiahelper.api;

import io.sentry.Hint;
import io.sentry.SentryBaseEvent;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryTransaction;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * A search's query string can hold a family's ZIP code, coordinates or the name they searched for, and a same-origin
 * page sends its own URL (with that query) as the Referer. Neither may reach Sentry (CLAUDE.md, non-negotiables), so
 * every error report and trace leaves with the query string, fragment, Referer and request data removed. The Caddy
 * access log does the same for requests (deploy/Caddyfile).
 */
@Component
class SentryScrubber implements SentryOptions.BeforeSendCallback, SentryOptions.BeforeSendTransactionCallback {

    @Override
    public SentryEvent execute(SentryEvent event, Hint hint) {
        scrub(event);
        return event;
    }

    @Override
    public SentryTransaction execute(SentryTransaction transaction, Hint hint) {
        scrub(transaction);
        return transaction;
    }

    static void scrub(SentryBaseEvent event) {
        Request request = event.getRequest();
        if (request == null) {
            return;
        }
        request.setQueryString(null);
        request.setFragment(null);
        request.setData(null);
        String url = request.getUrl();
        if (url != null) {
            int cut = indexOfAny(url, '?', '#');
            if (cut >= 0) {
                request.setUrl(url.substring(0, cut));
            }
        }
        Map<String, String> headers = request.getHeaders();
        if (headers != null) {
            request.setHeaders(headers.entrySet().stream()
                    .filter(h -> !h.getKey().equalsIgnoreCase("referer"))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        }
    }

    private static int indexOfAny(String s, char a, char b) {
        int i = s.indexOf(a);
        int j = s.indexOf(b);
        return i < 0 ? j : j < 0 ? i : Math.min(i, j);
    }
}

package com.dementiahelper.api;

import static org.assertj.core.api.Assertions.assertThat;

import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.protocol.Request;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SentryScrubberTest {

    @Test
    void anErrorReportLeavesWithoutTheSearchOrTheReferer() {
        Request request = new Request();
        request.setUrl("https://trailmarkcare.test/api/public/resources?postalCode=43215&q=test+name#top");
        request.setQueryString("postalCode=43215&q=test+name");
        request.setFragment("top");
        request.setData("{\"q\":\"test name\"}");
        request.setHeaders(Map.of("Referer", "https://trailmarkcare.test/search?q=test+name", "Accept", "application/json"));
        SentryEvent event = new SentryEvent();
        event.setRequest(request);

        SentryEvent sent = new SentryScrubber().execute(event, new Hint());

        Request scrubbed = sent.getRequest();
        assertThat(scrubbed.getUrl()).isEqualTo("https://trailmarkcare.test/api/public/resources");
        assertThat(scrubbed.getQueryString()).isNull();
        assertThat(scrubbed.getFragment()).isNull();
        assertThat(scrubbed.getData()).isNull();
        assertThat(scrubbed.getHeaders()).containsOnlyKeys("Accept");
    }

    @Test
    void anEventWithoutARequestIsSentAsItIs() {
        SentryEvent event = new SentryEvent();
        assertThat(new SentryScrubber().execute(event, new Hint())).isSameAs(event);
    }
}

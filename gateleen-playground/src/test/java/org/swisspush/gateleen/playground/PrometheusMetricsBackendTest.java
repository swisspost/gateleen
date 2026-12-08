package org.swisspush.gateleen.playground;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import io.vertx.core.Vertx;
import io.vertx.core.VertxOptions;
import io.vertx.micrometer.MicrometerMetricsOptions;
import io.vertx.micrometer.VertxPrometheusOptions;
import io.vertx.micrometer.backends.BackendRegistries;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

/**
 * Smoke test ensuring the Micrometer versions are compatible with the Vert.x Prometheus metrics backend
 */
public class PrometheusMetricsBackendTest {

    private Vertx vertx;

    @After
    public void tearDown() {
        if (vertx != null) {
            vertx.close().await();
        }
    }

    @Test
    public void prometheusBackendInitializes() {
        vertx = Vertx.vertx(new VertxOptions().setMetricsOptions(new MicrometerMetricsOptions()
                .setPrometheusOptions(new VertxPrometheusOptions().setEnabled(true))
                .setEnabled(true)));

        MeterRegistry registry = BackendRegistries.getDefaultNow();
        assertTrue("Expected a PrometheusMeterRegistry but got " + registry, registry instanceof PrometheusMeterRegistry);
        assertTrue(((PrometheusMeterRegistry) registry).scrape().contains("vertx_"));
    }
}

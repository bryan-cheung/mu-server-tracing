package com.example.muotel;

import io.muserver.Method;
import io.muserver.MuServer;
import io.muserver.MuServerBuilder;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MuOtelTest {
    private MuServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void tracedBuilderCreatesServerSpanWithIncomingTraceParentAndRouteName() throws Exception {
        TestOtel testOtel = TestOtel.create();

        server = MuOtel.traced(MuServerBuilder.httpServer(), testOtel.openTelemetry())
            .addHandler(Method.GET, "/users/{id}", (request, response, pathParams) -> {
                response.write("user " + pathParams.get("id"));
            })
            .start();

        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        HttpRequest request = HttpRequest.newBuilder(server.uri().resolve("/users/123"))
            .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
            .GET()
            .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
            .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("user 123", response.body());

        List<SpanData> spans = testOtel.exportedSpans();
        assertEquals(1, spans.size());
        SpanData span = spans.get(0);
        assertEquals("GET /users/{id}", span.getName());
        assertEquals(SpanKind.SERVER, span.getKind());
        assertEquals(traceId, span.getTraceId());
        assertEquals("GET", span.getAttributes().get(AttributeKey.stringKey("http.request.method")));
        assertEquals("/users/{id}", span.getAttributes().get(AttributeKey.stringKey("http.route")));
        assertEquals(200L, span.getAttributes().get(AttributeKey.longKey("http.response.status_code")));
    }

    @Test
    void tracedHttpClientCreatesClientSpanAndInjectsTraceParent() throws Exception {
        TestOtel testOtel = TestOtel.create();
        AtomicReference<String> traceparent = new AtomicReference<>();

        server = MuServerBuilder.httpServer()
            .addHandler(Method.GET, "/downstream", (request, response, pathParams) -> {
                traceparent.set(request.headers().get("traceparent"));
                response.write("ok");
            })
            .start();

        TracedHttpClient client = MuOtel.httpClient(testOtel.openTelemetry(), HttpClient.newHttpClient());

        HttpResponse<String> response = client.send(
            HttpRequest.newBuilder(server.uri().resolve("/downstream")).GET(),
            HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(200, response.statusCode());
        assertEquals("ok", response.body());
        assertNotNull(traceparent.get());
        assertTrue(traceparent.get().startsWith("00-"));

        List<SpanData> spans = testOtel.exportedSpans();
        assertEquals(1, spans.size());
        SpanData span = spans.get(0);
        assertEquals(SpanKind.CLIENT, span.getKind());
        assertTrue(span.getName().startsWith("GET "));
        assertFalse(span.getTraceId().isBlank());
        assertEquals("GET", span.getAttributes().get(AttributeKey.stringKey("http.request.method")));
        assertEquals(200L, span.getAttributes().get(AttributeKey.longKey("http.response.status_code")));
    }

    private record TestOtel(OpenTelemetrySdk openTelemetry, InMemorySpanExporter exporter, SdkTracerProvider tracerProvider) {
        static TestOtel create() {
            InMemorySpanExporter exporter = InMemorySpanExporter.create();
            SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                .build();
            OpenTelemetrySdk openTelemetry = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
                .build();
            return new TestOtel(openTelemetry, exporter, tracerProvider);
        }

        List<SpanData> exportedSpans() {
            tracerProvider.forceFlush().join(10_000, TimeUnit.MILLISECONDS);
            return exporter.getFinishedSpanItems();
        }
    }
}

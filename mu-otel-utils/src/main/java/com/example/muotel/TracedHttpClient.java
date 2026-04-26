package com.example.muotel;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapSetter;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public final class TracedHttpClient {
    private static final AttributeKey<String> HTTP_REQUEST_METHOD = AttributeKey.stringKey("http.request.method");
    private static final AttributeKey<String> URL_FULL = AttributeKey.stringKey("url.full");
    private static final AttributeKey<String> SERVER_ADDRESS = AttributeKey.stringKey("server.address");
    private static final AttributeKey<Long> HTTP_RESPONSE_STATUS_CODE = AttributeKey.longKey("http.response.status_code");

    private static final TextMapSetter<HttpRequest.Builder> REQUEST_SETTER =
        (builder, key, value) -> {
            if (builder != null) {
                builder.header(key, value);
            }
        };

    private final OpenTelemetry openTelemetry;
    private final HttpClient delegate;
    private final Tracer tracer;

    TracedHttpClient(OpenTelemetry openTelemetry, HttpClient delegate) {
        this.openTelemetry = Objects.requireNonNull(openTelemetry, "openTelemetry");
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.tracer = openTelemetry.getTracer("jdk-http-client");
    }

    public HttpClient delegate() {
        return delegate;
    }

    public <T> HttpResponse<T> send(HttpRequest.Builder requestBuilder, HttpResponse.BodyHandler<T> bodyHandler)
        throws IOException, InterruptedException {
        HttpRequest requestSnapshot = requestBuilder.build();
        Span span = startSpan(requestSnapshot);
        try (Scope ignored = span.makeCurrent()) {
            openTelemetry.getPropagators()
                .getTextMapPropagator()
                .inject(Context.current(), requestBuilder, REQUEST_SETTER);
            HttpResponse<T> response = delegate.send(requestBuilder.build(), bodyHandler);
            span.setAttribute(HTTP_RESPONSE_STATUS_CODE, (long) response.statusCode());
            return response;
        } catch (Throwable t) {
            span.recordException(t);
            span.setStatus(StatusCode.ERROR);
            throw t;
        } finally {
            span.end();
        }
    }

    public <T> CompletableFuture<HttpResponse<T>> sendAsync(
        HttpRequest.Builder requestBuilder,
        HttpResponse.BodyHandler<T> bodyHandler
    ) {
        HttpRequest requestSnapshot = requestBuilder.build();
        Span span = startSpan(requestSnapshot);
        try (Scope ignored = span.makeCurrent()) {
            openTelemetry.getPropagators()
                .getTextMapPropagator()
                .inject(Context.current(), requestBuilder, REQUEST_SETTER);
            return delegate.sendAsync(requestBuilder.build(), bodyHandler)
                .whenComplete((response, error) -> {
                    if (response != null) {
                        span.setAttribute(HTTP_RESPONSE_STATUS_CODE, (long) response.statusCode());
                    }
                    if (error != null) {
                        span.recordException(error);
                        span.setStatus(StatusCode.ERROR);
                    }
                    span.end();
                });
        }
    }

    private Span startSpan(HttpRequest request) {
        String host = request.uri().getHost();
        Span span = tracer.spanBuilder(request.method() + " " + host)
            .setSpanKind(SpanKind.CLIENT)
            .setAttribute(HTTP_REQUEST_METHOD, request.method())
            .setAttribute(URL_FULL, request.uri().toString())
            .startSpan();
        if (host != null) {
            span.setAttribute(SERVER_ADDRESS, host);
        }
        return span;
    }
}

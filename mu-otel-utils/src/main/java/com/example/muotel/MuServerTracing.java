package com.example.muotel;

import io.muserver.MuHandler;
import io.muserver.MuRequest;
import io.muserver.MuResponse;
import io.muserver.RouteHandler;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;

import java.util.Map;
import java.util.stream.StreamSupport;

final class MuServerTracing {
    private static final AttributeKey<String> HTTP_REQUEST_METHOD = AttributeKey.stringKey("http.request.method");
    private static final AttributeKey<String> HTTP_ROUTE = AttributeKey.stringKey("http.route");
    private static final AttributeKey<String> URL_PATH = AttributeKey.stringKey("url.path");
    private static final AttributeKey<Long> HTTP_RESPONSE_STATUS_CODE = AttributeKey.longKey("http.response.status_code");
    private static final TextMapGetter<MuRequest> REQUEST_GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(MuRequest request) {
            return StreamSupport.stream(request.headers().spliterator(), false)
                .map(Map.Entry::getKey)
                .toList();
        }

        @Override
        public String get(MuRequest request, String key) {
            return request == null ? null : request.headers().get(key);
        }
    };

    private MuServerTracing() {
    }

    static RouteHandler tracedRoute(OpenTelemetry openTelemetry, String route, RouteHandler handler) {
        String namePrefix = route == null || route.isBlank() ? "" : " " + route;
        return (request, response, pathParams) -> withServerSpan(
            openTelemetry,
            request.method().name() + namePrefix,
            route,
            request,
            response,
            () -> {
                handler.handle(request, response, pathParams);
                return null;
            }
        );
    }

    static MuHandler tracedHandler(OpenTelemetry openTelemetry, String spanName, String route, MuHandler handler) {
        return (request, response) -> withServerSpan(
            openTelemetry,
            spanName == null || spanName.isBlank() ? request.method() + " " + request.relativePath() : spanName,
            route,
            request,
            response,
            () -> handler.handle(request, response)
        );
    }

    private static <T> T withServerSpan(
        OpenTelemetry openTelemetry,
        String spanName,
        String route,
        MuRequest request,
        MuResponse response,
        ThrowingSupplier<T> supplier
    ) throws Exception {
        Tracer tracer = openTelemetry.getTracer("mu-server");
        Context parent = openTelemetry.getPropagators()
            .getTextMapPropagator()
            .extract(Context.current(), request, REQUEST_GETTER);

        Span span = tracer.spanBuilder(spanName)
            .setParent(parent)
            .setSpanKind(SpanKind.SERVER)
            .setAttribute(HTTP_REQUEST_METHOD, request.method().name())
            .setAttribute(URL_PATH, request.uri().getPath())
            .startSpan();
        if (route != null && !route.isBlank()) {
            span.setAttribute(HTTP_ROUTE, route);
        }

        try (Scope ignored = span.makeCurrent()) {
            return supplier.get();
        } catch (Throwable t) {
            span.recordException(t);
            span.setStatus(StatusCode.ERROR);
            throw t;
        } finally {
            span.setAttribute(HTTP_RESPONSE_STATUS_CODE, (long) response.status());
            span.end();
        }
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}

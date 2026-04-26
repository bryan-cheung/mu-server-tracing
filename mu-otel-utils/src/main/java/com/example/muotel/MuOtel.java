package com.example.muotel;

import io.muserver.MuHandler;
import io.muserver.MuServerBuilder;
import io.muserver.RouteHandler;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;

import java.net.http.HttpClient;

public final class MuOtel {
    private MuOtel() {
    }

    public static OpenTelemetry initFromEnvironment() {
        if (GlobalOpenTelemetry.isSet()) {
            return GlobalOpenTelemetry.get();
        }
        return AutoConfiguredOpenTelemetrySdk.initialize().getOpenTelemetrySdk();
    }

    public static TracedMuServerBuilder traced(MuServerBuilder builder, OpenTelemetry openTelemetry) {
        return new TracedMuServerBuilder(builder, openTelemetry);
    }

    public static MuHandler tracedHandler(OpenTelemetry openTelemetry, String spanName, MuHandler handler) {
        return MuServerTracing.tracedHandler(openTelemetry, spanName, null, handler);
    }

    public static RouteHandler tracedRoute(OpenTelemetry openTelemetry, String route, RouteHandler handler) {
        return MuServerTracing.tracedRoute(openTelemetry, route, handler);
    }

    public static TracedHttpClient httpClient(OpenTelemetry openTelemetry, HttpClient httpClient) {
        return new TracedHttpClient(openTelemetry, httpClient);
    }
}

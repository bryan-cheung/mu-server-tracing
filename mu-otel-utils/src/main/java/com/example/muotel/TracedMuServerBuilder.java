package com.example.muotel;

import io.muserver.Method;
import io.muserver.MuHandler;
import io.muserver.MuHandlerBuilder;
import io.muserver.MuServer;
import io.muserver.MuServerBuilder;
import io.muserver.RouteHandler;
import io.opentelemetry.api.OpenTelemetry;

import java.util.Objects;
import java.util.function.Consumer;

public final class TracedMuServerBuilder {
    private final MuServerBuilder delegate;
    private final OpenTelemetry openTelemetry;

    TracedMuServerBuilder(MuServerBuilder delegate, OpenTelemetry openTelemetry) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.openTelemetry = Objects.requireNonNull(openTelemetry, "openTelemetry");
    }

    public TracedMuServerBuilder addHandler(Method method, String route, RouteHandler handler) {
        delegate.addHandler(method, route, MuServerTracing.tracedRoute(openTelemetry, route, handler));
        return this;
    }

    public TracedMuServerBuilder addHandler(String spanName, MuHandler handler) {
        delegate.addHandler(MuServerTracing.tracedHandler(openTelemetry, spanName, null, handler));
        return this;
    }

    public TracedMuServerBuilder addHandler(MuHandler handler) {
        delegate.addHandler(MuServerTracing.tracedHandler(openTelemetry, null, null, handler));
        return this;
    }

    public TracedMuServerBuilder addHandler(MuHandlerBuilder<? extends MuHandler> handlerBuilder) {
        return addHandler(handlerBuilder.build());
    }

    public TracedMuServerBuilder configure(Consumer<MuServerBuilder> customizer) {
        customizer.accept(delegate);
        return this;
    }

    public MuServerBuilder unwrap() {
        return delegate;
    }

    public MuServer start() {
        return delegate.start();
    }
}

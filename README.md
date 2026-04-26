# Mu Server OpenTelemetry Utility Demo

This workspace contains a reusable Mu Server + JDK `HttpClient` tracing utility and a demo app.

## Modules

- `mu-otel-utils`: reusable library for Mu Server inbound spans and JDK `HttpClient` outbound spans.
- `demo`: runnable two-service demo that uses the library.

## Library Usage

```java
OpenTelemetry otel = MuOtel.initFromEnvironment();

MuServer server = MuOtel.traced(MuServerBuilder.httpServer(), otel)
    .addHandler(Method.GET, "/users/{id}", (request, response, pathParams) -> {
        response.write("user " + pathParams.get("id"));
    })
    .start();

TracedHttpClient http = MuOtel.httpClient(otel, HttpClient.newHttpClient());

HttpResponse<String> response = http.send(
    HttpRequest.newBuilder(URI.create("http://example.com")).GET(),
    HttpResponse.BodyHandlers.ofString()
);
```

The builder wrapper gives services an interceptor-style registration point while preserving route names like `GET /users/{id}` in server spans.

## Run The Demo

Start an OpenTelemetry Collector or compatible OTLP endpoint on `localhost:4318`, then run:

```bash
OTEL_SERVICE_NAME=mu-otel-demo \
OTEL_TRACES_EXPORTER=otlp \
OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318 \
OTEL_PROPAGATORS=tracecontext,baggage \
mvn -pl demo -am exec:java
```

In another terminal:

```bash
curl http://localhost:8080/proxy/Bryan
```

That request creates a trace with:

```text
GET /proxy/{name}                 SERVER span
  GET localhost                   CLIENT span from JDK HttpClient
    GET /downstream/{name}        SERVER span
```

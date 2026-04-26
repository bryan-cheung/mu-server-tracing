package com.example.demo;

import com.example.muotel.MuOtel;
import com.example.muotel.TracedHttpClient;
import io.muserver.Method;
import io.muserver.MuServer;
import io.muserver.MuServerBuilder;
import io.opentelemetry.api.OpenTelemetry;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public final class DemoApp {
    private DemoApp() {
    }

    public static void main(String[] args) {
        OpenTelemetry openTelemetry = MuOtel.initFromEnvironment();

        MuServer downstream = MuOtel.traced(MuServerBuilder.httpServer(), openTelemetry)
            .addHandler(Method.GET, "/downstream/{name}", (request, response, pathParams) -> {
                response.write("hello from downstream, " + pathParams.get("name"));
            })
            .start();

        TracedHttpClient tracedClient = MuOtel.httpClient(openTelemetry, HttpClient.newHttpClient());

        MuServer app = MuOtel.traced(MuServerBuilder.httpServer().withHttpPort(8080), openTelemetry)
            .addHandler(Method.GET, "/", (request, response, pathParams) -> {
                response.contentType("text/plain;charset=utf-8");
                response.write("""
                    Mu OTel demo

                    Try:
                      GET /hello/Bryan
                      GET /proxy/Bryan

                    Downstream server:
                    """ + downstream.uri());
            })
            .addHandler(Method.GET, "/hello/{name}", (request, response, pathParams) -> {
                response.write("hello, " + pathParams.get("name"));
            })
            .addHandler(Method.GET, "/proxy/{name}", (request, response, pathParams) -> {
                URI uri = downstream.uri().resolve("/downstream/" + pathParams.get("name"));
                HttpResponse<String> downstreamResponse = tracedClient.send(
                    HttpRequest.newBuilder(uri).GET(),
                    HttpResponse.BodyHandlers.ofString()
                );
                response.write("front service received: " + downstreamResponse.body());
            })
            .start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            downstream.stop();
        }));

        System.out.println("Front service: " + app.uri());
        System.out.println("Downstream service: " + downstream.uri());
        System.out.println("Try: curl " + app.uri().resolve("/proxy/Bryan"));
    }
}

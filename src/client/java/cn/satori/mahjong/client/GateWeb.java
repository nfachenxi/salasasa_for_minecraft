package cn.satori.mahjong.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

final class GateWeb {
    enum Route {
        LOGIN("auth/login"), PROFILE("minecraft-bindings"),
        CONFIRM("minecraft-bindings/java/link");
        private final URI endpoint;
        Route(String path) { endpoint = URI.create("https://salasasa.cn/api/player/" + path); }
    }

    interface Transport {
        CompletableFuture<Reply> send(Route route, String token, JsonObject body);
    }

    record Reply(int status, JsonObject json) {
        @Override public String toString() { return "Gate HTTP " + status; }
    }

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    static CompletableFuture<Reply> request(Route route, String token, JsonObject body) {
        var request = HttpRequest.newBuilder(route.endpoint).timeout(Duration.ofSeconds(18))
                .header("Accept", "application/json");
        if (!token.isEmpty()) request.header("Authorization", "Bearer " + token);
        if (route != Route.PROFILE) request.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        return CLIENT.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(res -> new Reply(res.statusCode(), JsonParser.parseString(res.body()).getAsJsonObject()));
    }
}

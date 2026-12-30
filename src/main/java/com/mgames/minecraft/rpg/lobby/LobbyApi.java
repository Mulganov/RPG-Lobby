package com.mgames.minecraft.rpg.lobby;

import com.google.gson.Gson;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class LobbyApi {

    private static final Gson GSON = new Gson();

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String baseUrl;
    private final String serverId;
    private final String token;

    LobbyApi(){
        URI uri = URI.create(System.getenv().getOrDefault("LOBBY_CLOUD_URL", ""));
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null){
            throw new IllegalArgumentException("LOBBY_CLOUD_URL должен содержать HTTPS-адрес Cloud");
        }

        baseUrl = uri.toString().replaceFirst("/+$", "");
        serverId = System.getenv().getOrDefault("LOBBY_SERVER_ID", "lobby-main");
        token = System.getenv().getOrDefault("LOBBY_CLOUD_TOKEN", "");
        if (!serverId.matches("[A-Za-z0-9._-]{1,64}") || token.length() < 32){
            throw new IllegalArgumentException("Проверьте LOBBY_SERVER_ID и LOBBY_CLOUD_TOKEN");
        }
    }

    URI lobbyPack(){
        return URI.create(baseUrl + "/assets/lobby-main-v7.zip");
    }

    CompletableFuture<Response> account(Player player){
        return post("account", playerInput(player));
    }

    CompletableFuture<Response> password(Player player, boolean register, String password, String newPassword,
                                         AdEntry adEntry){
        Map<String, Object> body = playerInput(player);
        body.put("adEntry", adEntry);
        body.put("password", password);
        if (newPassword != null){
            body.put("new_password", newPassword);
        }
        return post(register ? "register" : "login", body);
    }

    CompletableFuture<Response> session(Player player, String token, AdEntry adEntry){
        Map<String, Object> body = playerInput(player);
        body.put("adEntry", adEntry);
        body.put("session", token);
        return post("session", body);
    }

    CompletableFuture<Response> modes(Player player, String session){
        Map<String, Object> body = playerInput(player);
        body.put("session", session);
        return post("modes", body);
    }

    CompletableFuture<Response> ticket(Player player, String session, String destination){
        Map<String, Object> body = playerInput(player);
        body.put("session", session);
        body.put("destination", destination);
        return post("tickets", body);
    }

    CompletableFuture<Response> changeRole(Player player, String session, String action, String role, String target){
        Map<String, Object> body = playerInput(player);
        body.put("session", session);
        body.put("action", action);
        body.put("role", role);
        body.put("target", target);
        return post("roles", body);
    }

    CompletableFuture<Response> sidebar(Player player, String session){
        Map<String, Object> body = playerInput(player);
        body.put("session", session);
        return post("sidebar", body);
    }

    private Map<String, Object> playerInput(Player player){
        Map<String, Object> body = new HashMap<>();
        body.put("name", player.getName());
        body.put("uuid", player.getUniqueId().toString());
        return body;
    }

    CompletableFuture<Void> visit(Map<String, Object> body){
        return send("visit", body).thenAccept(response -> {
            if (response.statusCode() != 200){
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
        });
    }

    CompletableFuture<Integer> snapshot(Map<String, Object> snapshot){
        return send("analytics", snapshot).thenApply(response -> {
            if (response.statusCode() != 200){
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            return GSON.fromJson(response.body(), SnapshotResponse.class).productionPlayers();
        });
    }

    private record SnapshotResponse(int productionPlayers) {
    }

    private CompletableFuture<Response> post(String endpoint, Map<String, Object> body){
        return send(endpoint, body).thenApply(http -> GSON.fromJson(http.body(), Response.class));
    }

    private CompletableFuture<HttpResponse<String>> send(String endpoint, Map<String, ?> body){
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/game/lobby/" + endpoint))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-Game-Server-Id", serverId)
                .header("X-Game-Server-Token", token)
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                .build();

        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    }

    record AdEntry(String id, String host, int port, boolean transferred, long joinedAt) {

        Map<String, Object> visit(String name, String uuid, long leftAt){
            Map<String, Object> body = new HashMap<>();
            body.put("sessionId", id);
            body.put("name", name);
            body.put("uuid", uuid);
            body.put("joinedAt", joinedAt);
            body.put("host", host);
            body.put("transferred", transferred);
            if (leftAt > 0){
                body.put("leftAt", Math.max(joinedAt, leftAt));
            }
            return body;
        }

        static AdEntry from(String analyticsId, long joinedAt, InetSocketAddress address, boolean transferred){
            if (address == null){
                return new AdEntry(analyticsId, "", 0, transferred, joinedAt);
            }

            String host = address.getHostString();
            if (host.endsWith(".")){
                host = host.substring(0, host.length() - 1);
            }
            if (host.length() > 253 || host.endsWith(".") || !host.matches("[a-zA-Z0-9.-]+")){
                host = "";
            }

            return new AdEntry(analyticsId, host.toLowerCase(Locale.ROOT), address.getPort(), transferred, joinedAt);
        }
    }

    record Response(String session, String ticket, String error, boolean authenticated, Boolean registered, List<Mode> modes,
                    String host, int port, boolean ok, String privilege, Long platinum, boolean admin, boolean starting) {
    }

    record Mode(String serverId, String name, String serverName, String environment, boolean online, int onlinePlayers,
                int maxPlayers, boolean onlinePlayersKnown, boolean permissionDenied, boolean canJoin, String wakeState,
                Integer maintenanceSeconds, List<Mode> servers, Double tps, Long windowMs, String health) {

        boolean hasServers(){
            return "mode:buildborn:prod".equals(serverId) && servers != null && !servers.isEmpty();
        }

        boolean maintenance(){
            return Integer.valueOf(0).equals(maintenanceSeconds);
        }

        boolean canWake(){
            return !permissionDenied && ("dev".equals(environment) || "test".equals(environment))
                    && ("sleeping".equals(wakeState) || "starting".equals(wakeState));
        }
    }
}

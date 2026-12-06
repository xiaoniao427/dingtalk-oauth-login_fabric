package com.example.dingtalk.util;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * 全部 HTTP 走 JDK 自带 HttpClient，零第三方网络依赖。
 * ponytail: 单例 client + 静态方法，够用；要复用连接池/全局超时再提配置。
 */
public final class HttpUtil {

    private static final Gson GSON = new Gson();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private HttpUtil() {}

    // ---------- Worker ----------

    /** 向 Worker 注册一次性 token，成功后该 token 处于 pending 状态。 */
    public static void registerToken(String workerUrl, String apiKey, String token) {
        JsonObject body = new JsonObject();
        body.addProperty("token", token);

        HttpRequest request = HttpRequest.newBuilder(URI.create(workerUrl + "/api/register"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("X-API-KEY", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build();

        // ponytail: 非 2xx 直接抛，调用方按失败处理；要区分 401/503 再加。
        sendSync(request, 200);
    }

    /**
     * 向 Worker 轮询一次，返回 status 与 code。
     * status ∈ expired / pending / success（Worker 约定，见 worker.js）。
     */
    public static PollResult pollCode(String workerUrl, String apiKey, String token) {
        String url = workerUrl + "/api/query?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("X-API-KEY", apiKey)
                .GET()
                .build();

        HttpResponse<String> response = sendSync(request, 200);
        JsonObject json = parse(response.body());

        String status = json.has("status") ? json.get("status").getAsString() : "expired";
        String code = json.has("code") ? json.get("code").getAsString() : null;
        return new PollResult(status, code);
    }

    public record PollResult(String status, String code) {
        public boolean isSuccess() {
            return "success".equals(status) && code != null && !code.isBlank();
        }
    }

    // ---------- 钉钉 ----------

    /**
     * 用回调拿到的 code 换取 unionId。
     *
     * 第一步：POST https://api.dingtalk.com/v1.0/oauth2/userAccessToken
     *         body: clientId / clientSecret / code / grantType=authorization_code
     *         返回 accessToken / refreshToken / expireIn（不含用户信息）
     *
     * 第二步：GET https://api.dingtalk.com/v1.0/contact/users/me
     *         请求头 x-acs-dingtalk-access-token: accessToken（不是 Authorization: Bearer）
     *         返回 nick / unionId / openId / mobile / email，取 unionId
     *
     * 注意：第二步路径是 /v1.0/contact/users/me，漏掉 contact 会 404。
     */
    public static String getDingUnionId(String clientId, String clientSecret, String code) {
        // 第一步：code -> accessToken
        JsonObject tokenBody = new JsonObject();
        tokenBody.addProperty("clientId", clientId);
        tokenBody.addProperty("clientSecret", clientSecret);
        tokenBody.addProperty("code", code);
        tokenBody.addProperty("grantType", "authorization_code");

        HttpRequest tokenRequest = HttpRequest.newBuilder(URI.create(TOKEN_URL_REF.get()))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(tokenBody), StandardCharsets.UTF_8))
                .build();

        String accessToken;
        try {
            HttpResponse<String> tokenResponse = sendSync(tokenRequest, 200);
            JsonObject tokenJson = parse(tokenResponse.body());
            accessToken = tokenJson.get("accessToken").getAsString();
        } catch (RuntimeException e) {
            throw new RuntimeException("换取 accessToken 失败", e);
        }

        // 第二步：accessToken -> unionId
        HttpRequest unionRequest = HttpRequest.newBuilder(URI.create(USER_INFO_URL_REF.get()))
                .timeout(Duration.ofSeconds(15))
                .header("x-acs-dingtalk-access-token", accessToken)
                .GET()
                .build();

        HttpResponse<String> unionResponse = sendSync(unionRequest, 200);
        JsonObject unionJson = parse(unionResponse.body());
        return unionJson.get("unionId").getAsString();
    }

    /** 异步版，供模组在后台线程调用。 */
    public static CompletableFuture<String> getDingUnionIdAsync(
            String clientId, String clientSecret, String code) {
        return CompletableFuture.supplyAsync(() -> getDingUnionId(clientId, clientSecret, code));
    }

    // ---------- 内部 ----------

    private static final String USER_ACCESS_TOKEN_URL =
            "https://api.dingtalk.com/v1.0/oauth2/userAccessToken";

    private static final String DEFAULT_USER_INFO_URL =
            "https://api.dingtalk.com/v1.0/contact/users/me";

    // 使用 AtomicReference 保证线程安全
    private static final java.util.concurrent.atomic.AtomicReference<String> TOKEN_URL_REF =
            new java.util.concurrent.atomic.AtomicReference<>(USER_ACCESS_TOKEN_URL);
    private static final java.util.concurrent.atomic.AtomicReference<String> USER_INFO_URL_REF =
            new java.util.concurrent.atomic.AtomicReference<>(DEFAULT_USER_INFO_URL);

    // 仅供自检指向本地 mock；生产不修改。
    public static void overrideDingUrls(String tokenUrl, String userInfoUrl) {
        TOKEN_URL_REF.set(tokenUrl);
        USER_INFO_URL_REF.set(userInfoUrl);
    }

    private static HttpResponse<String> sendSync(HttpRequest request, int expectedStatus) {
        try {
            HttpResponse<String> response =
                    CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != expectedStatus) {
                throw new RuntimeException("HTTP " + response.statusCode() + ": " + response.body());
            }
            return response;
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new RuntimeException("请求失败: " + request.uri(), e);
        }
    }

    private static JsonObject parse(String body) {
        try {
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new RuntimeException("JSON 解析失败: " + body, e);
        }
    }
}
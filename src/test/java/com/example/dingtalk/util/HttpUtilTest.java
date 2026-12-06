package com.example.dingtalk.util;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * HttpUtil 自检：本地起一个 mock server 同时扮演 Worker 和钉钉。
 * 运行：./gradlew test
 * ponytail: 无测试框架，main 方法 + assert 语义；要进 CI 就用 gradle test。
 */
public class HttpUtilTest {

    private static final Map<String, String> store = new HashMap<>();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);

        // Worker: POST /api/register
        server.createContext("/api/register", exchange -> {
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = body.replaceAll(".*\"token\"\\s*:\\s*\"([^\"]+)\".*", "$1");
            store.put(token, "");
            respond(exchange, 200, "{\"ok\":true}");
        });

        // Worker: GET /api/query
        server.createContext("/api/query", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            String token = query.replaceAll(".*token=([^&]+).*", "$1");
            String value = store.get(token);
            if (value == null) {
                respond(exchange, 200, "{\"status\":\"expired\"}");
            } else if (value.isEmpty()) {
                respond(exchange, 200, "{\"status\":\"pending\"}");
            } else {
                store.remove(token);
                respond(exchange, 200, "{\"status\":\"success\",\"code\":\"" + value + "\"}");
            }
        });

        // 钉钉第一步：code -> accessToken
        server.createContext("/v1.0/oauth2/userAccessToken", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (!body.contains("authorization_code")) {
                respond(exchange, 400, "{\"errcode\":40001}");
                return;
            }
            respond(exchange, 200, "{\"accessToken\":\"acc-123\",\"expireIn\":7200}");
        });

        // 钉钉第二步：accessToken -> unionId
        server.createContext("/v1.0/contact/users/me", exchange -> {
            if (!"acc-123".equals(exchange.getRequestHeaders().getFirst("x-acs-dingtalk-access-token"))) {
                respond(exchange, 401, "{\"errcode\":40001}");
                return;
            }
            respond(exchange, 200, "{\"unionId\":\"union-abc\",\"nick\":\"test\"}");
        });

        server.start();
        int port = server.getAddress().getPort();
        String base = "http://127.0.0.1:" + port;

        HttpUtil.overrideDingUrls(base + "/v1.0/oauth2/userAccessToken",
                base + "/v1.0/contact/users/me");

        int bad = 0;
        bad += check("register", () -> HttpUtil.registerToken(base, "k", "t1"));
        bad += checkEq("pending", HttpUtil.pollCode(base, "k", "t1").status(), "pending");
        store.put("t1", "code-xyz");
        HttpUtil.PollResult ok = HttpUtil.pollCode(base, "k", "t1");
        bad += check("success", () -> { if (!ok.isSuccess()) throw new IllegalStateException("not success"); });
        bad += checkEq("code", ok.code(), "code-xyz");
        bad += checkEq("expired after take", HttpUtil.pollCode(base, "k", "t1").status(), "expired");

        bad += checkEq("unionId", HttpUtil.getDingUnionId("cid", "csec", "code-xyz"), "union-abc");

        server.stop(0);
        if (bad > 0) {
            System.out.println(bad + " FAILED");
            System.exit(1);
        }
        System.out.println("HttpUtil self-check ok");
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static int check(String name, ThrowingRunnable r) {
        try {
            r.run();
            return 0;
        } catch (Exception e) {
            System.out.println("FAIL " + name + ": " + e);
            return 1;
        }
    }

    private static int checkEq(String name, Object actual, Object expected) {
        if (!expected.equals(actual)) {
            System.out.println("FAIL " + name + ": expected " + expected + " got " + actual);
            return 1;
        }
        return 0;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
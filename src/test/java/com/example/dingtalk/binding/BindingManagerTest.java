package com.example.dingtalk.binding;

import com.example.dingtalk.config.ModConfig;
import com.example.dingtalk.util.HttpUtil;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * BindingManager 全流程自检：mock Worker + 钉钉，验证「注册→链接→轮询→绑定落库」。
 * 运行：./gradlew selfcheck （已配置为同时跑 HttpUtilTest）
 */
public class BindingManagerTest {

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        Map<String, String> store = new HashMap<>();

        server.createContext("/api/register", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = body.replaceAll(".*\"token\"\\s*:\\s*\"([^\"]+)\".*", "$1");
            store.put(token, "");
            respond(ex, 200, "{\"ok\":true}");
        });

        // 模拟钉钉回调：把 code 写回 KV（对应 Worker 的 /callback）
        server.createContext("/callback", ex -> {
            String q = ex.getRequestURI().getQuery();
            String code = q.replaceAll(".*code=([^&]+).*", "$1");
            String state = q.replaceAll(".*state=([^&]+).*", "$1");
            store.put(state, code);
            respond(ex, 200, "<html>ok</html>");
        });

        AtomicReference<String> seenToken = new AtomicReference<>();
        server.createContext("/api/query", ex -> {
            String token = ex.getRequestURI().getQuery().replaceAll(".*token=([^&]+).*", "$1");
            seenToken.set(token);
            String value = store.get(token);
            if (value == null) respond(ex, 200, "{\"status\":\"expired\"}");
            else if (value.isEmpty()) respond(ex, 200, "{\"status\":\"pending\"}");
            else {
                store.remove(token);
                respond(ex, 200, "{\"status\":\"success\",\"code\":\"code-xyz\"}");
            }
        });

        server.createContext("/v1.0/oauth2/userAccessToken", ex -> {
            respond(ex, 200, "{\"accessToken\":\"acc-1\",\"expireIn\":7200}");
        });
        server.createContext("/v1.0/contact/users/me", ex -> {
            respond(ex, 200, "{\"nick\":\"n\",\"unionId\":\"union-xyz\",\"openId\":\"o\"}");
        });

        server.start();
        int port = server.getAddress().getPort();
        String base = "http://127.0.0.1:" + port;
        HttpUtil.overrideDingUrls(base + "/v1.0/oauth2/userAccessToken",
                base + "/v1.0/contact/users/me");

        ModConfig config = new ModConfig();
        config.clientId = "cid";
        config.clientSecret = "csec";
        config.workerUrl = base;
        config.workerApiKey = "k";

        InMemoryBindingStore storeDb = new InMemoryBindingStore();
        List<String> messages = java.util.Collections.synchronizedList(new ArrayList<>());
        List<String> links = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch done = new CountDownLatch(1);

        BindingManager.Notifier notifier = new BindingManager.Notifier() {
            @Override public void info(UUID u, String m) { messages.add("info:" + m); }
            @Override public void info(UUID u, String t, String m) { messages.add("title:" + t); }
            @Override public void warn(UUID u, String m) { messages.add("warn:" + m); }
            @Override public void success(UUID u, String m) { messages.add("success:" + m); done.countDown(); }
            @Override public void link(UUID u, String url) { links.add(url); }
        };

        BindingManager manager = new BindingManager(config, storeDb, notifier);
        UUID player = UUID.randomUUID();

        String token = manager.start(player);
        // 等待异步注册+发链接完成
        Thread.sleep(500);
        check("token not null", token != null);
        check("token is uuid", token.matches("[0-9a-f-]{36}"));

        // 等注册完成（链接发出）后，模拟玩家扫码 → 钉钉回调 Worker
        long deadline = System.currentTimeMillis() + 5000;
        while (links.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        java.net.URI cb = java.net.URI.create(
                base + "/callback?code=code-xyz&state=" + token);
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) cb.toURL().openConnection();
        conn.getResponseCode(); // 触发回调，把 code 写入 store
        conn.disconnect();

        boolean finished = done.await(10, TimeUnit.SECONDS);
        manager.shutdown();
        server.stop(0);

        check("flow finished", finished);
        check("link sent", !links.isEmpty());
        check("auth url well-formed", links.get(0).startsWith(
                "https://login.dingtalk.com/oauth2/auth?redirect_uri="
                        + java.net.URLEncoder.encode(base + "/callback", StandardCharsets.UTF_8)));
        check("auth url has client_id", links.get(0).contains("client_id=cid"));
        check("auth url has state=token", links.get(0).endsWith("&state=" + token));
        check("polled with same token", token.equals(seenToken.get()));
        check("bound", "union-xyz".equals(storeDb.getUnionId(player)));

        if (failedCount > 0) {
            System.out.println(failedCount + " FAILED");
            System.exit(1);
        }
        System.out.println("BindingManager self-check ok");
    }

    private static int failedCount = 0;

    private static void check(String name, boolean ok) {
        if (!ok) {
            failedCount++;
            System.out.println("FAIL " + name);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange ex, int status, String body)
            throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }
}
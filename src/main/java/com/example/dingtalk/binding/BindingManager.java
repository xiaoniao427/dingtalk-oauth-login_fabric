package com.example.dingtalk.binding;

import com.example.dingtalk.config.ModConfig;
import com.example.dingtalk.util.HttpUtil;
import com.example.dingtalk.util.HttpUtil.PollResult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 玩家绑定流程编排：注册 token → 发授权链接 → 后台轮询 → 换 unionId → 落库。
 *
 * 所有网络调用都在专用线程池执行，绝不占用 Minecraft 主线程。
 * 回调通过 {@link Notifier} 回到主线程提示玩家（MC 的 ServerPlayerEntity 非线程安全）。
 */
public class BindingManager {

    /** 轮询间隔（秒）。 */
    private static final long POLL_INTERVAL_SECONDS = 3;

    private final ModConfig config;
    private final BindingStore store;
    private final Notifier notifier;

    private final ScheduledExecutorService scheduler =
            Executors.newScheduledThreadPool(2, r -> {
                Thread t = new Thread(r, "dingtalk-bind");
                t.setDaemon(true);
                return t;
            });

    public BindingManager(ModConfig config, BindingStore store, Notifier notifier) {
        this.config = config;
        this.store = store;
        this.notifier = notifier;
    }

    /**
     * 发起绑定流程。
     *
     * @return 本次流程的 token；失败返回 null（已通知玩家）
     */
    public String start(UUID playerUuid) {
        if (!config.isComplete()) {
            notifier.warn(playerUuid, "绑定功能未配置完整，请联系服主。");
            return null;
        }

        String token = UUID.randomUUID().toString();
        notifier.info(playerUuid, config.promptTitle, config.promptPending);

        // 注册 + 发链接 + 轮询全部异步，主线程立刻返回
        CompletableFuture.runAsync(() -> {
            HttpUtil.registerToken(config.workerUrl, config.workerApiKey, token);
            notifier.link(playerUuid, authUrl(token));
            schedulePolling(playerUuid, token);
        }, scheduler).exceptionally(e -> {
            notifier.warn(playerUuid, config.promptFailed + "（注册失败）");
            return null;
        });

        return token;
    }

    private String authUrl(String token) {
        String redirect = config.workerUrl + "/callback";
        return "https://login.dingtalk.com/oauth2/auth"
                + "?redirect_uri=" + enc(redirect)
                + "&response_type=code"
                + "&client_id=" + enc(config.clientId)
                + "&scope=openid"
                + "&state=" + enc(token);
    }

    /** 启动轮询；register 完成后调用。终态自动停止，另有 10 分钟硬超时兜底。 */
    private void schedulePolling(UUID playerUuid, String token) {
        // ponytail: 一个玩家同时只跑一个流程，不需要 map 管理；要支持并发再换 ConcurrentHashMap。
        ScheduledFuture<?>[] holder = new ScheduledFuture<?>[1];

        ScheduledFuture<?> future = scheduler.scheduleWithFixedDelay(() -> {
            try {
                if (pollOnce(playerUuid, token)) {
                    holder[0].cancel(false); // 终态：expired / success / 绑定完成
                }
            } catch (RuntimeException e) {
                // 单次失败不终止，下一轮重试
                notifier.warn(playerUuid, "查询失败，重试中…");
            }
        }, POLL_INTERVAL_SECONDS, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);

        holder[0] = future;

        // 超时兜底：10 分钟后无论状态如何都停（Worker token TTL 600s）
        scheduler.schedule(() -> future.cancel(false), 10, TimeUnit.MINUTES);
    }

    /** @return true 表示已达终态，应停止轮询 */
    private boolean pollOnce(UUID playerUuid, String token) {
        PollResult result = HttpUtil.pollCode(config.workerUrl, config.workerApiKey, token);

        return switch (result.status()) {
            case "expired" -> {
                notifier.warn(playerUuid, "授权超时，请重新发起绑定。");
                yield true;
            }
            case "success" -> {
                finish(playerUuid, result.code());
                yield true;
            }
            default -> {
                notifier.info(playerUuid, config.promptPending);
                yield false;
            }
        };
    }

    /** 拿到 code 后换 unionId 并落库。 */
    private void finish(UUID playerUuid, String code) {
        try {
            String unionId = HttpUtil.getDingUnionId(
                    config.clientId, config.clientSecret, code);
            store.bind(playerUuid, unionId);
            notifier.success(playerUuid, config.promptSuccess + " unionId: " + unionId);
        } catch (RuntimeException e) {
            notifier.warn(playerUuid, config.promptFailed + "（换取身份失败）");
        }
    }

    public BindingStore getStore() {
        return store;
    }

    public void shutdown() {
        scheduler.shutdownNow();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                System.err.println("[dingtalk-oauth-login] 绑定线程池未在 5 秒内终止");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** 游戏内提示抽象，避免绑定流程直接依赖 MC 类型，便于自检。 */
    public interface Notifier {
        void info(UUID playerUuid, String message);
        void info(UUID playerUuid, String title, String message);
        void warn(UUID playerUuid, String message);
        void success(UUID playerUuid, String message);
        /** 发送可点击的授权链接。 */
        void link(UUID playerUuid, String url);
    }
}
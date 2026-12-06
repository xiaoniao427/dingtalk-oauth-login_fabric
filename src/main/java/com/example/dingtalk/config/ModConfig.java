package com.example.dingtalk.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 模组配置。文件位于 config/dingtalk-oauth-login.json。
 * ponytail: 手写 JSON 读写，不引 Cloth Config —— 字段少，一个类就够。
 */
public class ModConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // ponytail: 懒加载，避免类加载即触发 FabricLoader（自检/非 MC 环境也要能用）。
    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("dingtalk-oauth-login.json");
    }

    // 钉钉开放平台应用凭证
    public String clientId = "";
    public String clientSecret = "";

    // 回调中转 Worker（见 钉钉OAuth2授权登录_CloudflareWorker）
    public String workerUrl = "https://dingding.tzhd427.dpdns.org";
    public String workerApiKey = "";

    // 自定义提示文案
    public String promptTitle = "钉钉扫码登录";
    public String promptHint = "请在手机上使用钉钉扫码完成授权";
    public String promptSuccess = "授权成功！";
    public String promptFailed = "授权失败，请重试。";
    public String promptPending = "等待扫码中…";

    // 登录联动：未绑定玩家是否直接踢出
    public boolean kickUnbound = true;
    public String kickMessage = "请先在游戏内执行 /dingding bind 完成钉钉绑定。";

    public static ModConfig load() {
        Path file = file();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                ModConfig c = GSON.fromJson(r, ModConfig.class);
                if (c != null) return c;
            } catch (IOException e) {
                throw new RuntimeException("读取配置失败: " + file, e);
            }
        }
        ModConfig c = new ModConfig();
        c.save();
        return c;
    }

    public void save() {
        Path file = file();
        try (Writer w = Files.newBufferedWriter(file)) {
            GSON.toJson(this, w);
        } catch (IOException e) {
            throw new RuntimeException("写入配置失败: " + file, e);
        }
    }

    /** 缺少任一必填项即视为未配置，调用方应提示玩家先填配置。 */
    public boolean isComplete() {
        return notBlank(clientId) && notBlank(clientSecret)
                && notBlank(workerUrl) && notBlank(workerApiKey);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
package com.example.dingtalk;

import com.example.dingtalk.binding.BindingManager;
import com.example.dingtalk.binding.BindingStore;
import com.example.dingtalk.binding.FileBindingStore;
import com.example.dingtalk.command.DingdingCommand;
import com.example.dingtalk.config.ModConfig;
import com.example.dingtalk.mc.McNotifier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DingtalkOauthLogin implements ModInitializer {

    public static final String MOD_ID = "dingtalk-oauth-login";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** 全局配置，首次加载时从 config/dingtalk-oauth-login.json 读取。 */
    public static ModConfig config;

    private static final java.util.concurrent.atomic.AtomicReference<BindingManager> managerRef =
            new java.util.concurrent.atomic.AtomicReference<>();

    @Override
    public void onInitialize() {
        config = ModConfig.load();
        if (!config.isComplete()) {
            LOGGER.warn("配置不完整，请编辑 config/dingtalk-oauth-login.json 填写 clientId/clientSecret/workerUrl/workerApiKey");
        }

        // 文件持久化：config/dingtalk-bindings.json
        BindingStore store = new FileBindingStore();

        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            managerRef.set(new BindingManager(config, store, new McNotifier(s)));
            LOGGER.info("Dingtalk OAuth2 绑定管理器已就绪");
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            BindingManager manager = managerRef.getAndSet(null);
            if (manager != null) manager.shutdown();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                DingdingCommand.register(dispatcher));

        // 登录联动：未绑定玩家可配置踢出
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            if (!config.kickUnbound || !config.isComplete()) return;
            ServerPlayerEntity player = handler.getPlayer();
            if (!store.isBound(player.getUuid())) {
                // 延迟一拍再检查，给其他登录流程留出绑定窗口
                s.execute(() -> {
                    if (!store.isBound(player.getUuid())) {
                        handler.disconnect(Text.literal(config.kickMessage)
                                .formatted(Formatting.RED));
                    }
                });
            }
        });

        LOGGER.info("DingTalk OAuth2 Login 已加载");
    }

    public static BindingManager bindingManager() {
        BindingManager manager = managerRef.get();
        if (manager == null) throw new IllegalStateException("服务器尚未启动");
        return manager;
    }
}
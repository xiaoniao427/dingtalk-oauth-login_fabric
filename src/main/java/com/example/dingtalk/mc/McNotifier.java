package com.example.dingtalk.mc;

import com.example.dingtalk.DingtalkOauthLogin;
import com.example.dingtalk.binding.BindingManager.Notifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Style;
import net.minecraft.text.TextColor;
import net.minecraft.util.Formatting;

import java.net.URI;
import java.util.UUID;

/**
 * 把绑定提示发到对应玩家。
 *
 * 网络/轮询跑在后台线程，所有发送都切回 MC 主线程（ServerPlayerEntity 非线程安全）。
 * ponytail: 靠 server.getPlayerManager().getPlayer(uuid) 找在线玩家；
 * 若玩家已下线则丢弃 —— 绑定完成时若离线，下次登录由登录钩子提示。
 */
public class McNotifier implements Notifier {

    private final MinecraftServer server;

    public McNotifier(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public void info(UUID playerUuid, String message) {
        onMain(playerUuid, Text.literal(message).formatted(Formatting.GRAY));
    }

    @Override
    public void info(UUID playerUuid, String title, String message) {
        onMain(playerUuid, Text.empty()
                .append(Text.literal("[" + title + "] ").formatted(Formatting.GOLD))
                .append(Text.literal(message).formatted(Formatting.GRAY)));
    }

    @Override
    public void warn(UUID playerUuid, String message) {
        onMain(playerUuid, Text.literal(message).formatted(Formatting.RED));
    }

    @Override
    public void success(UUID playerUuid, String message) {
        onMain(playerUuid, Text.literal(message).formatted(Formatting.GREEN));
    }

    @Override
    public void link(UUID playerUuid, String url) {
        Text linkText = Text.literal("[点击打开授权页面]")
                .styled(style -> style
                        .withColor(TextColor.fromFormatting(Formatting.AQUA))
                        .withUnderline(true)
                        .withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))
                        .withHoverEvent(new HoverEvent.ShowText(Text.literal(url))));

        onMain(playerUuid, Text.empty()
                .append(Text.literal("[钉钉扫码登录] ").formatted(Formatting.GOLD))
                .append(Text.literal("请用手机扫码或 ").formatted(Formatting.YELLOW))
                .append(linkText)
                .append(Text.literal("（若已在浏览器打开，稍等片刻）").formatted(Formatting.YELLOW)));
    }

    private void onMain(UUID playerUuid, Text message) {
        server.execute(() -> {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerUuid);
            if (player != null) {
                player.sendMessage(message);
            } else {
                DingtalkOauthLogin.LOGGER.debug("玩家 {} 不在线，丢弃提示: {}", playerUuid, message.getString());
            }
        });
    }
}
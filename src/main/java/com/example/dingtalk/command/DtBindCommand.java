package com.example.dingtalk.command;

import com.example.dingtalk.DingtalkOauthLogin;
import com.example.dingtalk.binding.BindingManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * /dtbind —— 发起钉钉扫码绑定。
 * 已绑定玩家直接提示，避免重复走流程覆盖。
 */
public final class DtBindCommand {

    private DtBindCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("dtbind")
                .requires(src -> src.getEntity() instanceof ServerPlayerEntity)
                .executes(DtBindCommand::run));
    }

    private static int run(CommandContext<ServerCommandSource> ctx) {
        ServerPlayerEntity player = (ServerPlayerEntity) ctx.getSource().getEntity();
        BindingManager manager = DingtalkOauthLogin.bindingManager();

        if (manager.getStore().isBound(player.getUuid())) {
            player.sendMessage(Text.literal("你已经绑定过钉钉账号，无需重复绑定。")
                    .formatted(Formatting.YELLOW));
            return 1;
        }

        String token = manager.start(player.getUuid());
        if (token == null) {
            player.sendMessage(Text.literal("绑定发起失败，请联系服主查看配置。")
                    .formatted(Formatting.RED));
            return 0;
        }
        return 1;
    }
}
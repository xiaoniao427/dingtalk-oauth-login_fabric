package com.example.dingtalk.command;

import com.example.dingtalk.DingtalkOauthLogin;
import com.example.dingtalk.binding.BindingManager;
import com.example.dingtalk.binding.BindingStore;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.UUID;

/**
 * /dingding —— 钉钉绑定管理指令。
 *
 * 子指令：
 *   help    所有人，显示帮助
 *   bind    所有人，发起绑定流程（需玩家实体）
 *   query   OP level 2，查询玩家绑定
 *   unbind  OP level 2，解除玩家绑定
 *
 * ponytail: query/unbind 的 Tab 补全用 CommandSource.suggestMatching，
 * 只补在线玩家名；离线玩家需手动输入完整名。
 */
public final class DingdingCommand {

    private DingdingCommand() {}

    private static final SuggestionProvider<ServerCommandSource> ONLINE_PLAYERS =
            (ctx, builder) -> CommandSource.suggestMatching(
                    ctx.getSource().getServer().getPlayerManager().getPlayerList()
                            .stream().map(p -> p.getGameProfile().getName()),
                    builder);

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("dingding")
                .then(CommandManager.literal("help")
                        .executes(DingdingCommand::help))
                .then(CommandManager.literal("bind")
                        .requires(src -> src.getEntity() instanceof ServerPlayerEntity)
                        .executes(DingdingCommand::bind))
                .then(CommandManager.literal("query")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.argument("player", net.minecraft.command.argument.GameProfileArgumentType.gameProfile())
                                .suggests(ONLINE_PLAYERS)
                                .executes(DingdingCommand::query)))
                .then(CommandManager.literal("unbind")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.argument("player", net.minecraft.command.argument.GameProfileArgumentType.gameProfile())
                                .suggests(ONLINE_PLAYERS)
                                .executes(DingdingCommand::unbind))));
    }

    // ---------- help ----------

    private static int help(CommandContext<ServerCommandSource> ctx) {
        ServerCommandSource src = ctx.getSource();
        src.sendMessage(Text.literal("=== 钉钉绑定指令 ===").formatted(Formatting.GOLD));
        src.sendMessage(Text.literal("/dingding help").formatted(Formatting.YELLOW)
                .append(Text.literal(" — 显示本帮助").formatted(Formatting.GRAY)));
        src.sendMessage(Text.literal("/dingding bind").formatted(Formatting.YELLOW)
                .append(Text.literal(" — 发起钉钉扫码绑定").formatted(Formatting.GRAY)));
        if (src.hasPermissionLevel(2)) {
            src.sendMessage(Text.literal("/dingding query <玩家>").formatted(Formatting.YELLOW)
                    .append(Text.literal(" — 查询玩家绑定").formatted(Formatting.GRAY)));
            src.sendMessage(Text.literal("/dingding unbind <玩家>").formatted(Formatting.YELLOW)
                    .append(Text.literal(" — 解除玩家绑定").formatted(Formatting.GRAY)));
        }
        return 1;
    }

    // ---------- bind ----------

    private static int bind(CommandContext<ServerCommandSource> ctx) {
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

    // ---------- query ----------

    private static int query(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        var profiles = net.minecraft.command.argument.GameProfileArgumentType
                .getProfileArgument(ctx, "player");
        if (profiles.isEmpty()) {
            ctx.getSource().sendMessage(Text.literal("未找到该玩家。").formatted(Formatting.RED));
            return 0;
        }

        var profile = profiles.iterator().next();
        UUID uuid = profile.getId();
        String name = profile.getName();

        BindingStore store = DingtalkOauthLogin.bindingManager().getStore();
        String unionId = store.getUnionId(uuid);

        if (unionId == null) {
            ctx.getSource().sendMessage(Text.literal("玩家 " + name + " 未绑定钉钉账号。")
                    .formatted(Formatting.YELLOW));
        } else {
            ctx.getSource().sendMessage(Text.literal("玩家 " + name + " 绑定的钉钉 unionId: " + unionId)
                    .formatted(Formatting.GREEN));
        }
        return 1;
    }

    // ---------- unbind ----------

    private static int unbind(CommandContext<ServerCommandSource> ctx) throws CommandSyntaxException {
        var profiles = net.minecraft.command.argument.GameProfileArgumentType
                .getProfileArgument(ctx, "player");
        if (profiles.isEmpty()) {
            ctx.getSource().sendMessage(Text.literal("未找到该玩家。").formatted(Formatting.RED));
            return 0;
        }

        var profile = profiles.iterator().next();
        UUID uuid = profile.getId();
        String name = profile.getName();

        BindingStore store = DingtalkOauthLogin.bindingManager().getStore();

        if (!store.isBound(uuid)) {
            ctx.getSource().sendMessage(Text.literal("玩家 " + name + " 未绑定钉钉账号，无需解绑。")
                    .formatted(Formatting.YELLOW));
            return 0;
        }

        store.unbind(uuid);
        ctx.getSource().sendMessage(Text.literal("已解除玩家 " + name + " 的钉钉绑定。")
                .formatted(Formatting.GREEN));

        // 若玩家在线，通知其绑定已被解除
        ServerPlayerEntity target = ctx.getSource().getServer().getPlayerManager().getPlayer(uuid);
        if (target != null) {
            target.sendMessage(Text.literal("你的钉钉绑定已被管理员解除。").formatted(Formatting.RED));
        }
        return 1;
    }
}
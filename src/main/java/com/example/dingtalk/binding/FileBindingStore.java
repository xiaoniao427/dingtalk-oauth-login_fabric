package com.example.dingtalk.binding;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文件持久化绑定存储：config/dingtalk-bindings.json。
 * 与 {@link ModConfigHolder#configDir()} 保持一致，服务端 config 目录下。
 *
 * ponytail: JSON 文件 + 读时全量载入，不做增量合并；写用 tmp+move。
 * 单进程串行写（绑定流程很稀疏）够用；要跨进程再换 SQLite/DB。
 */
public class FileBindingStore implements BindingStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<UUID, String> bindings = new ConcurrentHashMap<>();

    /** 供生产使用，路径 = config/dingtalk-bindings.json。 */
    public FileBindingStore() {
        this(ModConfigHolder.configDir().resolve("dingtalk-bindings.json"));
    }

    /** 供自检注入路径，避免依赖 FabricLoader。 */
    public FileBindingStore(Path file) {
        this.file = file;
        load();
    }

    @Override
    public synchronized void bind(UUID playerUuid, String unionId) {
        bindings.put(playerUuid, unionId);
        save();
    }

    @Override
    public String getUnionId(UUID playerUuid) {
        return bindings.get(playerUuid);
    }

    private void load() {
        if (!Files.exists(file)) return;
        try (Reader r = Files.newBufferedReader(file)) {
            Map<String, String> raw = GSON.fromJson(r, Map.class);
            if (raw == null) return;
            raw.forEach((k, v) -> {
                try {
                    bindings.put(UUID.fromString(k), v);
                } catch (IllegalArgumentException badKey) {
                    System.err.println("[dingtalk-oauth-login] 忽略非法绑定 key: " + k);
                }
            });
        } catch (IOException | RuntimeException e) {
            // 损坏则从空开始，避免整个服务器起不来
            System.err.println("[dingtalk-oauth-login] 读取绑定文件失败，将使用空绑定: " + file + " : " + e);
            bindings.clear();
        }
    }

    private void save() {
        Path dir = file.getParent();
        try {
            if (dir != null) Files.createDirectories(dir);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp)) {
                GSON.toJson(bindings, w);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new RuntimeException("写入绑定文件失败: " + file, e);
        }
    }

    // 独立 holder，避免与 ModConfig 相互触发类加载。
    static class ModConfigHolder {
        static Path configDir() {
            return FabricLoader.getInstance().getConfigDir();
        }
    }
}
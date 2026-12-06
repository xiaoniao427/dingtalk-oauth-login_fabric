package com.example.dingtalk.binding;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * FileBindingStore 自检：写入 -> 新实例读取，验证持久化。
 * 运行：sh check.sh（或 gradle selfcheck）
 */
public class FileBindingStoreTest {

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempFile("dt-bindings", ".json");
        Files.delete(tmp);

        UUID player = UUID.randomUUID();
        FileBindingStore store = new FileBindingStore(tmp);
        check("initially unbound", !store.isBound(player));

        store.bind(player, "union-abc");
        check("bound in memory", "union-abc".equals(store.getUnionId(player)));

        FileBindingStore reopened = new FileBindingStore(tmp);
        check("persisted after reopen", "union-abc".equals(reopened.getUnionId(player)));
        check("file exists", Files.exists(tmp));

        // unbind 持久化
        reopened.unbind(player);
        check("unbound in memory", !reopened.isBound(player));
        FileBindingStore afterUnbind = new FileBindingStore(tmp);
        check("unbind persisted", !afterUnbind.isBound(player));

        // 模拟坏文件不炸服务器
        Files.writeString(tmp, "{not json");
        FileBindingStore broken = new FileBindingStore(tmp);
        check("corrupt file -> empty", !broken.isBound(player));

        Files.deleteIfExists(tmp);
        if (failed > 0) {
            System.out.println(failed + " FAILED");
            System.exit(1);
        }
        System.out.println("FileBindingStore self-check ok");
    }

    private static int failed = 0;

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
            System.out.println("FAIL " + name);
        }
    }
}
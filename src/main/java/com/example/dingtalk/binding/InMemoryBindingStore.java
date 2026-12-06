package com.example.dingtalk.binding;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 内存版绑定存储，仅供单机/测试。 */
public class InMemoryBindingStore implements BindingStore {

    private final Map<UUID, String> bindings = new ConcurrentHashMap<>();

    @Override
    public void bind(UUID playerUuid, String unionId) {
        bindings.put(playerUuid, unionId);
    }

    @Override
    public String getUnionId(UUID playerUuid) {
        return bindings.get(playerUuid);
    }

    @Override
    public void unbind(UUID playerUuid) {
        bindings.remove(playerUuid);
    }
}
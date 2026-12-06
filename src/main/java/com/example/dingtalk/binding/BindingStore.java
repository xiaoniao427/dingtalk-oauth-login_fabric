package com.example.dingtalk.binding;

import java.util.UUID;

/**
 * 绑定存储。默认内存实现，重启即失效 —— 生产请换成数据库/文件持久化。
 * ponytail: 接口只有一个 bind，持久化实现替换此类即可，不改调用方。
 */
public interface BindingStore {

    /** 建立玩家与钉钉 unionId 的绑定。 */
    void bind(UUID playerUuid, String unionId);

    /** 查玩家是否已绑定，返回 unionId；未绑定返回 null。 */
    String getUnionId(UUID playerUuid);

    /** 是否已绑定。 */
    default boolean isBound(UUID playerUuid) {
        return getUnionId(playerUuid) != null;
    }

    /** 解除绑定。 */
    void unbind(UUID playerUuid);
}
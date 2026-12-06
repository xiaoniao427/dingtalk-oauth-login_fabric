#!/bin/sh
# 本地自检：脱离 MC/Gradle，用 JDK + Gson 直接编译运行。
# 需要：Gson jar 在 /tmp/gson/gson.jar；FabricLoader stub 在 /tmp/stub。
# 缺少则自动下载/生成，无需手动准备。
P=$(cd "$(dirname "$0")" && pwd)

if [ ! -f /tmp/gson/gson.jar ]; then
  mkdir -p /tmp/gson
  curl -sSL -o /tmp/gson/gson.jar https://repo1.maven.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar
fi
if [ ! -f /tmp/stub/net/fabricmc/loader/api/FabricLoader.java ]; then
  mkdir -p /tmp/stub/net/fabricmc/loader/api
  cat > /tmp/stub/net/fabricmc/loader/api/FabricLoader.java <<'EOF'
package net.fabricmc.loader.api;

import java.nio.file.Path;

/** 仅用于脱离 MC 环境的本地自检编译，非项目代码。 */
public interface FabricLoader {
    static FabricLoader getInstance() {
        return () -> Path.of("build").resolve("tmp").resolve("config");
    }

    Path getConfigDir();
}
EOF
fi
CP=/tmp/gson/gson.jar
rm -rf /tmp/out; mkdir -p /tmp/out
javac -encoding UTF-8 -d /tmp/out -cp "$CP" \
  /tmp/stub/net/fabricmc/loader/api/FabricLoader.java \
  "$P"/src/main/java/com/example/dingtalk/config/ModConfig.java \
  "$P"/src/main/java/com/example/dingtalk/util/HttpUtil.java \
  "$P"/src/main/java/com/example/dingtalk/binding/BindingStore.java \
  "$P"/src/main/java/com/example/dingtalk/binding/InMemoryBindingStore.java \
  "$P"/src/main/java/com/example/dingtalk/binding/BindingManager.java \
  "$P"/src/main/java/com/example/dingtalk/binding/FileBindingStore.java \
  "$P"/src/test/java/com/example/dingtalk/util/HttpUtilTest.java \
  "$P"/src/test/java/com/example/dingtalk/binding/BindingManagerTest.java \
  "$P"/src/test/java/com/example/dingtalk/binding/FileBindingStoreTest.java
java -cp "/tmp/out:$CP" com.example.dingtalk.util.HttpUtilTest
echo "---"
java -cp "/tmp/out:$CP" com.example.dingtalk.binding.BindingManagerTest
echo "---"
java -cp "/tmp/out:$CP" com.example.dingtalk.binding.FileBindingStoreTest
echo "ALL OK"
# DingTalk OAuth2 Login

一个 Fabric 服务端模组，通过钉钉扫码 OAuth2 授权绑定 Minecraft 账号，将 `unionId` 落库到 `config/dingtalk-bindings.json`。

## 功能特性

- 钉钉扫码授权登录
- 自动绑定 Minecraft 账号与钉钉 `unionId`
- 绑定数据持久化到 JSON 文件
- 支持重复绑定检测与解绑
- 仅服务端运行，无需客户端安装

## 环境要求

| 组件 | 版本 |
|------|------|
| Minecraft | 1.21.10 |
| Fabric Loader | 0.16.14 |
| Fabric API | 0.138.4+1.21.10 |
| Java | 21 |

## 安装

1. 确保服务端已安装 [Fabric Loader](https://fabricmc.net/use/server/) 和 [Fabric API](https://modrinth.com/mod/fabric-api)
2. 将模组 JAR 文件放入 `mods/` 目录
3. 启动服务端，首次运行会自动生成配置文件

## 配置

编辑 `config/dingtalk-oauth-login.json`：

```json
{
  "appKey": "你的钉钉应用 AppKey",
  "appSecret": "你的钉钉应用 AppSecret",
  "bindExpireSeconds": 300,
  "pollIntervalSeconds": 5
}
```

### 钉钉开发者平台配置

1. 登录 [钉钉开发者后台](https://open-dev.dingtalk.com/)
2. 创建企业内部应用或第三方应用
3. 获取 `AppKey` 和 `AppSecret`
4. 配置回调域名（如使用 Worker 代理，填写 Worker 地址）

## 使用方法

### 玩家指令

| 指令 | 权限 | 说明 |
|------|------|------|
| `/dingding help` | 所有人 | 显示帮助信息 |
| `/dingding bind` | 所有人 | 生成钉钉授权链接，开始绑定流程 |
| `/dingding query <玩家名>` | OP (level 2) | 查询指定玩家的钉钉绑定状态 |
| `/dingding unbind <玩家名>` | OP (level 2) | 解除指定玩家的钉钉绑定 |

> `query` 和 `unbind` 支持在线玩家名 Tab 补全。

### 绑定流程

1. 玩家输入 `/dingding bind`
2. 系统生成钉钉授权链接（点击可打开网页）
3. 玩家使用钉钉 App 扫码并授权
4. 系统轮询获取授权结果
5. 绑定成功，`unionId` 与 MC 账号关联并保存

## 数据存储

绑定数据保存在 `config/dingtalk-bindings.json`：

```json
{
  "bindings": {
    "minecraft-uuid-1": "dingtalk-unionid-1",
    "minecraft-uuid-2": "dingtalk-unionid-2"
  }
}
```

## 构建

```bash
# 克隆项目
git clone <仓库地址>
cd dingtalk-oauth-login

# 构建（需要 JDK 21）
./gradlew build

# 输出文件
# build/libs/dingtalk-oauth-login-1.0.0.jar
```

## 开发

### 项目结构

```
src/main/java/com/example/dingtalk/
├── DingtalkOauthLogin.java      # 模组入口
├── config/ModConfig.java        # 配置管理
├── util/HttpUtil.java           # 钉钉 API 请求
├── binding/
│   ├── BindingStore.java        # 存储接口
│   ├── InMemoryBindingStore.java # 内存存储
│   ├── FileBindingStore.java    # 文件存储
│   └── BindingManager.java      # 绑定逻辑管理
├── mc/McNotifier.java           # MC 消息通知
└── command/DingdingCommand.java # /dingding 指令
```

### 自检

```bash
# 运行单元测试
./gradlew selfcheck

# 或单独运行
./gradlew selfcheck_HttpUtilTest
./gradlew selfcheck_BindingManagerTest
./gradlew selfcheck_FileBindingStoreTest
```

### 本地检查（无需 MC 环境）

```bash
chmod +x check.sh
./check.sh
```

## CI/CD

GitHub Actions 自动构建：

- 触发条件：push 到 `main` 分支、tag `v*`、PR
- 构建产物：`build/libs/*.jar`
- 自动运行自检任务

## 许可证

本项目采用 [GNU Affero General Public License v3.0](LICENSE)（AGPL-3.0）。

## 相关链接

- [Fabric 官方文档](https://fabricmc.net/wiki/)
- [钉钉开放平台](https://open.dingtalk.com/)

# 轻遇（Qingyu）

> 遇见同频的你

「轻遇」是一款干净、温暖、低噪音的中文优先 Android 社交 MVP，帮助用户基于个人偏好自然扩展社交圈，避免生硬的标签勾选与激进付费墙。

技术栈：**Kotlin · Jetpack Compose · Material 3 · Room · DataStore**

## 功能概览

1. **引导与 AI 对话画像**  
   本地昵称即可开始；3–5 轮自然语言对话生成可编辑「同频名片」。内置离线演示引擎，也可在设置中配置 OpenAI 兼容 LLM（Base URL / API Key / Model）。**仓库内从不硬编码 API Key。**

2. **今日推荐**  
   每日精选 3–5 张高匹配推荐卡：昵称、年龄/城市、简介、同频理由、破冰话题；支持「想认识 / 跳过」与刷新批次；互相关注后弹出温暖的配对对话框并直达聊天。

3. **聊天**  
   仅展示互相确认的配对；置顶破冰话题 + 一键发送；消息本地持久化；演示模式下模拟自然回复（配置 LLM 后走云端）；支持拉黑 / 举报并更新状态。

4. **我的**  
   查看/编辑同频名片、重新与 AI 对话更新偏好、城市/同城优先/年龄/性别硬性筛选、可选 AI 接口配置。

## 项目结构

```
app/src/main/java/com/qingyu/app/
  data/           # Room、DataStore、Repository、演示资料、本地/远程 AI
  domain/         # 模型、匹配打分与配对状态机（纯 Kotlin，可单测）
  ui/             # Compose 界面：引导、推荐、聊天、我的、主题
app/src/test/     # 匹配排序与配对状态单测
design/           # 应用图标源文件
```

## 环境要求

- JDK 17+
- Android SDK（compileSdk 35）
- 建议真机或模拟器 Android 8.0+（minSdk 26）

## 构建与安装

```bash
# 配置 SDK 路径（示例）
echo "sdk.dir=$ANDROID_HOME" > local.properties

# 单元测试
./gradlew testDebugUnitTest

# 编译 Debug APK
./gradlew assembleDebug

# APK 输出路径
# app/build/outputs/apk/debug/app-debug.apk

# 安装到已连接设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 可选：配置 LLM API

打开 App → **我的** → **可选：配置 AI 接口**：

| 字段 | 示例 |
|------|------|
| Base URL | `https://api.openai.com/v1` |
| API Key | 你的密钥（仅存本机） |
| Model | `gpt-4o-mini` |

留空即使用**本地演示模式**，无需网络即可完整体验引导、推荐与聊天。

## 设计说明

应用图标采用珊瑚桃 → 日出杏的暖色渐变与相遇弧线意象；界面使用暖米色背景、珊瑚色主强调、大圆角与充足留白，整体为简体中文。

## License

MIT（示例 MVP）

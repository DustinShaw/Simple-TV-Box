# 源失效应急手册（换源重发流程）

适用版本：`1.1.3-DustinShaw.5` 起的 CineTap（包名 `win.movie8.tv`）。
目标：内容源（订阅 / 插件 / API）失效时，用最小改动重新出包、覆盖安装到电视并发布 GitHub。

> 纪律：本文档与仓库不含任何签名密码、keystore 文件；keystore 只保存在构建机
> `C:\Users\PC2\android-build\simple-tv-box-release.jks`，请另行备份。
> 换源只改常量时**不要**改 `applicationId`、**不要**改签名配置，否则电视无法覆盖安装。

## 1. 先定位：是源失效还是网络问题

按顺序查，三步就能分清是哪一层：

| 层 | 检查命令 | 正常表现 | 失效表现 |
|---|---|---|---|
| 订阅 | `curl -i --max-time 10 http://www.xn--sss604efuw.net/tv` | HTTP 200，正文是 JSON 或图片字节（含 `********` 前缀的 Base64 负载） | 超时 / 404 / 502 / 403 / 证书错误 |
| 插件 | `curl -i --max-time 10 <订阅 JSON 里的 spider 字段去掉 ";md5;..." 后的 URL>` | HTTP 200，文件为 zip/jar（可由 `unzip -l` 验证） | 404 / 返回 HTML / MD5 不符 |
| 内置 API | `curl -i --max-time 10 "http://www.ghw9zwp5.com/api/mw-movie/anonymous/video/list?type1=1&pageNum=1&area=&year="` | HTTP 200，JSON 中 `code=200`（无签名时可能返回鉴权错误，只要不是域名级失败即可） | DNS NXDOMAIN / 连接失败 / 502 |
| 电视侧日志 | `adb -s 192.168.2.110:5555 logcat -d -t 500 \| grep -E "Movie8Wencai\|FATAL\|OutOfMemory"` | 无致命错误 | `request failed`、`Plugin initialization failed`、`Dynamic plugin unavailable` |

- **订阅挂了、插件已缓存**：应用仍可离线启动旧插件（`ensureReady()` 会吞掉刷新失败）；但冷装或清缓存后的设备必须修订阅。
- **只有内置 API 挂了、订阅与插件活着**：动态插件优先路径仍可用，可不急着重发。
- **订阅、插件、API 三者指向同一内容商，常一起换**：按下面第 2 节改常量。

## 2. 需要改的位置

以当前代码为准（行号可能随提交漂移，按常量名搜）：

| 文件 | 常量 | 当前值 | 何时修改 |
|---|---|---|---|
| `app/src/main/java/win/movie8/tv/DynamicWencaiSource.java:28` | `SUBSCRIPTION` | `http://www.xn--sss604efuw.net/tv` | 订阅地址（饭太硬.net）更换 |
| `app/src/main/java/win/movie8/tv/WencaiClient.java:31` | `BASE` | `http://www.ghw9zwp5.com` | 内置 API 的 HTTP 基址更换 |
| `app/src/main/java/win/movie8/tv/WencaiClient.java:32` | `HTTPS_BASE` | `https://www.ghw9zwp5.com` | 同上，HTTPS 基址 |
| `app/src/main/java/win/movie8/tv/WencaiClient.java:33` | `KEY` | 32 位十六进制串 | 内容商更换签名密钥 |
| `app/src/main/java/win/movie8/tv/WencaiClient.java:34` | `DEVICE_ID` | UUID | 内容商更换设备标识要求 |
| `DynamicWencaiSource.java:270` | `pluginFile()` 内 `wencai.jar` | 固定文件名 | 仅当必须同时保留旧插件时才改 |

补充说明：

- 订阅格式：纯 JSON 可直接解析；图片化订阅则以正则 `[A-Za-z0-9]{8}\*\*` 定位后取 Base64 负载解码（`decodeSubscription`）。新订阅若用新混淆格式，需改此方法，属于实质改动。
- 插件入口类：`com.github.catvod.spider.Init` / `InitOrigin` / `JpysGuard`，以及 `homeContent / homeVideoContent / categoryContent / detailContent / searchContent / playerContent` 方法名。上游换插件壳（类名变了）属于实质改动，需同步改 `loadPlugin()`。
- 分类标题映射（`readCategories`）认「电影 / 剧集|电视剧 / 综艺 / 动漫|动画」字样；源改名分类也要同步。

## 3. 版本号

编辑 `app/build.gradle`：

- `versionCode` 在当前值基础上 `+1`（`.5` 为 10，故下一版为 11）。
- `versionName` 末位 `+1`，保持格式 `1.1.3-DustinShaw.N`。

## 4. 构建与自检

在仓库根目录（Git Bash）：

```sh
export JAVA_HOME="C:/Users/PC2/android-build/jdk17/jdk-17.0.20.1+1"
export ANDROID_KEYSTORE_PATH="C:/Users/PC2/android-build/simple-tv-box-release.jks"
export ANDROID_KEYSTORE_PASSWORD="<keystore 密码>"
export ANDROID_KEY_ALIAS="simpletvbox"
export ANDROID_KEY_PASSWORD="<key 密码>"
./gradlew --no-daemon assembleRelease lintRelease 2>&1 | grep -E "BUILD|error:|FAILED"
```

自检项：

- 输出必须含 `BUILD SUCCESSFUL`。
- 资源键校验（PowerShell）：`tests/VerifyResources.ps1`，应输出 `PASS: 63 matching translation keys and placeholders`。
- 版本与标签核对：用 `aapt.exe dump badging app/build/outputs/apk/release/app-release.apk | head -3`，确认 `package`、`versionCode`、`versionName`。
- 导出交付包：`cp app/build/outputs/apk/release/app-release.apk ../tv-shots/CineTap-<versionName>.apk`。
- 签名核对：`apksigner verify --print-certs <apk>` 的 SHA-256 应为
  `6E:95:68:85:47:A0:C3:69:9E:37:31:35:FC:94:3D:8A:FC:F4:38:CA:BB:3E:E1:99:E5:72:0B:B5:B1:7A:17:3D`。

## 5. 安装到电视并快速验证

```sh
ADB="C:/Users/PC2/android-build/android-sdk/platform-tools/adb.exe"   # 或 Escrcpy 附带的 adb
MSYS_NO_PATHCONV=1 "$ADB" connect 192.168.2.110:5555
MSYS_NO_PATHCONV=1 "$ADB" -s 192.168.2.110:5555 install -r "C:/.../tv-shots/CineTap-<versionName>.apk"
```

> Git Bash 下必须加 `MSYS_NO_PATHCONV=1`，否则设备路径被转成 Windows 路径。

快速验证清单（每项至少跑一次）：

1. 应用详情页：`am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:win.movie8.tv`，确认名称「点映」与版本号。
2. 首页：冷启动后五个分类有真实海报，封面不是灰块。
3. 搜索：输入一个中文片名能出候选与结果（验证动态插件或兜底 API 任一路径）。
4. 播放：进入详情页预览自动播放；全屏正常；`Menu` 调出控制栏，「从头播放」可用。
5. 日志：`logcat -d -t 500 | grep -E "FATAL EXCEPTION|OutOfMemoryError|ANR in win.movie8"` 无输出。

## 6. 提交与发布 GitHub

```sh
git add -A app/src/main docs tv-shots 2>/dev/null; git add -A
git commit -m "Update source endpoints for <versionName>"
git tag -a v<versionName> HEAD -m "CineTap <versionName>"
git -c http.proxy=http://127.0.0.1:10808 push origin main v<versionName>
gh release create v<versionName> ../tv-shots/CineTap-<versionName>.apk \
  -R DustinShaw/Simple-TV-Box \
  --title "CineTap <versionName>" \
  --notes-file ../tv-shots/release-notes-<versionName>.md \
  --verify-tag
```

- GitHub 直连不稳，`git push` 需显式代理；`gh` 可用默认代理。
- Release 说明模板参考 `tv-shots/release-notes-1.1.3-DustinShaw.4.md` 与 `.5.md`：中文改动 → English summary → 版本与验证（含 versionName/versionCode、标签指向 commit、签名指纹、构建与真机结果、APK 字节数与 SHA256）→ 说明。
- 推送后核对：`gh release view <tag> -R DustinShaw/Simple-TV-Box --json isLatest,assets`，确认附件大小与本地一致。

## 7. 回滚

- 电视端：`adb install -r -d <上一版 APK>`（`-d` 允许降级且保留数据）；或直接卸载重装（会丢观看记录与搜索记录）。
- 代码端：`git revert <commit>` 后按第 3–6 节递增版本号重发，不要 `--force` 改写已发布标签。
- 历史包均留存在 `tv-shots/` 与 GitHub Releases，可直接取用。

## 8. 已知限制

- 本流程只能处理「地址 / 密钥 / 订阅 / 插件 URL」类变更；若上游改签名算法、换插件类名、改接口协议或加验证码，需改代码逻辑，不属于常量替换。
- 应用内无换源入口、无远程配置；每次换源都需重装一版 APK（且电视须能连上 adb）。
- 订阅走明文 HTTP、MD5 与订阅同响应，只能防传输损坏不能防篡改；如内容商提供 HTTPS 订阅，优先换成 HTTPS。

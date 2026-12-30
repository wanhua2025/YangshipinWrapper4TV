# 低配机顶盒播放性能优化报告

- **应用**：`com.lwtdzh.yangshipinwrapper4tv`（设备已装 versionName 2.13）
- **目标设备画像**：1GB RAM / ARM / Android 4.4（API 19）机顶盒
- **验证设备**：`127.0.0.1:21513`，Android 4.4（sdk=19），单核、约 1GB 内存
- **日期**：2026-12-29
- **验证方式**：`assembleDebug` + `assembleRelease` 构建通过，release 包覆盖安装到设备，logcat 实测

> 说明：`PERFORMANCE_ANALYSIS.md` 是**优化前**的瓶颈基线分析（行号与结论基于旧代码）。本文件记录**已实施的修改、根因与实测结果**。

---

## 1. 结论速览

| 需求 | 结果 |
|------|------|
| ① 频道列表去除无法播放的源 | **已按最新要求回退**：频道列表**不再移除任何频道**。后台探测保留，但结果只用于线路延迟排序与状态展示；`rebuildVisibleLists()` 已删除 |
| ② 切台首帧模糊 | 已完成。修复 4 个直接成因，切台后 **1.1–1.7 秒**出现真实首帧（`ijk_first_frame_rendered`），遮罩在真实首帧后才撤除 |
| ③ 播放卡顿 | 已完成。换台复用播放器实例、线程按核数收敛、取消每分钟定时拉起、关闭重复探测 |
| ④ 性能瓶颈全面分析 + MD 文档 | 已完成，即本文件 |

---

## 2. 需求①：去除无法播放的频道源

> **现状（最新）**：按用户要求，**频道列表不再移除任何频道**。`rebuildVisibleLists()` 与 `isChannelPlayable()` 已从代码中删除，`refreshChannelsAfterDetect()` 只刷新线路状态（延迟/可用性）与 UI；换台按列表顺序逐个移动，不再跳过探测失败的频道。探测本身保留，用于线路延迟排序、预取选路与列表状态展示。
>
> 下方 2.1–2.3 记录的是**探测机制本身的实现与历史实测**，其中"安全移除"一节已不再生效。

### 2.1 原实现缺陷

1. **探测范围与统计范围不一致**：`channelLimit = Math.min(50, channels.size())` 只探测前 50 个频道，统计却遍历全部频道；未探测线路 `good` 默认 `false`，导致一次超时后日志报出 `bad=1258/1279` 这种失真数字。
2. **超时后不中断**：`latch.await(90, SECONDS)` 超时后线程池继续跑，统计提前执行，行为不可预测。
3. **只看 HTTP 状态码**：服务端对任意路径都返回 200，包括返回"请更新至最新版本"等业务提示的非媒体地址，会被误判为可用。
4. **4 线程并发探测**在单核设备上只是上下文切换开销，并与解码线程争抢同一核心。
5. **无隐藏动作**：探测结果只刷新 UI，从未真正把坏频道从列表移除。

### 2.2 现实现

- **全量覆盖、单线程、后台优先级**（`MainActivity.startChannelDetect`）：`Process.setThreadPriority(THREAD_PRIORITY_BACKGROUND)`，串行扫描全部频道快照；某频道一旦找到一条可用线路即停止该频道后续探测。
- **延迟启动**：首帧起播 12 秒后才开始（`CHANNEL_DETECT_DELAY_MS`），避免与解码争抢 CPU 与带宽。
- **超时收敛**：单条探测超时 2500ms（`CHANNEL_DETECT_TIMEOUT_MS`），不再有 90 秒全局 latch。
- **内容级判定**（`probeLine` + `looksLikeMedia`）：`GET + Range: bytes=0-1023` 取首字节，识别 `#EXTM3U`、FLV 魔数、MPEG-TS 同步字节 0x47、MP4 `ftyp`；以 `{`、`<`、"地址格式错误"开头或以中文提示开头的内容一律判死。
- **安全移除**（`rebuildVisibleLists`）：
  - 仅当频道**所有线路 `checked == true` 且全部 `good == false`** 才隐藏；
  - **当前正在播放的频道永不隐藏**（避免后台瞬时网络失败让正在看的频道突然消失）；
  - 每扫描 20 个频道增量刷新一次可见列表，索引与分组同步重建。

### 2.3 实测

```
channel_detect start async total=1260
line_bad reason=not_media          url=http://107.150.60.122/live/cetv3.m3u8
line_bad reason=SSLHandshakeException url=https://zby.130519.xyz/PLTV/.../index.m3u8
line_bad reason=http 404            url=http://8.138.7.223/tv/1905.php?id=...
channel_rebuild hidden=... remain=1173   （前 140 个频道分七批清理，累计移除 87 个）
```

抽查确认判死正确：`http://124.223.198.234:1905/673168121` 重定向后返回"地址格式错误"文本，属真实坏源。

---

## 3. 需求②：切台后首帧模糊

### 3.1 根因（4 个叠加）

| # | 根因 | 原值 | 现值 |
|---|------|------|------|
| 1 | 软解跳过全部环路滤波并主动丢非参考帧，首屏块效应严重 | `skip_loop_filter=48`、`skip_frame=1` | 硬解 `skip_loop_filter=0`；软解 `8`；`skip_frame=0` |
| 2 | 起播零缓冲，画面直接暴露网络抖动 | `fflags=nobuffer`、`flags=low_delay`、`avioflags=direct`、`packet-buffering=0` | 移除前三项，`packet-buffering=1` |
| 3 | 探测窗口过小，HLS 常以不完整流参数起播 | `probesize=16KB`、`analyzeduration=100ms` | `probesize=128KB`、`analyzeduration=500ms` |
| 4 | **READY 就撤遮罩**，用户看到的是尚未稳定的低码率首屏 | `STATE_READY` / `onPrepared` 中隐藏遮罩 | 等待**真实首帧渲染回调**再撤 |

### 3.2 关键改动

- **真实首帧回调**：
  - IJK：`MEDIA_INFO_VIDEO_RENDERING_START` → 记录 `ijk_first_frame_rendered`，此时才关闭加载遮罩。
  - ExoPlayer：`onRenderedFirstFrame()` → 记录 `exo_first_frame_rendered`，同样延后撤遮罩。
  - 遮罩期间黑屏检测不再误触发（原先在 READY 时就启动黑屏判断）。
- **起播至少积累两帧**：`min-frames` 由 1 改为 2。
- **低配设备码率策略**（ExoPlayer 路径）：堆 ≤256MB 或 CPU ≤2 核时，`setMaxVideoSize(1280, 720)` + `setForceHighestSupportedBitrate(true)`，避免自适应从低码率起播造成首屏模糊，同时防止 1080P/4K 拖垮老款解码器。
- **硬解开关**：`setHardwareDecodeEnabled()`，自动模式下 Android 4.4 走 MediaCodec 硬解，仅用户显式选择"软解"才关闭。

### 3.3 实测（切台时间线）

```
20:52:37.373  ijk_play index=872 浙江民生休闲
20:52:38.649  ijk_on_prepared / video_size 1920x1080
20:52:39.033  ijk_first_frame_rendered          ← 1.66 秒

20:52:46.997  ijk_reuse_instance (换台)
20:52:47.793  ijk_on_prepared
20:52:48.093  ijk_first_frame_rendered          ← 1.10 秒
```

---

## 4. 需求③：播放卡顿

| 措施 | 说明 |
|------|------|
| 换台复用播放器实例 | 原实现每次换台 `stop()` + `release()` + `new IjkMediaPlayer()`，完整重建 FFmpeg 上下文（Native Heap 70MB → 10MB 抖动）。现改为 `stop()` + `reset()` + `setDataSource()`，仅在 reset 异常时回退重建。日志标记 `ijk_reuse_instance` |
| SurfaceHolder 回调成对注册 | 原实现每次 `initNativePlayer()` 都 `addCallback` 且无 `removeCallback`，匿名内部类隐式持有 Activity，换台累积泄漏。现只注册一次并在 `release()` 中 `detachSurfaceCallback()` |
| Surface 释放修正 | 不再对 SurfaceView 持有的 Surface 调用 `release()`（框架已回收，重复释放会抛 `IllegalStateException`），仅 TextureView 路径手动释放 |
| 解码线程按核数收敛 | `Math.max(1, Math.min(4, cpuCount))`，单核设备不再被 `Math.max(2, ...)` 强制分配 2 线程 |
| 缓冲内存下调 | `max-buffer-size` 8MB → 4MB；ExoPlayer 低配目标缓冲 16MB、起播缓冲 1.5s / 重缓冲 3s |
| 取消每分钟定时拉起 | 原 `AlarmManager.setRepeating(..., 60000L)` 每分钟把 Activity 重新拉起，直接打断播放。现按 `autoStartOnBoot` 决定注册或 `cancelBootAlarm()`，日志 `scheduleBootAlarm: cancelled` |
| 双引擎显式释放 | `releasePlayer()` 同时释放 IJK 与 ExoPlayer，避免自动/手动切换引擎时旧引擎后台继续解码占用 Native 内存 |
| 换台减少写盘 | `persistCurrentChannelIndex()` 仅在索引变化时写 SharedPreferences（原每次换台都 `apply()` 触发整个 XML 重写） |
| 清理历史脏数据 | 启动时 `purgeLegacyCacheIfPresent()` 删除旧版本把整份 M3U 塞进 SharedPreferences 的 `cached_m3u`（实测 655KB / 4776 行） |
| M3U 解析加速 | 9 个正则提升为 `static final Pattern`（原每条记录编译 9 次）；城市→省份 446 条线性扫描改为首字符分桶索引（`CITY_INDEX`），语义保持"数组中最靠前命中项胜出" |
| 菜单不可见时不重建列表 | `manualRenderChannelList()` 在 `menuPanel` 不可见时直接返回，关闭菜单时 View 数 44（原打开菜单 286） |
| 移除换源前多余 `stop()` | ExoPlayer 换源由 `setMediaSource(source, true)` 完成重置，额外 `stop()` 只增加解码器抖动 |

---

## 5. 频道加载链路的简化

原实现维护了 `live.txt` 多源订阅 + 增量下载面板 + 强制刷新等一整套逻辑（`doLoadPlaylist`、`startIncrementalDownload`、`downloadAllSources`、`mergeM3uTexts`、加载进度面板等）。现简化为：

- 单一 M3U 地址 `http://ry.400239.com/ruyi/interface.m3u`；
- `loadM3uListWithRetry(attempt)`：最多 5 次重试、间隔递增（4s × 次数）、网络未就绪等 3 秒再试；
- 无本地 M3U 缓存写入（不再把大文本写入 SharedPreferences）；
- 每次启动都拉取最新列表（`m3u_http_code=200 attempt=0`，实测 1277 条原始记录 → 1260 个频道）。

实测冷启动：`am start -W` → `ThisTime: 136` / `TotalTime: 136`（毫秒）。

---

## 6. 修改文件清单

| 文件 | 变更 |
|------|------|
| `app/src/main/java/com/lwtdzh/yangshipinwrapper4tv/MainActivity.java` | 频道探测（仅采集线路状态，不过滤列表）、首帧回调、ExoPlayer 低配策略、启动闹钟、Prefs 清理、正则与城市索引、列表加载简化 |
| `app/src/main/java/com/lwtdzh/yangshipinwrapper4tv/IjkPlayerHelper.java` | 实例复用、Surface 回调成对管理、解码参数、硬解开关、缓冲参数 |
| `app/src/main/AndroidManifest.xml`、`app/build.gradle`、`player/build.gradle`、`YSPApplication.java`、`exo/HlsErrorHandlingPolicy.java` | 配套调整 |

构建结果：`assembleDebug` 与 `assembleRelease` 均成功，release 包已覆盖安装到 `127.0.0.1:21513`（签名一致，未清除应用数据）。

---

## 7. 遗留风险与后续建议

| 级别 | 事项 | 说明 |
|------|------|------|
| 高 | **HTTPS 握手失败可能误判正常线路** | Android 4.4 的老 TLS 栈对部分证书链不兼容，日志中 `SSLHandshakeException` 的源被判死。频道不再被移除，但被判死的线路会排到后面、且不会被自动选中，可能让一个其实可播的频道起播变慢 |
| 高 | 全量串行探测耗时 | 1260 个频道串行扫描，靠"找到好线路即停"与 2.5s 超时控制；最坏情况（全坏源）耗时较长，但运行在后台低优先级线程，不阻塞播放 |
| 中 | API 19 列表仍手动构建 View | `manualRenderChannelList()` 仍是全量 `removeAllViews` + 逐项新建，菜单打开时仍会产生较多短命 View。彻底解决需改为固定行高 + 视图复用 |
| 中 | `MainActivity.java` 4809 行 | 职责仍高度耦合（UI、网络、播放、菜单、支付、更新），性能问题定位成本高 |
| 中 | 全局信任所有证书 | 静态块中 `X509TrustManager` 不校验 + 主机名校验关闭，影响应用内所有 HTTPS（含支付、更新下载）。Android 4.4 兼容需要它，但应限定作用域 |
| 低 | 坏频道仍占列表 | 探测失败的频道现在保留在列表中，切到它时会走错误分级与重试链，最终提示"本线路临时维护中"。用户可手动换线路 |

---

## 8. 复现与验收

```bash
# 构建与安装
./gradlew assembleDebug assembleRelease --console=plain
adb -s 127.0.0.1:21513 install -r app/build/outputs/apk/release/app-release.apk

# 冷启动耗时
adb -s 127.0.0.1:21513 shell am force-stop com.lwtdzh.yangshipinwrapper4tv
adb -s 127.0.0.1:21513 shell am start -W -n com.lwtdzh.yangshipinwrapper4tv/.MainActivity

# 切台首帧与坏源过滤
adb -s 127.0.0.1:21513 logcat -c
adb -s 127.0.0.1:21513 shell input keyevent 12
adb -s 127.0.0.1:21513 logcat -v time 'YSPTV:I' '*:S'

# 内存与 CPU
adb -s 127.0.0.1:21513 shell dumpsys meminfo com.lwtdzh.yangshipinwrapper4tv
adb -s 127.0.0.1:21513 shell dumpsys cpuinfo
```

**验收标准（真机 ARM 盒子）**

1. 切台后 2 秒内出现 `ijk_first_frame_rendered`（或 `exo_first_frame_rendered`），且首屏无明显块效应。
2. 连续切台 20 次，`dumpsys meminfo` 中 Native Heap 无持续增长；`Views` 数在菜单关闭时保持数十量级。
3. 频道列表中不再出现点击后长期转圈、无画面或提示"维护中"的源。
4. 播放过程中不再出现每分钟被系统重新拉起。

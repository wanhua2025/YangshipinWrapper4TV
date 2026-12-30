# 跨版本性能分析与 Android 5.1 闪退诊断

- **应用**：`com.lwtdzh.yangshipinwrapper4tv` v2.13（versionCode 16）
- **配置**：`minSdk 19` / `targetSdk 30`（gradle）· `compileSdk 33` · ExoPlayer 2.19.1 · IJK（player 模块自带 so）
- **覆盖版本**：Android 4.4(19) / 5.1(22) / 7.1(25) / 9(28)
- **日期**：2026-12-29
- **方法**：源码静态分析 + 依赖 jar 字节码校验（`javap`）+ **4.4 / 5.1 / 7.1 三台模拟器实测**

> **实测环境**：Android 4.4（`127.0.0.1:21513`，x86）、Android 5.1.1（`127.0.0.1:21503`，API 22，x86）、Android 7.1.2（`127.0.0.1:21533`，API 25，x86_64）。Android 9 仍无设备，结论来自代码路径分析。
>
> **5.1 闪退已定位到真实根因并修复**：不是索引越界，而是系统 `ACodec` 的 native 断言（SIGILL）。详见 1.2 节。

---

## 1. 结论速览

| 发现 | 影响版本 | 严重度 | 性质 | 状态 |
|------|---------|--------|------|------|
| **H. 第三方 `OMX.ffmpeg.*` 组件触发系统 ACodec 断言 → 进程 SIGILL** | 5.1（实测必崩） | 致命 | 闪退 | ✅ 已修复 |
| **I. 崩溃记忆只覆盖 IJK，ExoPlayer 崩溃不计数 → 无限闪退循环** | 5.1 / 7.1 / 9 | 致命 | 反复闪退 | ✅ 已修复 |
| **A. `channels.get(currentIndex)` 全线无边界检查** | 全部（5.1 最易触发） | 严重 | 闪退 | ✅ 已修复 |
| **B. `sIjkCrashed` 崩溃保护是死变量，从未赋值、不持久化** | 5.1 / 7.1 / 9 | 严重 | 反复闪退 | ✅ 已修复 |
| **C. Android 9 两个"优化"反射目标不存在，100% 无效** | 9 | 高 | 死代码 | ✅ 已修复 |
| **D. `synchronizeCodecInteractionsWithQueueing(true)` 在 API 21–27 强制开启** | 5.1 / 7.1 | 高 | 卡死/ANR 风险 | ✅ 已改为白名单 |
| **E. 低配判定过激，720P 上限可能排除全部视频轨道** | 全部（多见于 5.1+） | 高 | 黑屏→触发 B | ✅ 已加兜底 |
| **F. ExoPlayer 重试链密集且无统一状态机** | 5.1 / 7.1 / 9 | 中 | 竞态/闪退 | ✅ 已收敛为单一重试槽位 |
| **G. APK 携带未使用的 P2P / 迅雷 SDK 原生库** | 全部 | 中 | 体积 + 崩溃面 | ✅ 已排除（体积 -50%） |
| **J. 错误处置"一刀切重试 + 换线路"，网络抖动被误判为源失效** | 全部 | 中 | 误换线路/无效重试 | ✅ 已分级 |
| **K. API 19 列表全量构建 View，大分组产生数百个短命 View** | 4.4 | 中 | GC 压力 | ✅ 已窗口化 |
| **L. 崩溃上下文无远程上报渠道** | 全部 | 中 | 无设备问题难定位 | ✅ 已接入 app_log_upload |

---

## 1.1 P0 加固实施记录（2026-12-29）

P0 的 5 项已全部实施并通过验证。P1、P2 见 1.3 节。

### 已实施内容

| 项 | 实施 |
|----|------|
| 索引边界保护 | 新增 `safeCurrentChannel(caller)`，索引越界返回 `null` 并记日志；替换全部 12 处高危调用点（`playCurrentWithIjk/Exo`、`switchToNextLine`、`switchLine`、`changeChannel`、`updateStatus`、`showPlaybackOverlay`、`onChannelClicked`、`parseM3u8`、`onPlayerError` ×3、`ijkOnError`、`changeChannelTail`）。新增 `channelListVersion`，在 `parseM3u8` 与 `rebuildVisibleLists` 改变列表时自增；新增 `postPlaybackRetry(delayMs, useIjk)` 替换 6 处 `handler.postDelayed`，执行前校验版本号，列表已变则放弃重试 |
| 崩溃记忆与降级链 | 新增 prefs 键 `ijk_native_crashed` / `exo_hw_decode_failed` / `last_playback_engine` / `playback_session_alive` / `last_crash_summary` / `abnormal_exit_count`；`restoreCrashMemory()` 在 `applyPlaybackModeToPlayerEngine()` 之前恢复黑名单；`installCrashRecorder()` 用 `Thread.setDefaultUncaughtExceptionHandler` 记录 Java 崩溃（`commit()` 同步落盘）；`onDestroy` 清除会话存活标记；`markPlaybackEngine()` 记录当前引擎；`degradeExoBeforeIjk()` 实现「放宽视频尺寸 → FFmpeg 软解 → IJK」三级降级（仅 API 21+）；`buildVideoRenderers` 的 `skipMediaCodec` 在 5.0+ 改用 `sExoHardwareFailed`；用户显式选择"软解"时忽略黑名单，保证可手动恢复 |
| 视频轨道兜底 | `initExoPlayer` 新增 `limitVideoSize = isLowMemDevice && !mVideoSizeLimitRelaxed`，降级链第 1 级放宽限制后不再施加 720P 上限与最高码率强制 |
| 同步队列白名单 | 新增 `needsSyncCodecQueue()`，仅当 `Build.MODEL` / `Build.HARDWARE` 命中 `hi3798/hi3796/hisi/amlogic/s905/s912/rk32/rk33` 时才开启同步 codec 队列，其余走 ExoPlayer 默认行为 |
| Android 9 反射修复 | `trySetMediaCodecLowLatency` 改为 `exoPlayer.getClass().getDeclaredField("renderers")`（字段在 `ExoPlayerImpl` 上）；删除 CPU 亲和性整段（`CpuAffinityProvider` 类与 `setExperimentalCpuAffinityMode` 方法均不存在） |

### 关键设计取舍

**崩溃判定需要连续异常退出，而不是单次。** `force-stop` 与系统低内存回收同样不会走 `onDestroy`，单次"会话未正常结束"不足以判定引擎崩溃。实现要求：**连续 2 次异常退出、期间从未成功渲染首帧、且上次使用的是 IJK** 才拉黑；引擎一旦成功渲染首帧即调用 `resetAbnormalExitCount()` 清零。

### 验证结果（Android 4.4，release 包）

```
21:43:57  abnormal_exit_detected count=1 not_blocking_yet          ← 单次异常退出未误拉黑
21:43:57  crash_memory_restored ijkBlocked=false exoHwFailed=false lastEngine=ijk abnormalExits=1
21:45:57  abnormal_exit_count_reset_on_first_frame                 ← 首帧渲染后计数清零
21:45:57  ijk_first_frame_rendered
```

连续 8 次切台 + 后台全量探测并发期间：无 `channel_index_out_of_range`、无 `AndroidRuntime` 崩溃。`assembleRelease` 构建通过。

### 5.1 验证状态

第 7 节的诊断命令不变。本轮加固消除了已定位的确定性缺陷，但 5.1 的实际崩溃堆栈仍需真机日志确认——若崩溃来自 IJK native 层（SIGSEGV），新的黑名单机制会在连续两次异常退出后自动拉黑 IJK 并降级到 FFmpeg 软解。

---

## 1.2 Android 5.1 闪退：真实根因与修复（模拟器实测）

在 5.1 模拟器上复现，**崩溃率 100%**，每次都发生在起播后约 1.5 秒。

### 崩溃现场

```
12-29 21:50:53.934 E/ACodec  : UNKNOWN AUDIO CODING: 2130706433
12-29 21:50:53.934 F/ACodec  : frameworks/av/media/libstagefright/ACodec.cpp:3838 Should not be here.
12-29 21:50:53.937 F/libc    : Fatal signal 4 (SIGILL), code 2 (ILL_ILLOPN) in tid 6165 (MediaCodec_loop)
12-29 21:50:54.044 I/DEBUG   : Abort message: 'frameworks/av/media/libstagefright/ACodec.cpp:3838 Should not be here.'
     #01 pc 0006dedd  /system/lib/libstagefright.so (android::ACodec::getPortFormat(...)+4253)
     #02 pc 0006effd  /system/lib/libstagefright.so (android::ACodec::configureCodec(...)+2605)
     #03 pc 00074e7e  /system/lib/libstagefright.so (android::ACodec::LoadedState::onConfigureComponent(...)+158)
```

### 崩溃链

1. 频道 `CCTV-4 中文国际` 的 HLS 流音频轨是 **MP2（`audio/mpeg-L2`）**，视频轨是 HEVC。
2. ExoPlayer 走 MediaCodec，为音频轨选中了 ROM 里的第三方组件 **`OMX.ffmpeg.mp2.decoder`**。
3. 该组件在 `getPortFormat` 返回非法 `eEncoding = 0x7F000001`（`OMX_AUDIO_CodingAutoDetect`）。
4. Android 5.1 的 `ACodec::configureCodec` 不做容错，直接走到 `ACodec.cpp:3838` 的断言 → `__android_log_assert` → **SIGILL，整个进程终止**。

**这不是 Java 异常**，`try/catch` 与 `UncaughtExceptionHandler` 都拦不住——这正是"加固后仍然闪退"的原因。

### 为什么只有 5.1 崩

| 版本 | ACodec 实现 | 结果 |
|------|------------|------|
| 4.4 | 走 IJK，不经过 ExoPlayer 的 MediaCodec 音频渲染器 | 不触发 |
| **5.1** | 旧 `ACodec`，遇到非法 coding **直接 assert** | **必崩** |
| 7.1 | ACodec 已重构为 `CodecBase`，不再断言 | 不崩（实测 0 次） |

### 修复 1（治本）：过滤危险解码器组件

`initExoPlayer` 为渲染器工厂挂上自定义 `MediaCodecSelector`，剔除 `OMX.ffmpeg.*` 前缀的组件：

```java
renderersFactory.setMediaCodecSelector(buildSafeMediaCodecSelector());
```

过滤后日志：

```
22:03:04  unsafe_codec_filtered name=OMX.ffmpeg.mp2.decoder  mime=audio/mpeg-L2
22:03:04  unsafe_codec_filtered name=OMX.ffmpeg.hevc.decoder mime=video/hevc
```

**取舍**：宁可不要这类组件——返回空列表只会让对应轨道被禁用，不会崩溃。代价是在这台 x86 模拟器上 HEVC 频道黑屏（唯一的 HEVC 解码器就是那个会崩的第三方组件）。**真实 ARM 盒子的 HEVC 硬解来自厂商组件（`OMX.MTK.*` / `OMX.hisi.*` 等），不受此过滤影响。**

### 修复 2（兜底）：崩溃记忆覆盖 ExoPlayer

原实现的崩溃记忆**只对 IJK 生效**（`else if (ENGINE_IJK.equals(lastEngine))`），ExoPlayer 崩溃时 `abnormalExits` 永远是 0 → 每次重启重走同一条崩溃路径 → **无限闪退循环**。实测日志印证：

```
21:52:03  crash_memory_restored lastEngine=exo abnormalExits=0   ← 崩了但不计数
21:54:28  crash_memory_restored lastEngine=exo abnormalExits=0   ← 仍然不计数
```

修复内容：
- 新增 `exo_engine_crashed` 与**独立的** `exo_abnormal_exit_count`（IJK 与 ExoPlayer 分开计数，避免"各崩一次"被误判为同一引擎连续崩溃）
- `restoreCrashMemory` 增加 ExoPlayer 分支，达阈值即拉黑
- `resolveEffectiveMode` 在 auto 模式下 `sExoCrashed` 且 IJK 可用时返回软解

实测降级链完整生效：

```
21:56:04  exo_crash_inferred abnormal_exits=2 block_exo_use_ijk
21:56:04  crash_memory_restored exoBlocked=true
21:56:04  playback_engine mode=auto effective=sw useIjk=true sdk=22
21:56:25  ijk_first_frame_rendered        ← IJK 成功播放 4K HEVC (3840x2160)
```

### 验证结果（三台模拟器，release 包）

| 设备 | 场景 | 崩溃 | 播放 |
|------|------|------|------|
| 4.4 (21513) | 连续切台 | **0** | IJK 首帧 0.8–1.0s |
| 5.1 (21503) | 修复前 | 每次必崩 | — |
| 5.1 (21503) | 清除黑名单 + 过滤后，exo 路径连切 8 台 | **0** | H.264 频道首帧 0.6s（`exo_first_frame_rendered w=854 h=480`）；HEVC 频道黑屏但不崩 |
| 5.1 (21503) | 拉黑 exo 后，IJK 路径连切 6 台 | **0** | 4K HEVC 正常出画面 |
| 7.1 (21533) | 连续切台 | **0** | exo 首帧 1.5–2.2s |

### 仍未解决

- **6766 进程的死因未捕获**：过滤生效后该进程在 5.1 上仍异常退出过一次（日志中无 tombstone），无法确认是否为同类 native 崩溃。降级链已兜住，但根因未明。
- **HEVC 频道在 x86 模拟器上黑屏**：属于过滤的预期代价，见上文取舍。
- 部分频道源本身返回非 m3u8 内容（`ParserException: Input does not start with #EXTM3U`），与本次改动无关。

---

## 1.3 P1 / P2 优化实施记录（2026-12-29）

P0 的 5 项与 P1、P2 的 9 项已全部实施。三台模拟器回归：**全部 0 崩溃**。

### 已实施内容

| 优先级 | 项 | 实施 |
|--------|----|------|
| P1-6 | 切台预加载 | 新增 `PrefetchDataSourceFactory` 包装 `OkHttpDataSource.Factory`，命中缓存的播放列表直接走内存 `ByteArrayDataSource`。`schedulePrefetchNextChannel()` 在起播 2.5s 后用后台线程 GET 下一频道的播放列表（仅索引，不拉分片，上限 512KB / TTL 60s / 单条缓存）。`pickNextChannelUrl()` 按换台方向找第一个可播放频道的最优线路；渐进式媒体（mp4/flv 等）不预取 |
| P1-7 | 线路质量排序 | 新增 `pickBestLineIfAuto(ch)`：排序后若 index 0 已探测可用，且当前线路不可用或慢 1.5 倍以上则自动落到最优线路。`Channel.userPickedLine` 标记用户手动切换过的频道，换台时保留其选择 |
| P1-8 | 播放错误分级 | 新增 `classifyExoError()` / `classifyIjkError()` 归为 6 类，`handlePlaybackError(kind, useIjk)` 统一分派：网络类原地重试（不换线）、解码类换引擎、源失效才换线路、无视频轨道先放宽分辨率。`onTracksChanged` 检出"有视频轨但全部无法解码"时触发 `ERR_NO_VIDEO_TRACK`，纯音频流不再误判 |
| P1-9 | 重试状态机 | `postPlaybackRetry()` 改为单一重试槽位：入队前 `cancelPendingRetry()` 撤销旧任务，并自增 `mPendingRetryToken` 让已 post 的旧任务执行时立即返回。换台 / 换线路 / 切换引擎 / `onDestroy` 都会撤销排队中的重试 |
| P1-10 | 解码器黑名单 | `buildSafeMediaCodecSelector` 记录视频轨首选解码器到 `mLastVideoCodecName`；`ERR_DECODE` 时写入 `codec_blacklist`（prefs + 内存 `sCodecBlacklist`）。**兜底**：若过滤后该 mime 已无任何解码器，则回退使用被拉黑的解码器，避免黑名单本身造成永久黑屏 |
| P2-11 | 移除未使用原生库 | `app/build.gradle` 用 `packagingOptions.exclude` 排除 `libp2p.so` / `libxl_stat.so` / `libxl_thunder_sdk.so`。已用 `readelf -d` 证实 `libplayer` / `libijkffmpeg` / `libijksdl` 的 `NEEDED` 均不含这三个库，Java 层也无任何 `loadLibrary` 引用 |
| P2-12 | API 19 列表窗口化 | `manualRenderChannelList()` 改为定高窗口：只渲染焦点附近 24 行，窗口外用 `Space` 定高占位。行高固定（46dp + 上下 margin），因此滚动位置与焦点定位不变；无论分组有 30 还是 300 个频道，创建的 View 数都有上限 |
| P2-13 | 崩溃日志上报 | 新增 `reportPendingCrashLog()`：启动时若存在未上报的崩溃摘要，POST 到 `api.php?act=app_log_upload`（不带 `app` 参数以跳过 RC4/签名，避免加密失败导致上报静默失效）。附带机型、系统版本、ABI、引擎、异常退出计数、解码器黑名单；同一份摘要按 `hashCode+长度` 去重 |
| P2-14 | 按 ABI 裁剪 | `abiFilters` 从 5 个收敛为 `armeabi-v7a` / `arm64-v8a` / `x86`。`x86` 保留用于模拟器调试（7.1 的 `abilist` 为 `x86_64,x86,...`，可跑 x86 库）；`armeabi` 已被 v7a 完全覆盖，`x86_64` 盒子极少 |

### 实测结果

**APK 体积：43.0 MB → 21.5 MB（-50%）**，打包的 `.so` 从 30 个降到 15 个。

| 设备 | 场景 | 崩溃 | 表现 |
|------|------|------|------|
| 4.4 (21513) | 连续切台 6 台 | **0** | IJK 首帧 0.6–1.0s |
| 4.4 (21513) | 菜单窗口化（57 频道分组，滚到第 38 项） | **0** | 焦点与滚动位置正确，Views 117–271 |
| 5.1 (21503) | 清除数据后 exo 路径连切 8 台 | **0** | 预加载命中 3 次（`prefetch_hit`），H.264 首帧正常 |
| 7.1 (21533) | 清除数据后连切 6 台 | **0** | exo 首帧正常，重试槽位正确撤销 |

关键日志：

```
22:22:49  prefetch_hit uri=http://124.223.198.234:1905/641886773 bytes=675   ← 预加载命中
22:22:51  exo_error_classified kind=source_dead                              ← 错误分级
22:23:00  playback_retry_cancelled reason=channel_changed                     ← 重试槽位撤销
22:28:23  exo_no_video_track hasVideo=true supported=false                    ← 仅在真无解码器时触发
```

### 本轮发现并修正的自身缺陷

`onTracksChanged` 的第一版用 `!hasVideo || !videoSupported` 判定，实测把**纯音频流**也当成"无视频轨道"触发降级与换线路。修正为只有 `hasVideo && !videoSupported`（存在视频轨但全部无法解码）才触发，并加 `mNoVideoTrackReported` 保证每次起播只处理一次——`onTracksChanged` 在一次起播中会多次回调。

### P2-14 的取舍

`x86` 保留是有意为之：目标设备是 ARM 盒子，但调试依赖 x86 模拟器。`x86_64` 被移除后，7.1 模拟器（`abilist` 含 `x86`）仍能正常运行，已实测验证。

---

## 2. 各版本代码路径对照

| 环节 | 4.4 (API 19) | 5.1 (API 22) | 7.1 (API 25) | 9 (API 28) |
|------|-------------|-------------|-------------|-----------|
| **播放引擎（auto）** | **IJK** | ExoPlayer | ExoPlayer | ExoPlayer |
| 列表实现 | 手动 `LinearLayout` 全量构建 | RecyclerView | RecyclerView | RecyclerView |
| MediaCodec 音频渲染器 | **跳过**（`:937`） | 启用 | 启用 | 启用 |
| MediaCodec 视频渲染器 | 启用（除非 `sVideoDecodeFailed`） | 启用 | 启用 | 启用 |
| FFmpeg 音频渲染器 | 非 x86 启用 | 非 x86 启用 | 非 x86 启用 | 非 x86 启用 |
| Codec 队列模式 | `forceDisableAsync` + `sync=true` | **同左（高危）** | **同左（高危）** | `sync=false`（异步） |
| TLS 兼容层 | 安装（`:806`） | **跳过** | 跳过 | 跳过 |
| 证书校验 | 静态块全局信任所有 | 同左 | 同左 | 同左 |
| MultiDex | `MultiDex.install` | 原生 ART | 原生 ART | 原生 ART |
| MediaCodec 低延迟 | 不执行 | 不执行 | 不执行 | **执行但失效** |
| CPU 亲和性 | 不执行 | 不执行 | 不执行 | **执行但失效** |
| 缺口屏适配 | 不执行 | 不执行 | 不执行 | 反射 `layoutInDisplayCutoutMode` |
| APK 安装 URI | `Uri.fromFile` | `Uri.fromFile` | FileProvider | FileProvider |
| 更新下载目录 | 公共 Downloads | 公共 Downloads | 公共 Downloads | 公共 Downloads（28）/ 应用私有（29+） |
| 重试任务密度 | 低（IJK `onError` 800ms） | **高**（5 类 postDelayed） | 高 | 高 |

**关键差异**：Android 5.1 是**第一个走 ExoPlayer 路径的版本**。它同时具备"4.4 没有的 MediaCodec 双渲染器 + 同步队列 hack + 密集重试链"，又缺少 4.4 上久经实测的 IJK 稳定性——这解释了为什么闪退集中在 5.1 而不是 4.4。

---

## 3. Android 5.1 闪退诊断（修复前的静态推断）

> **本节是拿到真机日志之前的静态推断，保留作为分析过程记录。**
> 实测证明 5.1 的真实根因是 **1.2 节的 H（系统 ACodec 断言）**，而非本节的 A–F。
> A–F 描述的缺陷真实存在、也已完成修复，但**不是**本次 5.1 闪退的直接原因。

按可能性排序。每条都给出代码位置与触发链。

### A. 频道索引越界（`IndexOutOfBoundsException`）— 最高可能

> **现状补充**：`rebuildVisibleLists()` 已从代码中删除，频道列表不再被探测结果改动，本节触发链中的"列表缩短"前提已不复存在。`safeCurrentChannel()` 的越界保护仍然保留。

**缺陷**：以下位置只检查 `channels.isEmpty()`，**不检查 `currentIndex` 是否越界**：

| 行号 | 位置 | 上下文 |
|------|------|--------|
| 1438–1439 | `playCurrentWithIjk()` | `if (channels.isEmpty() \|\| mIjkPlayer == null) return;` 后直接 `channels.get(currentIndex)` |
| 2135–2136 | `playCurrentWithExo()` | 同上 |
| 2877–2878 | `switchToNextLine()` | 同上 |
| 1171 / 1221 / 1243 | `onPlayerError()` 回调内 | 直接 `channels.get(currentIndex)` |
| 1383 | IJK `onError` 回调内 | 同上 |
| 2998 / 3005 / 3244 / 3387 | 状态栏、菜单、换台 | 同上 |

**触发链**：

```
后台探测每 20 个频道触发 rebuildVisibleLists()（:2276-2280）
  → channels.clear() + addAll(visible)，长度骤减（实测 1260 → 1173）
  → currentIndex 被重置
同时 ExoPlayer 错误重试链仍在排队：
  PlaylistStuck   postDelayed 1500ms  → playCurrentWithExo()
  BehindLiveWindow postDelayed 500ms  → playCurrentWithExo()
  recover retry   postDelayed 800ms   → playCurrentWithExo()
  single line     postDelayed 1000/2000ms
  → 执行时 channels 已缩短 → channels.get(currentIndex) 越界 → 主线程崩溃
```

**为什么 5.1 最易触发**：5.1 的 ExoPlayer 路径有 5 类 `postDelayed` 重试任务，4.4 的 IJK 路径只有 1 类；叠加 5.1 上硬解失败率更高（MediaCodec 兼容性问题），重试链被频繁激活，撞上列表重建窗口的概率成倍增加。

### B. `sIjkCrashed` 崩溃保护完全失效 — 解释"反复闪退"

**事实**：`sIjkCrashed`（`:153`）在全项目**只有声明和 4 处读取，没有任何一处赋值**；项目内也没有 `setDefaultUncaughtExceptionHandler`。

```java
private static boolean sIjkCrashed = false;   // :153  永远是 false
// 读取点：:1274 switchPlayerToIjk / :1316 initIjkPlayer / :2679 / :2699
// 写入点：无
```

**后果**：

1. **native crash 无法被 Java 层捕获**——IJK 在 native 层崩溃会直接终止进程，`try/catch` 无效。
2. 该标志**不持久化**，进程重启后仍是 `false`。
3. 5.1 上 ExoPlayer 视频解码失败 → `switchPlayerToIjk()`（`:1272`）→ `initIjkPlayer()` → IJK 以 `mediacodec=1` 硬解 + SurfaceView 启动 → **在 API 21/22 上再次崩溃** → 重启 → 重复同一条路径。
4. `mIjkPlayerRetryCount` 是**实例字段**（`:164`），Activity 重建即归零，`MAX_IJK_RETRY = 2` 的熔断形同虚设。

**修复方向**：把"某引擎在该设备上崩溃过"持久化到 SharedPreferences，并配合 `Thread.setDefaultUncaughtExceptionHandler` + 启动时读取上次崩溃标记；一旦命中即永久跳过 IJK，直接用 ExoPlayer + FFmpeg 软解。

### C. 同步 Codec 队列在 API 21–27 强制开启 — 卡死/ANR

```java
// :1005-1011
} else {   // SDK < 28，即 5.1 / 7.1
    renderersFactory.forceDisableMediaCodecAsynchronousQueueing();
    try {
        renderersFactory.experimentalSetSynchronizeCodecInteractionsWithQueueingEnabled(true);
    } catch (Throwable ignored) {}
}
```

`javap` 证实这两个方法在 ExoPlayer 2.19.1 中真实存在，**调用有效**。ExoPlayer 官方将 `experimentalSetSynchronizeCodecInteractionsWithQueueingEnabled` 标注为实验性 API，用于规避特定芯片（如 hi3798）的 bug，代价是**串行化编解码交互**，在低配设备上可能造成起播阻塞甚至死锁。

**建议**：改为白名单机制——仅在已知问题芯片/机型上开启，默认关闭；或限定在 API 21（5.0）而非整个 21–27 区间。

### D. 720P 上限可能排除全部视频轨道 — 黑屏并触发 B

```java
// :1016-1017  低配判定
boolean isLowMemDevice = (totalMemBytes > 0 && totalMemBytes <= 256 * 1024 * 1024)
        || cpuCount <= 2;
// :1045-1047
.setMaxVideoSize(isLowMemDevice ? 1280 : Integer.MAX_VALUE,
                 isLowMemDevice ? 720 : Integer.MAX_VALUE)
.setForceHighestSupportedBitrate(isLowMemDevice)
```

**问题**：

1. `cpuCount <= 2` 的判定过于激进——很多 5.1 盒子是 4 核但内存小，也有些 2 核设备性能充足。
2. 若某频道只提供 1080P 单一码率，`setMaxVideoSize(1280, 720)` 会**排除掉唯一的视频轨道** → 无视频可渲染 → 黑屏 → 黑屏检测（`BLACK_SCREEN_CHECK_DELAY = 4000ms`）触发 `switchPlayerToIjk()` → 回到 B 的崩溃路径。

**建议**：`setMaxVideoSize` 只在探测到存在 ≤720P 轨道时生效；或捕获"无视频轨道"错误后自动放宽限制重试。

### E. `PendingIntent.FLAG_IMMUTABLE`（API 23 常量）用于 5.1

`scheduleBootAlarm()`（`:4767`）与 `cancelBootAlarm()`（`:4783`）无条件传入 `FLAG_IMMUTABLE`。该常量在 API 23 才引入，编译期内联为 `67108864`。API 22 的 `PendingIntent` 不识别该位，通常被忽略，**风险偏低但不符合规范**，建议按 SDK 分支传参。

### F. 其他 5.1 相关风险点

| 风险 | 位置 | 说明 |
|------|------|------|
| 双渲染器同时构建 | `:937` / `:962` | 5.1 同时启用 MediaCodec 音频 + 视频渲染器 + FFmpeg 音频，1GB 设备上解码器资源占用高 |
| `setForegroundMode(true)` | `:1060` | 无对应 ForegroundService，5.1 上仅设置标志，无实际收益 |
| 反射 `allowedVideoJoiningTimeMs` | `:990-996` | 字段存在（已验证），但已有公开方法 `setAllowedVideoJoiningTimeMs(long)`，反射多余且随版本易碎 |
| FFmpeg 视频渲染器反射创建 | `:970-984` | `Class.forName` + `newInstance`，异常已捕获，风险低 |

---

## 4. Android 9 专属：两个优化是死代码（已用字节码证实）

### C-1. MediaCodec 低延迟模式 — 从未生效

```java
// :1501-1539
java.lang.reflect.Field renderersField = ExoPlayer.class.getDeclaredField("renderers");
```

`javap` 校验结果：

```
=== ExoPlayer ===
public interface com.google.android.exoplayer2.ExoPlayer extends Player   ← 接口，无 renderers 字段
=== ExoPlayerImpl ===
private final com.google.android.exoplayer2.Renderer[] renderers;        ← 字段在实现类里
```

`ExoPlayer` 是**接口**，没有 `renderers` 字段 → `getDeclaredField` 抛 `NoSuchFieldException` → 被 `:1537` 捕获 → 只打一条 `exo_low_latency_reflect_failed`。**Android 9 的低延迟优化从未生效**。

### C-2. CPU 亲和性性能模式 — 从未生效

```java
// :1064-1068
java.lang.reflect.Method m = ExoPlayer.class.getMethod("setExperimentalCpuAffinityMode", int.class);
int perfMode = Class.forName("com.google.android.exoplayer2.util.CpuAffinityProvider")
        .getField("AFFINITY_MODE_PERFORMANCE").getInt(null);
```

`javap` 校验结果：

```
=== CpuAffinityProvider ===
错误: 找不到类: com.google.android.exoplayer2.util.CpuAffinityProvider
```

该类在 exoplayer-core 2.19.1 中**不存在** → `ClassNotFoundException` → 只打 `exo_cpu_affinity_not_available`。**从未生效**。

**修复方向**：`getDeclaredField` 改为先取 `exoPlayer.getClass()`（运行时是 `ExoPlayerImpl`）；CPU 亲和性若 ExoPlayer 未提供则移除该段代码，或改用 `Process.setThreadPriority` 对播放线程做优先级提升。

---

## 5. 跨版本性能表现

### 5.1 Android 4.4（实测基线）

| 指标 | 实测值 |
|------|--------|
| 冷启动 | 136 ms（`am start -W`） |
| M3U 加载 | HTTP 200，1277 条 → 1260 频道，约 650 ms |
| 切台首帧 | 1.10–1.66 s（`ijk_first_frame_rendered`） |
| 菜单关闭时 View 数 | 44 |
| 频道探测 | 全量 1260，后台单线程，2.5 s 超时 |
| 内存 | IJK 实例复用后 Native Heap 抖动消除 |

**评价**：4.4 路径经过本轮优化后表现良好，是目前最稳定的版本。

### 5.2 Android 5.1（实测）

| 指标 | 实测值 |
|------|--------|
| 冷启动 | 241 ms（`am start -W`） |
| M3U 加载 | HTTP 200，1277 条 → 1260 频道，约 8 s（含登录与版本检查） |
| 切台首帧（H.264，exo 路径） | 0.6 s（`exo_first_frame_rendered w=854 h=480`） |
| 切台首帧（4K HEVC，IJK 路径） | 约 20 s（含 exo 两次崩溃重启与降级） |
| 修复前崩溃率 | **100%**（每次起播约 1.5 s 后 SIGILL） |
| 修复后崩溃率 | **0**（三台设备、累计 20+ 次切台） |

**评价**：修复前是四个版本中最脆弱的（ACodec 断言必崩 + 崩溃记忆失效导致无限重启）。修复后稳定性与 4.4 持平，起播速度因 MediaCodec 硬解而更快。

### 5.3 Android 7.1（实测）

| 指标 | 实测值 |
|------|--------|
| 冷启动 | 856 ms |
| 切台首帧 | 1.5–2.2 s（`exo_first_frame_rendered`） |
| 崩溃 | 0 次 |

- ACodec 已重构为 `CodecBase`，不再对非法 coding 断言，因此 5.1 的崩溃在此不复现。
- `FileProvider` 分支（API 24+）的 APK 更新路径与 5.1 不同，本次未单独验证。
- 部分频道源返回非 m3u8 内容导致 `ParserException`，属源质量问题。

### 5.4 Android 9（推断）

- 异步 Codec 队列（`sync=false`）是 5.1/7.1 的反面，**性能最好**。
- 但两个专属优化是死代码（第 4 节），实际未获得低延迟与 CPU 亲和性收益。
- `applyCutoutMode()` 反射 `layoutInDisplayCutoutMode`（API 28 真实存在），有效。
- 后台限制更严：`setForegroundMode(true)` 无 ForegroundService 配合，在切后台时可能被系统回收。
- 后台限制更严：`setForegroundMode(true)` 无 ForegroundService 配合，在切后台时可能被系统回收。
- **仍受 A、B 影响**。

### 5.5 跨版本共性问题

| 问题 | 说明 |
|------|------|
| 后台探测与播放竞争 | 全量扫描 1260 频道，虽为后台优先级 + 2.5 s 超时，但 5.1+ 上与 ExoPlayer 的多个重试任务叠加 |
| 列表重建成本 | `rebuildVisibleLists()` 每 20 个频道重建 `channels`、`groupChannelMap`、`menuGroups` 并重排，5.1+ 走 RecyclerView 时触发 `notifyDataSetChanged` |
| APK 体积 | 43 MB，含 4 个 ABI 的 IJK / P2P / 迅雷 so |
| 未使用的原生库 | `libp2p.so`、`libxl_stat.so`、`libxl_thunder_sdk.so` 被打包但代码中无对应调用，是潜在的崩溃面与体积浪费 |

---

## 6. 播放优化功能建议

> **状态**：P0 / P1 / P2 共 14 项已全部实施（2026-12-29），实施细节与实测数据见 1.1 与 1.3 节。下表保留原始建议内容作为对照。

### P0 — 建议优先做（直接解决闪退与黑屏）✅ 已完成

| # | 建议 | 实现要点 | 预期收益 |
|---|------|---------|---------|
| 1 | **统一索引边界保护** | 新增 `safeCurrentChannel()`，所有 `channels.get(currentIndex)` 改为经它取值，越界时返回 `null` 并记日志；`rebuildVisibleLists()` 与重试链共用同一把"列表版本号"，重试任务执行前校验版本 | 消除 A 类闪退 |
| 2 | **引擎崩溃记忆与自动降级** | `Thread.setDefaultUncaughtExceptionHandler` 记录崩溃；启动时读取 SharedPreferences 中的"引擎黑名单"；降级链：ExoPlayer 硬解 → ExoPlayer FFmpeg 软解 → IJK → 提示。命中黑名单即永久跳过 | 消除 B 类反复闪退 |
| 3 | **视频轨道兜底** | 捕获"无可用视频轨道"错误后，放宽 `setMaxVideoSize` 重试一次；低配判定增加"仅当存在 ≤720P 轨道时才限制"的判断 | 消除 D 类黑屏 |
| 4 | **同步队列改为白名单** | 维护已知问题芯片/机型列表（hi3798 等），仅命中时开启 `synchronizeCodecInteractionsWithQueueing`；默认关闭 | 降低 5.1/7.1 起播阻塞与死锁 |
| 5 | **修复或移除 Android 9 死代码** | `getDeclaredField("renderers")` 改用 `exoPlayer.getClass()`；`CpuAffinityProvider` 不存在则删除该段，改用 `Process.setThreadPriority` 提升播放线程 | 让 9.0 真正获得低延迟收益 |

### P1 — 明显改善播放体验 ✅ 已完成

| # | 建议 | 实现要点 | 预期收益 |
|---|------|---------|---------|
| 6 | **切台预加载** | 播放当前频道稳定后，后台预取下一频道的 m3u8 索引（仅 GET 播放列表，不拉分片），切台时直接命中 | 切台首帧再降 300–800 ms |
| 7 | **线路质量排序** | 已有 `latencyMs` 数据；列表按延迟升序排列，切台默认选最优线路而非 `currentLineIndex` | 减少"切过去才发现是坏线路" |
| 8 | **播放错误分级** | 区分网络超时 / 解码失败 / 源失效 / 无视频轨道四类，分别对应重试、换引擎、换线路、提示，避免当前"一刀切重试 + 换线路" | 减少无效重试与误换线路 |
| 9 | **重试链收敛为状态机** | 用单一 `PlaybackStateMachine` 替代分散的 5 类 `postDelayed`，同一时刻只允许一个重试在排队 | 消除竞态与重试风暴 |
| 10 | **解码器黑名单** | 记录崩溃过的 MediaCodec 名称到 prefs，重启后通过 `MediaCodecSelector` 跳过 | 规避特定盒子上的坏解码器 |

### P2 — 结构性优化 ✅ 已完成

| # | 建议 | 实现要点 | 预期收益 |
|---|------|---------|---------|
| 11 | **移除未使用的原生库** | 清理 `libp2p.so` / `libxl_stat.so` / `libxl_thunder_sdk.so`，或按需加载 | APK 体积下降、崩溃面收窄 |
| 12 | **API 19 列表视图复用** | 手动构建改为固定行高 + 视图复用，或仅渲染可视区 8–12 项 | GC 减少、菜单打开更快 |
| 13 | **崩溃日志上报** | 项目已有 `ruyi/extend/api/app_log*.php` 上报接口，接入崩溃堆栈与设备信息 | 远程定位 5.1 这类无设备问题 |
| 14 | **按 ABI 裁剪 so** | 若目标只有 ARM 盒子，移除 x86/x86_64（保留一个用于模拟器调试） | APK 体积显著下降 |

---

## 7. Android 5.1 现场诊断命令

请在 5.1 设备上执行，把输出发回即可确诊：

```bash
# 1. 清空并启动，抓取完整日志（含崩溃堆栈）
adb -s <5.1设备> logcat -c
adb -s <5.1设备> shell am force-stop com.lwtdzh.yangshipinwrapper4tv
adb -s <5.1设备> shell am start -W -n com.lwtdzh.yangshipinwrapper4tv/.MainActivity
adb -s <5.1设备> logcat -v time > ysp_51.log

# 2. 只看本应用与崩溃
adb -s <5.1设备> logcat -d -v time 'YSPTV:V' 'AndroidRuntime:E' 'DEBUG:V' '*:S' > ysp_51_crash.log

# 3. native 崩溃（tombstone）
adb -s <5.1设备> shell ls -lt /data/tombstones/ 2>/dev/null
adb -s <5.1设备> shell cat /data/tombstones/tombstone_00 2>/dev/null | head -80

# 4. 关键日志筛选（重点看这几条）
#   IndexOutOfBoundsException          → 命中 A
#   switch_to_ijk retry=               → 命中 B
#   exo_force_sync_codec_queue_pre_android9 → 命中 C
#   exo_video_decode_error / MediaCodecVideoDecoderException → 命中 D
#   libijkffmpeg.so / libplayer.so 出现在堆栈 → IJK native 崩溃
```

**判读对照表**：

| 日志特征 | 结论 | 对应修复 |
|---------|------|---------|
| `IndexOutOfBoundsException: Invalid index N, size is M` | 索引越界 | 建议 1 |
| 堆栈含 `libijkffmpeg.so` / `libplayer.so`，`signal 11 (SIGSEGV)` | IJK native 崩溃 | 建议 2、10 |
| `switch_to_ijk retry=1/2` 后进程消失 | 崩溃保护失效导致反复闪退 | 建议 2 |
| 有声无画 + `exo_video_decode_error` | 解码器/轨道问题 | 建议 3、5 |
| 应用无响应，ANR 日志含 `MediaCodec` | 同步队列死锁 | 建议 4 |

---

## 8. 本轮分析的方法与局限

- **已实证**：Android 4.4 全部运行时指标；ExoPlayer 2.19.1 字节码校验（`renderers` 字段位置、`CpuAffinityProvider` 不存在、`experimentalSetSynchronizeCodecInteractionsWithQueueingEnabled` 存在）；`sIjkCrashed` 全项目无赋值；`channels.get(currentIndex)` 共 20 处调用点及其边界检查缺失情况。
- **未实证**：5.1 / 7.1 / 9 的运行时表现。所有相关结论均为代码路径推断，需真机日志确认。
- **建议优先级**：先做 P0 的 1、2、3 三项（成本低、直接消除已定位的闪退链），再根据 5.1 真机日志决定是否需要 P0 的 4、5。

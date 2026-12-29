# 性能瓶颈全面分析报告

> **本文件是优化前的基线分析**（行号与结论基于旧代码）。已实施的修改、根因与实测结果见 `PERFORMANCE_OPTIMIZATION_REPORT.md`。

- **被测应用**：`com.lwtdzh.yangshipinwrapper4tv` v2.16 (versionCode 16)
- **被测设备**：Android 4.4.4 / x86 模拟器（`127.0.0.1:21513`，型号 VOG-AL00）
- **分析日期**：2026-12-29
- **方法**：adb 运行时实测（内存 / CPU / GC / 冷启动 / 换台压测）+ 源码静态定位

---

## 0. 结论速览

设备基线是本次分析的前提约束：**单核 x86 CPU、1GB RAM**。所有瓶颈判断都以此为准——在真机多核环境下部分问题会缓解，但代码层面的缺陷与设备无关。

| # | 瓶颈 | 实测证据 | 严重度 | 类型 |
|---|------|---------|--------|------|
| P0-1 | 频道列表全量重建，View 数 50→286 | `Views: 286`，单帧创建数百 View | 严重 | 渲染 |
| P0-2 | 换台重建播放器，Native Heap 5→70MB 抖动 | 每次换台 `release()`+`new IjkMediaPlayer()` | 严重 | 内存 |
| P0-3 | SurfaceHolder 回调只增不删，泄漏 | `addCallback` 无对应 `removeCallback` | 严重 | 泄漏 |
| P1-1 | 线路探测超时仍误判 98.4% 频道死亡 | `bad=1258/1279`，仅探测 143 条 | 严重 | 逻辑 |
| P1-2 | `normalizeChannelName` 逐条编译 10 次正则 | 2274 条 × 10 次 `Pattern.compile` | 高 | CPU |
| P1-3 | 城市→省份映射 446 条线性扫描 | `findProvinceBy*` 每次全表 `contains` | 高 | CPU |
| P1-4 | 655KB 脏数据滞留 SharedPreferences | `yangshipin_tv.xml` 4776 行 | 高 | 启动/IO |
| P2-1 | 探测线程池 4 线程在单核设备上争抢 | `Executors.newFixedThreadPool(4)` | 中 | CPU |
| P2-2 | 播放器解码线程数未按实际核数收敛 | `Math.max(2, min(4, cpuCount))` | 中 | CPU |
| P2-3 | 9 个 socket 常驻、连接未复用 | `OpenSSL Sockets: 9` | 中 | 网络 |
| P2-4 | 主线程同步解析 2274 行 M3U | `parseM3u8` 在 `handler.post` 内 | 中 | 主线程 |
| P3-1 | 单文件 4532 行，职责高度耦合 | `MainActivity.java` | 中 | 可维护性 |
| P3-2 | 全局信任所有证书 + 关闭主机名校验 | 静态初始化块 | 中 | 安全 |

---

## 1. 设备基线（实测）

```
CPU     : 1 核 (processor count = 1)
RAM     : MemTotal 1030460 kB (约 1GB)，MemAvailable 约 841MB
存储    : /data 7.7G，已用 141MB
系统    : Android 4.4.4，x86
堆上限  : dalvik.vm.heapsize = 256m，largeHeap = true
```

**单核是关键**：任何"多线程并发"设计在此设备上都会退化为上下文切换开销，而非加速。

---

## 2. 冷启动：786ms（尚可，但含隐性成本）

```
$ adb shell am start -W -n com.lwtdzh.yangshipinwrapper4tv/.MainActivity
ThisTime: 786
TotalTime: 786
```

### 启动时序（logcat 实测）

| 时刻 | 事件 | 耗时 |
|------|------|------|
| 47.821 | 进程创建 | — |
| 47.833 | MultiDex 提取，**阻塞在文件锁** | 12ms |
| 47.841 | `tls_compat_installed` | 8ms |
| 47.937→47.981 | 加载 `libijkffmpeg.so` / `libijksdl.so` / `libplayer.so` | **44ms** |
| 48.001 | `channel_cache_hit age_hours=4` | — |
| 48.541 | M3U 解析完成（2274 条 → 1279 频道） | **540ms** |
| 48.597 | Activity Displayed | — |

**关键点**：M3U 解析占 540ms，且运行在主线程（`loadM3uListWithRetry` 通过 `handler.post` 回调 `parseM3u8`）。虽然本次启动因缓存命中未卡住首帧，但缓存失效时这 540ms 会直接叠加到启动路径上。

---

## 3. P0 级瓶颈

### P0-1 频道列表全量重建，View 数量暴涨

**实测证据**：

```
菜单打开前：Views:  50
菜单打开后：Views: 286   ← 增长 5.7 倍
```

**根因**（`MainActivity.java:2267-2367`）：

API 19 分支完全绕过 RecyclerView 的视图复用机制：

```java
private void safeNotifyChannelAdapter() {
    if (Build.VERSION.SDK_INT < 20) {
        channelItemAdapter.setItems(getCurrentGroupChannels());
        manualRenderChannelList();   // ← 全量重建
    }
    ...
}

private void manualRenderChannelList() {
    channelListInnerLayout.removeAllViews();        // 销毁全部
    for (int i = 0; i < items.size(); i++) {
        LinearLayout container = channelItemAdapter.createItemView(ch, i);
        channelListInnerLayout.addView(container);  // 逐个新建
    }
}
```

每个频道项在 `createItemView`（:4163）中新建 **1 个 LinearLayout + 3 个 TextView**（序号 / 名称 / 延迟），全部代码构建，无 XML 缓存、无 ViewHolder 复用。

**影响**：`safeNotifyChannelAdapter()` 在代码中被调用 **19 处**（:1991、:2191、:2255、:2384、:2419、:2648、:2883、:2899、:2995、:3040、:3152、:3282、:3304 等）。换台一次即触发一次全量重建，产生数百个短命 View 对象——这正是 GC 频繁的直接来源。

**GC 实测**：换台期间 25 次 GC，其中 `GC_FOR_ALLOC`（分配失败被迫回收）占比显著：

```
GC_FOR_ALLOC freed 558K, 28% free 5416K/7432K, paused 2ms, total 3ms
GC_FOR_ALLOC freed 693K, 27% free 5435K/7432K, paused 2ms, total 3ms
GC_FOR_ALLOC freed 784K, 27% free 5450K/7432K, paused 2ms, total 2ms
```

单次暂停 2-3ms 不算致命，但 60 秒内 25 次、叠加在单核设备上，换台手感已可感知。

**建议**：改为固定行高 + `ListView`/`RecyclerView` 复用；或至少对可见区外的项做惰性创建，仅渲染屏幕内 8-12 项。

---

### P0-2 换台时重建播放器实例，Native Heap 剧烈抖动

**实测证据**（连续换台期间）：

```
换台中：Native Heap PSS 14059 kB，Heap Alloc 71965 kB
换台后：Native Heap PSS  6451 kB，Heap Alloc 10891 kB
                 ↑ 回落 54%，说明每次换台都完整销毁并重建解码器
```

**根因**（`IjkPlayerHelper.java:245-265`）：

```java
public void playUrl(String url) {
    if (mUseSurfaceView && mNativePlayer != null) {
        mNativePlayer.stop();
        mNativePlayer.release();      // ← 销毁整个 native 实例
        initNativePlayer();           // ← 重新 new IjkMediaPlayer()
        applyLiveOptimizations();
        mNativePlayer.setDataSource(url, headers);
        mNativePlayer.prepareAsync();
    }
}
```

换台并非"切换数据源"，而是**销毁再重建整个 FFmpeg 上下文**：重新分配解码器缓冲（`max-buffer-size = 8MB`）、重新加载 so 符号、重新建立 socket。对单核设备而言，这是换台延迟的主要来源。

**建议**：保留单个 `IjkMediaPlayer` 实例，换台仅调用 `setDataSource` + `prepareAsync`；仅在错误恢复时才 `release()` 重建。

---

### P0-3 SurfaceHolder 回调累积，持有 Activity 导致泄漏

**根因**（`IjkPlayerHelper.java:128-166`）：

```java
private void initNativePlayer() {
    mNativePlayer = new IjkMediaPlayer();
    ...
    SurfaceHolder holder = mSurfaceView.getHolder();
    holder.addCallback(new SurfaceHolder.Callback() {   // ← 每次调用都新增
        ...
    });
}
```

`initNativePlayer()` 在每次 `playUrl()` 中被调用，而 `addCallback` **没有任何对应的 `removeCallback`**。每次换台都往 `SurfaceView` 上挂一个新的匿名内部类实例，该实例隐式持有 `IjkPlayerHelper` → `mSurfaceView` → `Activity`。

连续换台 N 次即累积 N 个回调，每个都持有 Activity 引用。虽然 `release()` 会释放 player，但回调链本身无法回收。

**建议**：回调只注册一次并保存引用，在 `release()` 中 `holder.removeCallback(callback)`。

---

## 4. P1 级瓶颈

### P1-1 线路探测超时导致 98.4% 频道被误判死亡

**实测证据**：

```
18:27:48.557  channel_detect start async
18:29:18.565  channel_detect done bad=1258 empty=0 total=1279   ← 90 秒后
             ↑ 耗时 90s，正好等于 latch.await(90, SECONDS) 上限
```

探测结果分布：

| 结果 | 数量 |
|------|------|
| `line_ok` | 41 |
| `line_bad_net` | 91 |
| `line_bad_http` | 11 |
| **合计** | **143** |

**问题**：总共 2185 条线路，却只探测了 143 条（受 `channelLimit = Math.min(50, channels.size())` 限制），但最终却报告 1258 个频道"全部线路不可用"。

**根因**（`MainActivity.java:2096-2201`）：

1. `latch.await(90, SECONDS)` 超时后**不中断已提交任务**，线程池继续跑，统计却已提前执行
2. 统计循环遍历**全部 1279 个频道**，而探测只覆盖前 50 个频道：

```java
for (Channel ch : channels) {          // ← 遍历全部 1279
    boolean hasGood = false;
    for (StreamLine sl : ch.lines) {
        if (sl.good) { hasGood = true; break; }   // ← 未探测的 good 默认 false
    }
    if (!hasGood) badLineCount++;      // ← 全部计入 bad
}
```

未探测的线路 `good` 默认 `false`（`StreamLine` :4047），因此未探测频道被全部误判为死亡。**这个 `bad=1258` 数字是失真的**，不能作为频道可用性依据。

更危险的是 `rebuildVisibleLists()`（:2368）：虽然它用 `!sl.checked || sl.good` 做了保护（未探测不隐藏），但一旦探测因超时只完成部分，行为将变得不可预测。

**建议**：
- 统计时区分 `checked` 状态，未探测频道不计入 bad
- `latch.await` 超时后调用 `pool.shutdownNow()` 中断残余任务
- 探测范围与统计范围必须一致

---

### P1-2 正则表达式逐条重复编译

**根因**（`MainActivity.java:1584-1600`）：

```java
private String normalizeChannelName(String raw) {
    String n = raw.trim();
    n = n.replaceAll("^\\[[^\\]]*\\]\\s*", "");                    // 编译 1
    n = n.replaceAll("[\\(（][^\\)）]*[\\)）]", "");                 // 编译 2
    n = n.replaceAll("\\s*[-_\\s]\\s*(高清|超清|...)\\b", "");       // 编译 3
    n = n.replaceAll("\\b(高清|超清|...)\\b\\s*[-_]?\\s*", "");     // 编译 4
    n = n.replaceAll("\\s*[-_]\\s*(HD|FHD|4K|SD|LD|原画)\\b", "");  // 编译 5
    n = n.replaceAll("\\b(HD|FHD|4K|SD|LD)\\b\\s*[-_]?\\s*", "");  // 编译 6
    n = n.replaceAll("\\s*[-_]\\s*\\d+[号号频道]?\\s*$", "");        // 编译 7
    n = n.replaceAll("\\s+", " ").trim();                           // 编译 8
    Matcher cctv = Pattern.compile("(?i)^(CCTV)\\s*[-_\\s]*(\\d+).*").matcher(n);  // 编译 9
```

`String.replaceAll` 内部每次调用 `Pattern.compile`，**无任何缓存**。该方法在 `parseM3u8` 中对**每条** M3U 条目调用：

```
2274 条原始条目 × 9 次正则编译 ≈ 20,000 次 Pattern.compile
```

这解释了为何 M3U 解析耗时 540ms。在单核设备上，正则编译与匹配是纯 CPU 密集操作。

**建议**：将 9 个 Pattern 提升为 `private static final` 常量，解析时复用。这是收益最高的单点优化。

---

### P1-3 城市→省份映射表线性扫描

**实测规模**：`CITY_PROVINCE` 数组共 **446 条**映射（:1630-1766）。

**根因**（`MainActivity.java:1768-1782`）：

```java
private String findProvinceByChannelName(String channelName) {
    for (String[] pair : CITY_PROVINCE) {          // ← 446 次线性扫描
        if (channelName.contains(pair[0])) return pair[1];
    }
    return null;
}
```

`rewriteGroup`（:1607）对每个频道调用该方法，部分分支还会再调 `findProvinceByGroup`：

```
2274 条 × 最多 2 次 × 446 次 contains ≈ 200 万次字符串匹配
```

**建议**：改用 `HashMap<String, String>`；若需保留"包含匹配"语义，可按首字符分桶后再扫描。

---

### P1-4 655KB 脏数据滞留 SharedPreferences

**实测证据**：

```
$ adb shell ls -la /data/data/.../shared_prefs/
-rw-rw---- yangshipin_tv.xml   655774   ← 655KB
$ wc -l yangshipin_tv.xml
4776 行
```

内容是一个巨型 key：

```xml
<string name="cached_m3u">#EXTM3U x-tvg-url="..." 
#EXTINF:-1 tvg-id="CCTV1综合" ... （完整 M3U 全文）
```

**关键发现**：当前源码中**已不存在 `cached_m3u` 的写入或读取代码**（全项目 grep 无匹配）。这是旧版本遗留的脏数据。

**影响**：SharedPreferences 在 `onCreate`（:395）中加载，Android 4.4 的实现会**全量解析 XML 到内存**。655KB 的 XML 解析需数十毫秒，且每次 `preferences.edit().apply()` 都会触发全文件重写——而换台路径上 `putString(PREF_CHANNEL_PID, ...)`（:1385、:2008）正是每次换台都调用。

**建议**：启动时检测并清理该 key；M3U 缓存应落盘为独立文件而非塞进 SharedPreferences。

---

## 5. P2 级瓶颈

### P2-1 探测线程池与单核设备不匹配

```java
ExecutorService pool = Executors.newFixedThreadPool(4);   // :2117
```

单核设备上 4 线程并发探测 2185 条线路，纯粹是上下文切换开销。同时每个探测任务都有 5 秒超时（`setConnectTimeout(5000)`），叠加 90 秒 latch 上限，探测窗口可占用整个启动后的 90 秒。

实测 `top -t` 可见多个 `pool-3-thread-*` 线程与主线程、播放器线程（`ff_vout`）竞争同一核心。

**建议**：`Math.min(4, Runtime.getRuntime().availableProcessors())`，单核退化为 1-2 线程。

### P2-2 解码线程数未按实际核数收敛

```java
int cpuCount = Runtime.getRuntime().availableProcessors();
int codecThreads = Math.max(2, Math.min(4, cpuCount));   // IjkPlayerHelper.java:317-318
```

单核设备被强制分配 2 个解码线程，`Math.max(2, ...)` 的下界使单核无法收敛到 1。

### P2-3 连接未复用

`dumpsys meminfo` 显示 `OpenSSL Sockets: 9`。所有网络请求均使用裸 `HttpURLConnection`（`RuyiApi.java:553`），每次新建连接。项目已依赖 OkHttp（`build.gradle`），但仅用于 ExoPlayer 数据源，API 请求未复用。

### P2-4 主线程同步解析 M3U

`parseM3u8` 通过 `handler.post` 在主线程执行（:1554-1559），2274 行文本切分 + 上述 P1-2/P1-3 的全部开销都在主线程。缓存命中时影响有限，缓存失效时直接阻塞 UI。

---

## 6. P3 级：可维护性与安全

### P3-1 单文件 4532 行

`MainActivity.java` 承担了 UI 构建、网络、播放、菜单、支付、更新等全部职责。文件内含 446 条城市映射常量、19 处 `safeNotifyChannelAdapter` 调用点。这直接导致性能问题难以定位和修复。

### P3-2 全局禁用证书校验

```java
static {                                    // MainActivity.java:114-129
    SSLContext ctx = SSLContext.getInstance("TLS");
    ctx.init(null, new X509TrustManager() {
        public void checkServerTrusted(...) {}      // ← 接受任意证书
    }, new SecureRandom());
    HttpsURLConnection.setDefaultSSLSocketFactory(ctx.getSocketFactory());
    HttpsURLConnection.setDefaultHostnameVerifier(hostname -> true);  // ← 关闭主机名校验
}
```

这是**进程级全局设置**，影响应用内所有 HTTPS 连接（含支付、更新下载）。在 Android 4.4 上这有其历史原因（老系统 TLS 栈与新证书链不兼容），但应限定作用域而非设为全局默认。

---

## 7. 优化优先级建议

按"收益 / 改动成本"排序：

| 优先级 | 措施 | 预期收益 | 改动成本 |
|--------|------|---------|---------|
| 1 | 9 个正则提升为 static final | M3U 解析 540ms → 约 150ms | 极低 |
| 2 | 城市映射改 HashMap | 消除 200 万次字符串匹配 | 低 |
| 3 | 换台改为复用播放器实例 | Native Heap 抖动 -54%，换台提速 | 中 |
| 4 | 列表改为 View 复用 | View 286 → 约 30，GC 减少 | 中 |
| 5 | 清理 655KB 脏数据 | 启动与每次换台的 IO 开销 | 极低 |
| 6 | 修正探测统计口径 | 消除 98.4% 误判 | 低 |
| 7 | SurfaceHolder 回调成对移除 | 修复 Activity 泄漏 | 低 |
| 8 | 线程池/解码线程按核数收敛 | 单核设备 CPU 争抢缓解 | 极低 |

前两项是纯局部改动，可立即执行；第 3、4 项涉及播放与列表核心路径，建议单独验证。

---

## 8. 复现命令

```bash
# 冷启动耗时
adb -s 127.0.0.1:21513 shell am force-stop com.lwtdzh.yangshipinwrapper4tv
adb -s 127.0.0.1:21513 shell am start -W -n com.lwtdzh.yangshipinwrapper4tv/.MainActivity

# 内存明细（含 Views 数）
adb -s 127.0.0.1:21513 shell dumpsys meminfo com.lwtdzh.yangshipinwrapper4tv

# 换台压测 + GC 观察
adb -s 127.0.0.1:21513 logcat -c
for i in $(seq 1 10); do adb -s 127.0.0.1:21513 shell input keyevent 20; sleep 1; done
adb -s 127.0.0.1:21513 logcat -d | grep -E "dalvikvm.*GC|YSPTV"

# 探测结果
adb -s 127.0.0.1:21513 logcat -d | grep -E "channel_detect|line_ok|line_bad"
```

---

## 附：数据可信度说明

- 内存、CPU、GC、冷启动、View 数量均为本机实测数据
- `bad=1258` 为应用日志原文，经分析确认是统计口径缺陷导致的**失真数字**，非真实频道可用性
- 源码行号基于当前工作区版本（v2.16）
- 设备为模拟器，真实 TV 盒子的单核性能与 IO 特性可能更差，上述结论方向不变

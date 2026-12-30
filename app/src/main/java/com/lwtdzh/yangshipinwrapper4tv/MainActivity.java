package com.lwtdzh.yangshipinwrapper4tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.TextureView;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import androidx.core.content.FileProvider;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import xyz.doikki.videoplayer.exo.OkHttpDataSource;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;
import com.google.android.exoplayer2.ui.PlayerView;
import com.google.android.exoplayer2.video.VideoRendererEventListener;
import com.google.android.exoplayer2.audio.AudioRendererEventListener;

import okhttp3.OkHttpClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class MainActivity extends Activity {
    static {
        try {
            javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, new javax.net.ssl.TrustManager[]{new javax.net.ssl.X509TrustManager() {
                @Override public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
                @Override public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
                @Override public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }
            }}, new java.security.SecureRandom());
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(ctx.getSocketFactory());
            javax.net.ssl.HttpsURLConnection.setDefaultHostnameVerifier(new javax.net.ssl.HostnameVerifier() {
                @Override public boolean verify(String hostname, javax.net.ssl.SSLSession session) { return true; }
            });
        } catch (Throwable t) {
            Log.w("YSPTV", "ssl_trust_all_init_failed: " + t.getMessage());
        }
    }
    private static final String TAG = "YSPTV";
    private static final String YSP_HOME_URL = "https://www.yangshipin.cn/tv/home";
    private static final String M3U_URL = "http://ry.400239.com/ruyi/interface.m3u";
    private static final String PREFS = "yangshipin_tv";
    private static final String PREF_CHANNEL_PID = "channel_pid";
    private static final String PREF_PLAYBACK_MODE = "playback_mode";
    private static final String PREF_AUTO_START = "auto_start_on_boot";
    // 旧版本遗留键，已不再使用，启动时清理
    private static final String PREF_LEGACY_M3U_CACHE = "cached_m3u";
    // 引擎崩溃记忆：进程异常死亡后，下次启动据此跳过问题引擎，避免反复闪退
    private static final String PREF_IJK_CRASHED = "ijk_native_crashed";
    private static final String PREF_EXO_HW_FAILED = "exo_hw_decode_failed";
    // ExoPlayer 整条链路（含系统 MediaCodec）在本机已被证实会 native 崩溃，
    // 拉黑后自动改用 IJK，避免同一崩溃点无限重启。
    private static final String PREF_EXO_CRASHED = "exo_engine_crashed";
    private static final String PREF_LAST_ENGINE = "last_playback_engine";
    private static final String PREF_SESSION_ALIVE = "playback_session_alive";
    private static final String PREF_LAST_CRASH = "last_crash_summary";
    // 连续异常退出次数：单次被杀（force-stop / 低内存）不足以判定引擎崩溃，
    // 连续多次且期间从未成功渲染首帧才拉黑，避免误伤主力引擎。
    private static final String PREF_ABNORMAL_EXIT_COUNT = "abnormal_exit_count";
    // ExoPlayer 单独计数：IJK 与 ExoPlayer 在同一台设备上可能交替使用，
    // 共用一个计数会让"各崩一次"被误判为同一引擎连续崩溃。
    private static final String PREF_EXO_ABNORMAL_EXIT_COUNT = "exo_abnormal_exit_count";
    private static final int ABNORMAL_EXIT_THRESHOLD = 2;
    private static final String ENGINE_IJK = "ijk";
    private static final String ENGINE_EXO = "exo";
    // 第三方注入的 OMX 组件：Android 5.1 的 ACodec 对其非法 eEncoding 直接 assert，
    // 导致整个进程 SIGILL（Java 层无法捕获）。选用这类组件等于让进程随时可能死亡。
    private static final String UNSAFE_CODEC_PREFIX = "OMX.ffmpeg.";
    // 解码器黑名单：实测在本机导致解码失败或崩溃的组件名，重启后由 MediaCodecSelector 跳过。
    private static final String PREF_CODEC_BLACKLIST = "codec_blacklist";
    // 切台预加载：播放稳定后预取下一频道的播放列表，切台时直接命中内存缓存。
    private static final String PREF_PREFETCH_ENABLED = "prefetch_enabled";
    private static final long PREFETCH_DELAY_MS = 2500;
    private static final long PREFETCH_TTL_MS = 60 * 1000;
    private static final int PREFETCH_MAX_BYTES = 512 * 1024;
    // 播放错误分级：不同类别对应不同处置，避免"一刀切重试 + 换线路"。
    private static final int ERR_UNKNOWN = 0;
    private static final int ERR_NETWORK = 1;
    private static final int ERR_DECODE = 2;
    private static final int ERR_SOURCE_DEAD = 3;
    private static final int ERR_NO_VIDEO_TRACK = 4;
    private static final int ERR_BEHIND_LIVE = 5;
    private static final int ERR_PLAYLIST_STUCK = 6;
    // 崩溃日志上报：把上次会话的崩溃摘要与设备信息提交到服务端，用于远程定位无设备问题。
    private static final String PREF_CRASH_REPORTED = "crash_reported_digest";
    private static final String CRASH_LOG_ACT = "app_log_upload";
    private static final String PLAYBACK_MODE_AUTO = "auto";
    private static final String PLAYBACK_MODE_HW = "hw";
    private static final String PLAYBACK_MODE_SW = "sw";
    private static final String PLAYBACK_HELP_TEXT = "按上下键换台，按OK键打开频道列表，按右键切换线路";
    private static final int MENU_PAGE_GROUPS = 2;
    private static final int MENU_PAGE_GROUP_CHANNELS = 3;
    private static final int MENU_PAGE_CHANNELS = 0;
    private static final int MENU_PAGE_SETTINGS = 1;
    private static final int SETTINGS_ITEM_COUNT = 2;
    private static final int SETTINGS_IDX_DECODER = 0;
    private static final int SETTINGS_IDX_AUTOSTART = 1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static boolean sVideoDecodeFailed = false;
    private static boolean sIjkCrashed = false;
    // ExoPlayer 硬解在该设备上已确认失败，降级为 FFmpeg 软解
    private static boolean sExoHardwareFailed = false;
    // ExoPlayer 链路在本机已确认会 native 崩溃，需整体改用 IJK
    private static boolean sExoCrashed = false;
    // 视频尺寸限制已放宽过一次后不再重复尝试，避免降级循环
    private boolean mVideoSizeLimitRelaxed = false;
    // 频道列表结构版本号：parseM3u8 改变列表时自增，
    // 供延迟重试任务校验自己是否已经过期。
    private int channelListVersion = 0;
    private static final long MENU_AUTO_HIDE_MS = 15000;
    private static final long BLACK_SCREEN_CHECK_DELAY = 4000;
    // 等首帧起播稳定后再低速后台探测，避免与解码争抢 CPU 和网络。
    private static final long CHANNEL_DETECT_DELAY_MS = 12000;
    private static final int CHANNEL_DETECT_TIMEOUT_MS = 2500;
    private volatile boolean channelDetectRunning = false;
    private volatile boolean activityDestroyed = false;
    private boolean mVideoRendered = false;
    private boolean mAudioRendered = false;
    private boolean mBlackscreenDetectInProgress = false;
    private int mIjkPlayerRetryCount = 0;
    private static final int MAX_IJK_RETRY = 2;
    private final Runnable blackscreenCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (mUseIjkPlayer) return;
            if (mVideoRendered) {
                Log.i(TAG, "blackscreen_check_passed video_rendered_ok audio_optional");
                mBlackscreenDetectInProgress = false;
                return;
            }
            if (!mAudioRendered) {
                Log.i(TAG, "blackscreen_abort_no_audio_yet wait_more");
                handler.postDelayed(this, 2000);
                return;
            }
            if (!mVideoRendered) {
                Log.w(TAG, "blackscreen_detected! audio_ok_but_no_video_switch_to_ijk");
                mBlackscreenDetectInProgress = false;
                switchPlayerToIjk();
            } else {
                Log.i(TAG, "blackscreen_check_passed video_rendered_ok");
                mBlackscreenDetectInProgress = false;
            }
        }
    };
    private final Runnable menuAutoHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (menuPanel.getVisibility() == View.VISIBLE) {
                Log.i(TAG, "menu_auto_hide");
                hideMenu();
            }
        }
    };
    private final List<Channel> channels = new ArrayList<Channel>();
    private static final Map<String, String> CHANNEL_NAME_MAP = new HashMap<>();
    static {
        CHANNEL_NAME_MAP.put("CCTV1", "CCTV-1 综合");
        CHANNEL_NAME_MAP.put("CCTV-1", "CCTV-1 综合");
        CHANNEL_NAME_MAP.put("CCTV2", "CCTV-2 财经");
        CHANNEL_NAME_MAP.put("CCTV-2", "CCTV-2 财经");
        CHANNEL_NAME_MAP.put("CCTV3", "CCTV-3 综艺");
        CHANNEL_NAME_MAP.put("CCTV-3", "CCTV-3 综艺");
        CHANNEL_NAME_MAP.put("CCTV4", "CCTV-4 中文国际");
        CHANNEL_NAME_MAP.put("CCTV-4", "CCTV-4 中文国际");
        CHANNEL_NAME_MAP.put("CCTV5", "CCTV-5 体育");
        CHANNEL_NAME_MAP.put("CCTV-5", "CCTV-5 体育");
        CHANNEL_NAME_MAP.put("CCTV5+", "CCTV-5+ 体育赛事");
        CHANNEL_NAME_MAP.put("CCTV-5+", "CCTV-5+ 体育赛事");
        CHANNEL_NAME_MAP.put("CCTV6", "CCTV-6 电影");
        CHANNEL_NAME_MAP.put("CCTV-6", "CCTV-6 电影");
        CHANNEL_NAME_MAP.put("CCTV7", "CCTV-7 国防军事");
        CHANNEL_NAME_MAP.put("CCTV-7", "CCTV-7 国防军事");
        CHANNEL_NAME_MAP.put("CCTV8", "CCTV-8 电视剧");
        CHANNEL_NAME_MAP.put("CCTV-8", "CCTV-8 电视剧");
        CHANNEL_NAME_MAP.put("CCTV9", "CCTV-9 纪录");
        CHANNEL_NAME_MAP.put("CCTV-9", "CCTV-9 纪录");
        CHANNEL_NAME_MAP.put("CCTV10", "CCTV-10 科教");
        CHANNEL_NAME_MAP.put("CCTV-10", "CCTV-10 科教");
        CHANNEL_NAME_MAP.put("CCTV11", "CCTV-11 戏曲");
        CHANNEL_NAME_MAP.put("CCTV-11", "CCTV-11 戏曲");
        CHANNEL_NAME_MAP.put("CCTV12", "CCTV-12 社会与法");
        CHANNEL_NAME_MAP.put("CCTV-12", "CCTV-12 社会与法");
        CHANNEL_NAME_MAP.put("CCTV13", "CCTV-13 新闻");
        CHANNEL_NAME_MAP.put("CCTV-13", "CCTV-13 新闻");
        CHANNEL_NAME_MAP.put("CCTV14", "CCTV-14 少儿");
        CHANNEL_NAME_MAP.put("CCTV-14", "CCTV-14 少儿");
        CHANNEL_NAME_MAP.put("CCTV15", "CCTV-15 音乐");
        CHANNEL_NAME_MAP.put("CCTV-15", "CCTV-15 音乐");
        CHANNEL_NAME_MAP.put("CCTV16", "CCTV-16 奥林匹克");
        CHANNEL_NAME_MAP.put("CCTV-16", "CCTV-16 奥林匹克");
        CHANNEL_NAME_MAP.put("CCTV17", "CCTV-17 农业农村");
        CHANNEL_NAME_MAP.put("CCTV-17", "CCTV-17 农业农村");
    }


    private FrameLayout root;
    private WebView bridgeWebView;
    private PlayerView playerView;
    private ExoPlayer exoPlayer;
    private static OkHttpClient sSharedOkClient = null;
    private static OkHttpDataSource.Factory sSharedOkFactory = null;
    private static HlsMediaSource.Factory sSharedHlsFactory = null;
    private static ProgressiveMediaSource.Factory sSharedProgFactory = null;
    private boolean mUseIjkPlayer = false;
    private IjkPlayerHelper mIjkPlayer;
    private android.view.SurfaceView mIjkSurfaceView;
    private FrameLayout loadingOverlay;
    private GestureTraceView gestureTraceView;
    private TextView overlayText;
    private LinearLayout updatePanel;
    private ProgressBar updateProgressBar;
    private TextView updateProgressText;
    private TextView updateCancelBtn;
    private volatile boolean downloadCancelled = false;
    private volatile boolean versionDialogShown = false;
    private volatile boolean downloadingNow = false;
    private TextView statusText;
    private LinearLayout menuPanel;
    private TextView menuHeader;
    private RecyclerView groupRecyclerView;
    private RecyclerView channelRecyclerView;
    // API 19 替代方案：使用 ScrollView + LinearLayout 替代 RecyclerView
    private ViewGroup channelListContainer;
    private LinearLayout channelListInnerLayout;
    private GroupAdapter groupAdapter;
    private ChannelItemAdapter channelItemAdapter;
    private final List<String> menuGroups = new ArrayList<>();
    private final Map<String, List<Channel>> groupChannelMap = new LinkedHashMap<>();
    private int selectedGroupIndex = 0;
    private int selectedChannelInGroup = 0;
    private boolean focusOnGroupSide = true;
    // 区分菜单打开来源：左键打开时左键为开关，OK 键打开时左键仍用于分组导航
    private boolean menuOpenedByLeftKey = false;
    private SharedPreferences preferences;
    // 上次已写入 prefs 的频道索引，避免换台时重复写盘
    private String lastPersistedChannelPid = null;

    private String activeRequestId = "";
    private int requestCounter = 0;
    private int currentIndex = 0;
    private int mAutoSwitchFailCount = 0;
    private static final int MAX_AUTO_SWITCH_FAIL = 3;
    private int mPlaybackRecoverCount = 0;
    private static final int MAX_PLAYBACK_RECOVER = 3;
    private int mPlaylistStuckRetryCount = 0;
    private static final int MAX_PLAYLIST_STUCK_RETRY = 10;
    private int mSingleLineRetryCount = 0;
    private static final int MAX_SINGLE_LINE_RETRY = 2;
    // 统一重试槽位：同一时刻只允许一个延迟重试在排队，避免多类重试链并发造成重试风暴。
    private Runnable mPendingRetryRunnable = null;
    private long mPendingRetryToken = 0;
    // 解码器黑名单（内存镜像，buildSafeMediaCodecSelector 每次查询都要读，不能走 prefs IO）
    private static final Set<String> sCodecBlacklist = new HashSet<>();
    // 最近一次为视频轨选中的解码器名，供解码失败时写入黑名单
    private volatile String mLastVideoCodecName = null;
    // 切台预加载缓存：url -> 播放列表字节 + 写入时间。仅保留一条，避免占用低配设备内存。
    private static volatile String sPrefetchUrl = null;
    private static volatile byte[] sPrefetchBody = null;
    private static volatile long sPrefetchTime = 0;
    private volatile boolean mPrefetchRunning = false;
    private boolean mPrefetchEnabled = true;
    // 本次起播是否已报告过"无视频轨道"，避免 onTracksChanged 多次回调重复触发降级
    private boolean mNoVideoTrackReported = false;
    private int menuPage = MENU_PAGE_CHANNELS;
    private boolean autoStartOnBoot = false;
    private int bridgeAttempts = 0;
    private boolean channelsLoaded = false;
    private String playbackMode = PLAYBACK_MODE_AUTO;
    private int touchSlop;
    private final StringBuilder numberBuffer = new StringBuilder();
    private RuyiApi ruyiApi;
    private CenterModule centerModule;
    private TextView ruyiStatusText;
    private String ruyiStatusStr = "Ruyi: connecting...";
    private boolean ruyiBanned = false;
    private String ruyiBlockedReason = "";

    private void applyBlockedState(boolean blocked, String reason) {
        if (blocked == ruyiBanned) return;
        ruyiBanned = blocked;
        ruyiBlockedReason = reason == null ? "" : reason;
        Log.i(TAG, "ruyi_blocked_state changed blocked=" + blocked + " reason=" + reason);
        if (blocked) {
            if (bridgeWebView != null) {
                bridgeWebView.stopLoading();
                bridgeWebView.loadUrl("about:blank");
            }
            if (exoPlayer != null) {
                stopPlayer();
            }
            if (overlayText != null) {
                overlayText.setBackgroundColor(Color.parseColor("#CC000000"));
                overlayText.setTextColor(Color.RED);
                overlayText.setTextSize(28);
                overlayText.setGravity(Gravity.CENTER);
                String msg;
                if ("ban".equals(reason)) {
                    msg = "\n\n\n\n\n\n\n\n\n\n设备已被封禁，无法使用\n\n";
                } else if ("app_closed".equals(reason)) {
                    msg = "\n\n\n\n\n\n\n\n\n\n应用已关闭，请稍后再试\n\n";
                } else {
                    msg = "\n\n\n\n\n\n\n\n\n\n服务暂时不可用\n\n";
                }
                overlayText.setText(msg);
            }
        } else {
            if (bridgeWebView != null) {
                bridgeWebView.loadUrl(YSP_HOME_URL);
            }
            if (channelsLoaded) {
                playCurrentWithExo();
            }
            if (overlayText != null) {
                overlayText.setText("");
                overlayText.setBackgroundColor(Color.TRANSPARENT);
            }
        }
    }

    private final Runnable ruyiHeartbeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (ruyiApi != null) {
                ruyiApi.heartbeat(new RuyiApi.RuyiCallback() {
                    @Override
                    public void onResult(final RuyiApi.RuyiResult result) {
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (result.isSuccess()) {
                                    Log.i(TAG, "ruyi_heartbeat_ok vip=" + ruyiApi.getVipTime());
                                    if (ruyiBanned) {
                                        Log.i(TAG, "ruyi_heartbeat_recovered from blocked state");
                                        applyBlockedState(false, null);
                                    }
                                    if (centerModule != null) centerModule.refreshAccountInfo();
                                } else {
                                    Log.w(TAG, "ruyi_heartbeat_fail code=" + result.code);
                                    if (result.code == 114) {
                                        applyBlockedState(true, "ban");
                                    } else if (result.code == 102) {
                                        applyBlockedState(true, "app_closed");
                                    }
                                }
                                updateRuyiStatus();
                            }
                        });
                    }
                });
            }
            handler.postDelayed(this, 60000);
        }
    };

    private final Runnable hideOverlayRunnable = new Runnable() {
        @Override
        public void run() {
            overlayText.setVisibility(View.GONE);
        }
    };

    private final Runnable numberCommitRunnable = new Runnable() {
        @Override
        public void run() {
            commitNumberInput();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        installTlsCompatIfNeeded();
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        purgeLegacyCacheIfPresent();
        // 必须在 applyPlaybackModeToPlayerEngine 之前恢复崩溃黑名单
        restoreCrashMemory();
        restoreCodecBlacklist();
        installCrashRecorder();
        mPrefetchEnabled = preferences.getBoolean(PREF_PREFETCH_ENABLED, true);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        playbackMode = preferences.getString(PREF_PLAYBACK_MODE, PLAYBACK_MODE_AUTO);
        if (!PLAYBACK_MODE_SW.equals(playbackMode) && !PLAYBACK_MODE_AUTO.equals(playbackMode)) {
            playbackMode = PLAYBACK_MODE_HW;
        }
        applyPlaybackModeToPlayerEngine();
        autoStartOnBoot = preferences.getBoolean(PREF_AUTO_START, false);
        ensureBootReceiverEnabled();
        if (autoStartOnBoot) {
            scheduleBootAlarm();
        } else {
            cancelBootAlarm();
        }

        buildUi();
        // setupProtocolBridge(); // DISABLED: using M3U + ExoPlayer instead
        initExoPlayer();
        loadM3uList();
        initRuyi();
        // 上报上次会话遗留的崩溃摘要（放在 initRuyi 之后，此时设备标识已可用）
        reportPendingCrashLog();
        centerModule = new CenterModule(this, ruyiApi, root);
        showOverlay("加载中...", true);
        updateStatus();
        applyCutoutMode();
    }

    /**
     * 清理旧版本遗留的巨型 SharedPreferences 键。
     * 早期版本把整份 M3U 原文存进 cached_m3u，实测可达 655KB / 4776 行。
     * 当前代码已不读写该键，但它会让每次 preferences.edit().apply() 触发全文件重写，
     * 并在启动时全量解析进内存。检测到即删除。
     */
    private void purgeLegacyCacheIfPresent() {
        try {
            if (!preferences.contains(PREF_LEGACY_M3U_CACHE)) return;
            preferences.edit().remove(PREF_LEGACY_M3U_CACHE).apply();
            Log.i(TAG, "legacy_m3u_cache_purged");
        } catch (Throwable t) {
            Log.w(TAG, "legacy_cache_purge_failed: " + t.getMessage());
        }
    }

    private void applyCutoutMode() {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                java.lang.reflect.Field f = android.view.WindowManager.LayoutParams.class
                        .getDeclaredField("layoutInDisplayCutoutMode");
                f.setInt(lp, 1);
                getWindow().setAttributes(lp);
                Log.i(TAG, "cutout_mode_short_edges_set");
            }
        } catch (Throwable t) {
            Log.d(TAG, "cutout_mode_not_supported");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (exoPlayer != null) {
            try {
                if (exoPlayer.getPlayWhenReady()) {
                    exoPlayer.setPlayWhenReady(false);
                }
            } catch (Throwable ignored) {}
        }
        if (mIjkPlayer != null) {
            try { mIjkPlayer.pause(); } catch (Throwable ignored) {}
        }
        abandonAudioFocusInternal();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        requestAudioFocusInternal();
        if (exoPlayer != null) {
            try {
                if (exoPlayer.getPlaybackState() == Player.STATE_READY) {
                    exoPlayer.setPlayWhenReady(true);
                }
            } catch (Throwable ignored) {}
        }
        if (mIjkPlayer != null) {
            try { mIjkPlayer.start(); } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        requestAudioFocusInternal();
    }

    @Override
    protected void onStop() {
        super.onStop();
        abandonAudioFocusInternal();
    }

    private void requestAudioFocusInternal() {
        try {
            if (android.content.Context.AUDIO_SERVICE != null) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    int result = am.requestAudioFocus(
                            null,
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
                    Log.i(TAG, "audio_focus_requested result=" + result);
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "audio_focus_request_failed: " + t.getMessage());
        }
    }

    private void abandonAudioFocusInternal() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.abandonAudioFocus(null);
            }
        } catch (Throwable t) {
            Log.d(TAG, "audio_focus_abandon_failed: " + t.getMessage());
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        overlayText = new TextView(this);
        overlayText.setTextColor(Color.WHITE);
        overlayText.setTextSize(44);
        overlayText.setGravity(Gravity.CENTER);
        overlayText.setBackgroundColor(0x99000000);
        overlayText.setPadding(dp(32), dp(20), dp(32), dp(20));
        overlayText.setLineSpacing(dp(8), 1.0f);
        overlayText.setVisibility(View.GONE);
        FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        root.addView(overlayText, overlayParams);

        buildUpdatePanel();

        statusText = new TextView(this);
        statusText.setVisibility(View.GONE);

        ruyiStatusText = new TextView(this);
        ruyiStatusText.setVisibility(View.GONE);
        ruyiStatusText.setTextColor(0xFF00FF88);
        ruyiStatusText.setTextSize(14);
        ruyiStatusText.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        ruyiStatusText.setBackgroundColor(0xCC000000);
        ruyiStatusText.setPadding(dp(12), dp(4), dp(12), dp(4));
        ruyiStatusText.setText(ruyiStatusStr);
        FrameLayout.LayoutParams ruyiParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.RIGHT);
        ruyiParams.topMargin = dp(8);
        ruyiParams.rightMargin = dp(8);
        root.addView(ruyiStatusText, ruyiParams);

        gestureTraceView = new GestureTraceView(this);
        root.addView(gestureTraceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        buildMenu();
        setContentView(root);
        hideSystemUi();
    }

    private void buildUpdatePanel() {
        updatePanel = new LinearLayout(this);
        updatePanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setShape(GradientDrawable.RECTANGLE);
        panelBg.setColor(0xE6000000);
        panelBg.setCornerRadius(dp(12));
        updatePanel.setBackground(panelBg);
        updatePanel.setPadding(dp(18), dp(12), dp(18), dp(14));
        updatePanel.setVisibility(View.GONE);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        updateProgressText = new TextView(this);
        updateProgressText.setTextColor(Color.WHITE);
        updateProgressText.setTextSize(13);
        updateProgressText.setText("正在准备更新...");
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        topRow.addView(updateProgressText, textLp);

        updateCancelBtn = new TextView(this);
        updateCancelBtn.setText("取消");
        updateCancelBtn.setTextColor(0xFFAAAAAA);
        updateCancelBtn.setTextSize(13);
        updateCancelBtn.setPadding(dp(10), dp(2), dp(10), dp(2));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setShape(GradientDrawable.RECTANGLE);
        btnBg.setColor(0x33FFFFFF);
        btnBg.setCornerRadius(dp(6));
        updateCancelBtn.setBackground(btnBg);
        updateCancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                downloadCancelled = true;
                hideUpdatePanel();
                Log.i(TAG, "update_download_cancelled_by_user");
            }
        });
        topRow.addView(updateCancelBtn);

        updatePanel.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        updateProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updateProgressBar.setMax(100);
        updateProgressBar.setProgress(0);
        updateProgressBar.setIndeterminate(false);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(8);
        barLp.height = dp(6);
        updatePanel.addView(updateProgressBar, barLp);

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.BOTTOM;
        panelLp.leftMargin = dp(16);
        panelLp.rightMargin = dp(16);
        panelLp.bottomMargin = dp(24);
        root.addView(updatePanel, panelLp);
    }

    private void showUpdatePanel(String msg) {
        if (updateProgressText != null) updateProgressText.setText(msg);
        if (updateProgressBar != null) {
            updateProgressBar.setProgress(0);
            updateProgressBar.setIndeterminate(true);
        }
        if (updatePanel != null) updatePanel.setVisibility(View.VISIBLE);
        downloadCancelled = false;
    }

    private void updateProgressPanel(int pct, String text) {
        if (updateProgressBar != null) {
            updateProgressBar.setIndeterminate(pct < 0);
            if (pct >= 0) updateProgressBar.setProgress(pct);
        }
        if (updateProgressText != null && text != null) updateProgressText.setText(text);
    }

    private void hideUpdatePanel() {
        if (updatePanel != null) updatePanel.setVisibility(View.GONE);
    }

    private void buildMenu() {
        menuPanel = new LinearLayout(this);
        menuPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setShape(GradientDrawable.RECTANGLE);
        panelBg.setColor(0xE6101010);
        panelBg.setCornerRadius(dp(12));
        panelBg.setStroke(0, 0);
        menuPanel.setBackground(panelBg);
        menuPanel.setPadding(dp(12), dp(12), dp(12), dp(12));
        menuPanel.setVisibility(View.GONE);

        menuHeader = new TextView(this);
        menuHeader.setTextColor(Color.WHITE);
        menuHeader.setTextSize(20);
        menuHeader.setText("频道列表");
        menuHeader.setGravity(Gravity.CENTER_VERTICAL);
        menuHeader.setPadding(dp(8), dp(8), dp(8), dp(8));
        menuPanel.addView(menuHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)));

        LinearLayout bodyLayout = new LinearLayout(this);
        bodyLayout.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1);
        menuPanel.addView(bodyLayout, bodyParams);

        groupRecyclerView = new RecyclerView(this);
        groupRecyclerView.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));
        groupRecyclerView.setItemAnimator(null);
        groupRecyclerView.setHasFixedSize(true);
        groupAdapter = new GroupAdapter();
        groupRecyclerView.setAdapter(groupAdapter);
        groupRecyclerView.setFocusable(true);
        groupRecyclerView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        groupRecyclerView.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                dp(130),
                ViewGroup.LayoutParams.MATCH_PARENT);
        groupParams.rightMargin = dp(8);
        bodyLayout.addView(groupRecyclerView, groupParams);

        View divider = new View(this);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                dp(1),
                ViewGroup.LayoutParams.MATCH_PARENT);
        divider.setBackgroundColor(0x33FFFFFF);
        bodyLayout.addView(divider, divParams);

        if (Build.VERSION.SDK_INT < 20) {
            // API 19: 使用 ScrollView + LinearLayout 替代 RecyclerView
            ScrollView scrollView = new ScrollView(this);
            scrollView.setVerticalScrollBarEnabled(false);
            scrollView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            LinearLayout ll = new LinearLayout(this);
            ll.setOrientation(LinearLayout.VERTICAL);
            ll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            scrollView.addView(ll, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // 记录 channelListView 为 scrollView，channelInnerLayout 为 ll
            // 注意：ViewGroup 类型的 channelListContainer 用于引用真正的容器
            channelListContainer = scrollView;
            channelListInnerLayout = ll;
            channelItemAdapter = new ChannelItemAdapter();
            LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1);
            channelParams.leftMargin = dp(8);
            bodyLayout.addView(scrollView, channelParams);
        } else {
            channelRecyclerView = new RecyclerView(this);
            channelRecyclerView.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));
            channelRecyclerView.setItemAnimator(null);
            ((LinearLayoutManager) channelRecyclerView.getLayoutManager()).setInitialPrefetchItemCount(6);
            channelItemAdapter = new ChannelItemAdapter();
            channelRecyclerView.setAdapter(channelItemAdapter);
            channelRecyclerView.setFocusable(true);
            channelRecyclerView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            channelRecyclerView.setVerticalScrollBarEnabled(false);
            LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1);
            channelParams.leftMargin = dp(8);
            bodyLayout.addView(channelRecyclerView, channelParams);
        }

        groupRecyclerView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                if (menuPanel.getVisibility() == View.VISIBLE && event.getAction() == android.view.MotionEvent.ACTION_MOVE) {
                    resetMenuAutoHide();
                }
                return false;
            }
        });
        if (Build.VERSION.SDK_INT >= 20 && channelRecyclerView != null) {
            channelRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        forceRebindAllVisibleItems();
                    }
                }
            });
        }
        View channelTouchTarget = (Build.VERSION.SDK_INT < 20 && channelListContainer != null) ? channelListContainer : channelRecyclerView;
        channelTouchTarget.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                if (menuPanel.getVisibility() == View.VISIBLE && event.getAction() == android.view.MotionEvent.ACTION_MOVE) {
                    resetMenuAutoHide();
                }
                return false;
            }
        });

        int menuWidth = Math.min(dp(640), (int) (getResources().getDisplayMetrics().widthPixels * 0.88f));
        FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(
                menuWidth,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.LEFT);
        menuParams.leftMargin = dp(12);
        menuParams.topMargin = dp(12);
        menuParams.bottomMargin = dp(12);
        root.addView(menuPanel, menuParams);
    }

    private void installTlsCompatIfNeeded() {
        if (Build.VERSION.SDK_INT >= 22) return;
        try {
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, null, new SecureRandom());
            SSLSocketFactory factory = new TlsCompatSocketFactory(sc.getSocketFactory());
            HttpsURLConnection.setDefaultSSLSocketFactory(factory);
            HttpsURLConnection.setDefaultHostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    return true;
                }
            });
            if (Build.VERSION.SDK_INT >= 16) {
                javax.net.ssl.SSLContext.getInstance("TLSv1.2");
            }
            Log.i(TAG, "tls_compat_installed sdk=" + Build.VERSION.SDK_INT);
        } catch (Exception e) {
            Log.w(TAG, "tls_compat_fail: " + e.getMessage());
        }
    }

    private static class TlsCompatSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        TlsCompatSocketFactory(SSLSocketFactory d) { this.delegate = d; }
        private SSLSocket patch(Socket s) {
            if (s instanceof SSLSocket) {
                try { ((SSLSocket) s).setEnabledProtocols(new String[]{"TLSv1.2", "TLSv1.1", "TLSv1"}); }
                catch (Exception ignored) {}
            }
            return (SSLSocket) s;
        }
        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException { return patch(delegate.createSocket(s, host, port, autoClose)); }
        @Override public Socket createSocket(String host, int port) throws IOException { return patch(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, java.net.InetAddress localHost, int localPort) throws IOException { return patch(delegate.createSocket(host, port, localHost, localPort)); }
        @Override public Socket createSocket(java.net.InetAddress host, int port) throws IOException { return patch(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(java.net.InetAddress address, int port, java.net.InetAddress localAddress, int localPort) throws IOException { return patch(delegate.createSocket(address, port, localAddress, localPort)); }
    }

    private void initExoPlayer() {
        if (mUseIjkPlayer) {
            if (!IjkPlayerHelper.isAvailable()) {
                Log.w(TAG, "ijk_player_native_not_available_force_exo");
                mUseIjkPlayer = false;
            } else if (root != null) {
                initIjkPlayer();
                return;
            } else {
                Log.i(TAG, "init_ijk_player_deferred_root_not_ready");
                return;
            }
        }
        // 如果已存在播放器，先清理
        if (exoPlayer != null) {
            try {
                exoPlayer.stop();
                exoPlayer.release();
            } catch (Throwable t) {
                Log.w(TAG, "exo_release_old", t);
            }
            exoPlayer = null;
        }
        // 清除旧playerView下的播放器
        if (playerView != null) {
            playerView.setPlayer(null);
        } else {
            playerView = new PlayerView(this);
            playerView.setBackgroundColor(Color.BLACK);
            playerView.setUseController(false);
            playerView.setFocusable(false);
            playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            try {
                playerView.setLayerType(View.LAYER_TYPE_NONE, null);
            } catch (Throwable ignored) {}
        }

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected void buildAudioRenderers(android.content.Context context,
                    int extensionRendererMode,
                    com.google.android.exoplayer2.mediacodec.MediaCodecSelector mediaCodecSelector,
                    boolean enableDecoderFallback,
                    com.google.android.exoplayer2.audio.AudioSink audioSink,
                    android.os.Handler eventHandler,
                    com.google.android.exoplayer2.audio.AudioRendererEventListener eventListener,
                    java.util.ArrayList<com.google.android.exoplayer2.Renderer> out) {
                boolean isX86Arch = false;
                try {
                    if (Build.VERSION.SDK_INT >= 21) {
                        String[] abis = Build.SUPPORTED_ABIS;
                        if (abis != null) {
                            for (String a : abis) {
                                if (a.equals("x86") || a.equals("x86_64")) {
                                    isX86Arch = true;
                                    break;
                                }
                            }
                        }
                    } else {
                        String abi1 = Build.CPU_ABI;
                        String abi2 = Build.CPU_ABI2;
                        if (abi1 != null && (abi1.equals("x86") || abi1.equals("x86_64"))) {
                            isX86Arch = true;
                        }
                        if (!isX86Arch && abi2 != null && (abi2.equals("x86") || abi2.equals("x86_64"))) {
                            isX86Arch = true;
                        }
                    }
                } catch (Throwable ignored) {}
                boolean ffmpegOk = false;
                if (!isX86Arch) {
                    ffmpegOk = com.google.android.exoplayer2.ext.ffmpeg.FfmpegLibrary.isAvailable();
                }
                Log.i(TAG, "build_audio_renderers ffmpeg=" + ffmpegOk + " sdk=" + Build.VERSION.SDK_INT
                        + " x86=" + isX86Arch);
                if (ffmpegOk) {
                    try {
                        com.google.android.exoplayer2.Renderer ffmpegAudio =
                                new com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer(
                                        eventHandler, eventListener, new com.google.android.exoplayer2.audio.AudioProcessor[0]);
                        out.add(ffmpegAudio);
                        Log.i(TAG, "ffmpeg_audio_renderer_added");
                    } catch (Throwable t) {
                        Log.w(TAG, "ffmpeg_audio_renderer_init_failed", t);
                    }
                }
                // 同TVBOX方案：EXTENSION_RENDERER_MODE_PREFER + enableDecoderFallback
                // MediaCodecAudioRenderer可能在某些低版本设备崩溃，但fallback机制会处理
                try {
                    // API 19: MediaCodecList.getCodecCapabilities()崩溃，跳过MediaCodecAudioRenderer
                    if (Build.VERSION.SDK_INT >= 21) {
                        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector,
                                enableDecoderFallback, audioSink, eventHandler, eventListener, out);
                    } else {
                        Log.i(TAG, "sdk19_skip_mediacodec_audio_renderer_use_ffmpeg_only");
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "build_audio_renderers_crash", t);
                }
            }

            @Override
            protected void buildVideoRenderers(android.content.Context context,
                    @com.google.android.exoplayer2.DefaultRenderersFactory.ExtensionRendererMode int extensionRendererMode,
                    com.google.android.exoplayer2.mediacodec.MediaCodecSelector mediaCodecSelector,
                    boolean enableDecoderFallback,
                    android.os.Handler eventHandler,
                    com.google.android.exoplayer2.video.VideoRendererEventListener eventListener,
                    long allowedVideoJoiningTimeMs,
                    java.util.ArrayList<com.google.android.exoplayer2.Renderer> out) {
                // API 19 用 sVideoDecodeFailed；5.0+ 用 sExoHardwareFailed（硬解在该设备已确认失败）
                boolean skipMediaCodec = Build.VERSION.SDK_INT < 21
                        ? sVideoDecodeFailed
                        : sExoHardwareFailed;
                if (skipMediaCodec) {
                    Log.i(TAG, "skip_mediacodec_video_renderer_use_ffmpeg sdk=" + Build.VERSION.SDK_INT);
                } else {
                    try {
                        super.buildVideoRenderers(context, extensionRendererMode, mediaCodecSelector,
                                enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out);
                        Log.i(TAG, "video_renderers_mediacodec_added count=" + out.size());
                    } catch (Throwable t) {
                        Log.w(TAG, "video_renderers_build_crash_sdk=" + Build.VERSION.SDK_INT, t);
                    }
                }
                try {
                    Class<?> cls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegVideoRenderer");
                    java.lang.reflect.Constructor<?> ctor = cls.getConstructor(
                            android.os.Handler.class,
                            com.google.android.exoplayer2.video.VideoRendererEventListener.class,
                            long.class);
                    com.google.android.exoplayer2.Renderer ffmpegVideo =
                            (com.google.android.exoplayer2.Renderer) ctor.newInstance(
                                    eventHandler, eventListener, allowedVideoJoiningTimeMs);
                    out.add(ffmpegVideo);
                    Log.i(TAG, "ffmpeg_video_renderer_added total=" + out.size() + " skip_mediacodec=" + skipMediaCodec);
                } catch (ClassNotFoundException ignored) {
                    Log.i(TAG, "ffmpeg_video_renderer_not_available_jellyfin_audio_only");
                } catch (Throwable t) {
                    Log.w(TAG, "ffmpeg_video_renderer_init_failed", t);
                }
            }
        };
        renderersFactory.setEnableDecoderFallback(true);
        renderersFactory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        renderersFactory.setMediaCodecSelector(buildSafeMediaCodecSelector());
        try {
            java.lang.reflect.Field f = DefaultRenderersFactory.class.getDeclaredField("allowedVideoJoiningTimeMs");
            f.setAccessible(true);
            f.setLong(renderersFactory, 1000);
            Log.i(TAG, "exo_joining_time_set=1000ms");
        } catch (Throwable t) {
            Log.d(TAG, "exo_joining_time_reflect_failed: " + t.getMessage());
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                renderersFactory.experimentalSetSynchronizeCodecInteractionsWithQueueingEnabled(false);
                Log.i(TAG, "exo_android9_async_codec_queue_enabled sdk=" + Build.VERSION.SDK_INT);
            } catch (Throwable t) {
                Log.d(TAG, "exo_async_queue_not_available: " + t.getMessage());
                renderersFactory.forceDisableMediaCodecAsynchronousQueueing();
            }
        } else if (needsSyncCodecQueue()) {
            renderersFactory.forceDisableMediaCodecAsynchronousQueueing();
            try {
                renderersFactory.experimentalSetSynchronizeCodecInteractionsWithQueueingEnabled(true);
            } catch (Throwable ignored) {}
            Log.i(TAG, "exo_force_sync_codec_queue_whitelisted sdk=" + Build.VERSION.SDK_INT
                    + " model=" + Build.MODEL + " hardware=" + Build.HARDWARE);
        } else {
            Log.i(TAG, "exo_default_codec_queue sdk=" + Build.VERSION.SDK_INT
                    + " model=" + Build.MODEL + " hardware=" + Build.HARDWARE);
        }

        long totalMemBytes = java.lang.Runtime.getRuntime().maxMemory();
        int cpuCount = Runtime.getRuntime().availableProcessors();
        // 1GB 盒子常见 256MB Dalvik 堆；双核及以下也按低配策略限制缓冲和分辨率。
        boolean isLowMemDevice = isLowMemDevice();
        // 视频尺寸上限：低配设备锁 720P。若该限制已确认排除了可用轨道（降级链第 1 级），
        // 就不再限制，避免只提供 1080P 的频道出现"有声音无画面"。
        boolean limitVideoSize = isLowMemDevice && !mVideoSizeLimitRelaxed;
        boolean isAndroid9Plus = Build.VERSION.SDK_INT >= 28;
        Log.i(TAG, "exo_mem_total=" + (totalMemBytes / (1024 * 1024)) + "MB lowMem=" + isLowMemDevice
                + " cpu=" + cpuCount + " android9Plus=" + isAndroid9Plus
                + " limitVideoSize=" + limitVideoSize);
        int minBuf, maxBuf, bufPlayback, bufRebuf;
        if (isLowMemDevice) {
            minBuf = 5000;
            maxBuf = 15000;
            bufPlayback = 1500;
            bufRebuf = 3000;
        } else {
            minBuf = 8000;
            maxBuf = 25000;
            bufPlayback = 3000;
            bufRebuf = 5000;
        }
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(minBuf, maxBuf, bufPlayback, bufRebuf)
                .setTargetBufferBytes(isLowMemDevice ? 16 * 1024 * 1024 : 64 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
        com.google.android.exoplayer2.trackselection.DefaultTrackSelector trackSelector =
                new com.google.android.exoplayer2.trackselection.DefaultTrackSelector(this);
        try {
            trackSelector.setParameters(
                    trackSelector.buildUponParameters()
                            // 低配设备最高锁定到 720P，避免自适应从低码率起播造成首屏模糊，
                            // 同时防止 1080P/4K 轨道拖垮软解或老款硬解。
                            .setMaxVideoSize(limitVideoSize ? 1280 : Integer.MAX_VALUE,
                                    limitVideoSize ? 720 : Integer.MAX_VALUE)
                            .setForceHighestSupportedBitrate(limitVideoSize)
                            .setPreferredTextLanguage(null)
                            .setRendererDisabled(com.google.android.exoplayer2.C.TRACK_TYPE_TEXT, true)
                            .build());
            Log.i(TAG, "exo_trackSelector_configured lowMem=" + isLowMemDevice
                    + " limitVideoSize=" + limitVideoSize);
        } catch (Throwable t) {
            Log.d(TAG, "exo_trackSelector_config_failed: " + t.getMessage());
        }
        exoPlayer = new ExoPlayer.Builder(this)
                .setRenderersFactory(renderersFactory)
                .setLoadControl(loadControl)
                .setTrackSelector(trackSelector)
                .build();
        try { exoPlayer.setForegroundMode(true); } catch (Throwable ignored) {}
        exoPlayer.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT);
        // 注：原此处有一段通过反射调用 setExperimentalCpuAffinityMode 的代码。
        // 字节码校验确认 ExoPlayer 2.19.1 既没有该方法，也不存在 CpuAffinityProvider 类，
        // 该段永远抛异常后被吞掉，属于死代码，已移除。
        playerView.setPlayer(exoPlayer);
        // 确保playerView已经添加到root
        if (playerView.getParent() == null) {
            root.addView(playerView, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        exoPlayer.addListener(new Player.Listener() {
            private boolean videoDecodeFailedOnApi19 = false;

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                Log.i(TAG, "exo_state_changed state=" + playbackState);
                if (playbackState == Player.STATE_READY) {
                    // READY 只表示可以开始渲染，不等于首帧已经显示；加载遮罩延迟到
                    // onRenderedFirstFrame 再关闭，避免把尚未稳定的画面暴露给用户。
                    updateStatus();
                    if (videoDecodeFailedOnApi19) {
                        showCenterMessage("音频播放中（视频解码器模拟器不可用）", 3000);
                    }
                    startBlackscreenDetection();
                    if (Build.VERSION.SDK_INT >= 28) {
                        trySetMediaCodecLowLatency();
                    }
                } else if (playbackState == Player.STATE_BUFFERING) {
                    showPlaybackOverlay();
                } else if (playbackState == Player.STATE_ENDED) {
                    handler.removeCallbacks(blackscreenCheckRunnable);
                }
            }

            @Override
            public void onVideoSizeChanged(com.google.android.exoplayer2.video.VideoSize videoSize) {
                if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
                    Log.i(TAG, "exo_video_size_changed w=" + videoSize.width + " h=" + videoSize.height);
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                mVideoRendered = true;
                handler.removeCallbacks(blackscreenCheckRunnable);
                mBlackscreenDetectInProgress = false;
                if (loadingOverlay != null && loadingOverlay.getVisibility() == View.VISIBLE) {
                    loadingOverlay.setVisibility(View.GONE);
                }
                overlayText.setVisibility(View.GONE);
                handler.removeCallbacks(hideOverlayRunnable);
                resetAbnormalExitCount();
                Log.i(TAG, "exo_first_frame_rendered");
            }

            @Override
            public void onAudioSessionIdChanged(int audioSessionId) {
                Log.i(TAG, "exo_audio_session_id=" + audioSessionId);
                mAudioRendered = true;
            }

            @Override
            public void onTracksChanged(com.google.android.exoplayer2.Tracks tracks) {
                if (tracks == null || tracks.isEmpty()) return;
                boolean hasVideo = tracks.containsType(com.google.android.exoplayer2.C.TRACK_TYPE_VIDEO);
                boolean videoSupported = tracks.isTypeSupportedOrEmpty(
                        com.google.android.exoplayer2.C.TRACK_TYPE_VIDEO);
                // 只有"存在视频轨但全部无法解码"才算问题。纯音频流（hasVideo=false）
                // 不是错误，不能因此触发降级或换线路。
                if (!hasVideo || videoSupported) return;
                if (mNoVideoTrackReported) {
                    Log.i(TAG, "exo_no_video_track_already_handled");
                    return;
                }
                mNoVideoTrackReported = true;
                Log.w(TAG, "exo_no_video_track hasVideo=" + hasVideo
                        + " supported=" + videoSupported);
                handlePlaybackError(ERR_NO_VIDEO_TRACK, false);
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Log.e(TAG, "exo_player_error videoRendered=" + mVideoRendered + " audioRendered=" + mAudioRendered, error);
                handler.removeCallbacks(blackscreenCheckRunnable);
                mBlackscreenDetectInProgress = false;
                int kind = classifyExoError(error);
                Log.e(TAG, "exo_error_classified kind=" + errorKindName(kind));
                handlePlaybackError(kind, false);
            }
        });
    }

    /**
     * 把 ExoPlayer 的异常链归类为处置策略。
     *
     * 之前所有错误都走"重试 → 换线路"的同一套动作，导致网络抖动被误判为源失效而换线、
     * 解码失败被当成网络问题反复重试。分级后每类错误只做对应动作。
     */
    private int classifyExoError(Throwable error) {
        Throwable cause = error;
        int depth = 0;
        boolean network = false;
        while (cause != null && depth < 12) {
            String cn = cause.getClass().getName();
            Log.e(TAG, "exo_error_cause[" + depth + "]=" + cn);
            if (cn.contains("MediaCodecVideoDecoderException") || cn.contains("MediaCodecDecoderException")) {
                return ERR_DECODE;
            }
            if (cn.contains("BehindLiveWindowException")) return ERR_BEHIND_LIVE;
            if (cn.contains("PlaylistStuckException")) return ERR_PLAYLIST_STUCK;
            if (cn.contains("ParserException") || cn.contains("UnrecognizedInputFormatException")
                    || cn.contains("IllegalStateException")) {
                // 源返回的不是媒体（常见于代理返回业务提示 JSON / 错误页）
                return ERR_SOURCE_DEAD;
            }
            if (cn.contains("SocketTimeoutException") || cn.contains("ConnectException")
                    || cn.contains("UnknownHostException") || cn.contains("SSLException")
                    || cn.contains("HttpDataSource$InvalidResponseCodeException")
                    || cn.contains("FileDataSource$FileDataSourceException")) {
                network = true;
            }
            cause = cause.getCause();
            depth++;
        }
        return network ? ERR_NETWORK : ERR_UNKNOWN;
    }

    private static String errorKindName(int kind) {
        switch (kind) {
            case ERR_NETWORK: return "network";
            case ERR_DECODE: return "decode";
            case ERR_SOURCE_DEAD: return "source_dead";
            case ERR_NO_VIDEO_TRACK: return "no_video_track";
            case ERR_BEHIND_LIVE: return "behind_live";
            case ERR_PLAYLIST_STUCK: return "playlist_stuck";
            default: return "unknown";
        }
    }

    /**
     * IJK 只回传字符串（"ijk error what=X extra=Y"），按关键字与错误码归类。
     *
     * IJK 错误码语义：
     * - what=1 (MEDIA_ERROR_UNKNOWN) 配合 extra=-1004 (IO) / -1007 / -110 (TIMED_OUT) 属于网络类
     * - what=100 (MEDIA_ERROR_SERVER_DIED) 属于源失效
     * - 含 decoder / codec 关键字属于解码类
     */
    private static int classifyIjkError(String msg) {
        if (msg == null) return ERR_UNKNOWN;
        String m = msg.toLowerCase();
        if (m.contains("decoder") || m.contains("codec") || m.contains("mediacodec")) {
            return ERR_DECODE;
        }
        if (m.contains("timeout") || m.contains("timed_out") || m.contains("io error")
                || m.contains("extra=-1004") || m.contains("extra=-110")
                || m.contains("connection") || m.contains("network")
                || m.contains("prepare error")) {
            return ERR_NETWORK;
        }
        if (m.contains("extra=100") || m.contains("server died")
                || m.contains("not valid") || m.contains("malformed")) {
            return ERR_SOURCE_DEAD;
        }
        return ERR_UNKNOWN;
    }

    /**
     * 按错误类别分派处置动作。
     *
     * - network / behind_live / playlist_stuck：源本身没问题，重试即可（换线路无意义）
     * - decode：换引擎（硬解 → 软解 → IJK），换线路解决不了解码器问题
     * - source_dead：源确实失效，换线路
     * - no_video_track：放宽分辨率限制后重试一次
     *
     * @param useIjk 当前引擎是否为 IJK，决定重试时回到哪个播放入口
     */
    private void handlePlaybackError(int kind, boolean useIjk) {
        Channel ch = safeCurrentChannel("handlePlaybackError");

        // 已在播放中被中断：优先原地恢复，不换线路（换线路会打断正在观看的画面）
        boolean wasPlaying = mVideoRendered || mAudioRendered;

        switch (kind) {
            case ERR_BEHIND_LIVE:
                Log.w(TAG, "err_behind_live_retry_same_source");
                postPlaybackRetry(500, useIjk);
                return;

            case ERR_DECODE:
                Log.w(TAG, "err_decode_switch_engine");
                rememberFailedCodecIfAny();
                if (useIjk) {
                    // IJK 侧解码失败：IJK 已是最后一级，只能换线路
                    handleSourceDeadOrExhausted(ch, useIjk);
                } else {
                    switchPlayerToIjk();
                }
                return;

            case ERR_NO_VIDEO_TRACK:
                if (!mVideoSizeLimitRelaxed) {
                    mVideoSizeLimitRelaxed = true;
                    Log.w(TAG, "err_no_video_track_relax_size_limit");
                    showCenterMessage("正在尝试兼容模式...", 2500);
                    if (useIjk) {
                        playCurrentWithIjk();
                    } else {
                        initExoPlayer();
                        playCurrentWithExo();
                    }
                    return;
                }
                handleSourceDeadOrExhausted(ch, useIjk);
                return;

            case ERR_NETWORK:
                if (wasPlaying) {
                    mPlaybackRecoverCount++;
                    if (mPlaybackRecoverCount <= MAX_PLAYBACK_RECOVER) {
                        Log.w(TAG, "err_network_recover_retry=" + mPlaybackRecoverCount + "/" + MAX_PLAYBACK_RECOVER);
                        postPlaybackRetry(800, useIjk);
                        return;
                    }
                    mPlaybackRecoverCount = 0;
                    handleSourceDeadOrExhausted(ch, useIjk);
                    return;
                }
                // 起播阶段就网络失败：短重试一次，再考虑换线路
                mPlaylistStuckRetryCount++;
                if (mPlaylistStuckRetryCount <= MAX_PLAYLIST_STUCK_RETRY) {
                    Log.w(TAG, "err_network_startup_retry=" + mPlaylistStuckRetryCount + "/" + MAX_PLAYLIST_STUCK_RETRY);
                    postPlaybackRetry(1500, useIjk);
                    return;
                }
                mPlaylistStuckRetryCount = 0;
                handleSourceDeadOrExhausted(ch, useIjk);
                return;

            case ERR_PLAYLIST_STUCK:
                mPlaylistStuckRetryCount++;
                mPlaybackRecoverCount = 0;
                if (mPlaylistStuckRetryCount <= MAX_PLAYLIST_STUCK_RETRY) {
                    Log.w(TAG, "err_playlist_stuck_retry=" + mPlaylistStuckRetryCount + "/" + MAX_PLAYLIST_STUCK_RETRY);
                    postPlaybackRetry(1500, useIjk);
                    return;
                }
                Log.w(TAG, "err_playlist_stuck_exhausted");
                mPlaylistStuckRetryCount = 0;
                handleSourceDeadOrExhausted(ch, useIjk);
                return;

            case ERR_SOURCE_DEAD:
                Log.w(TAG, "err_source_dead_switch_line");
                handleSourceDeadOrExhausted(ch, useIjk);
                return;

            default:
                if (wasPlaying) {
                    mPlaybackRecoverCount++;
                    if (mPlaybackRecoverCount <= MAX_PLAYBACK_RECOVER) {
                        Log.w(TAG, "err_unknown_recover_retry=" + mPlaybackRecoverCount);
                        postPlaybackRetry(800, useIjk);
                        return;
                    }
                    mPlaybackRecoverCount = 0;
                }
                handleSourceDeadOrExhausted(ch, useIjk);
        }
    }

    /** 源确实不可用：换线路；没有可换的线路则提示维护中。 */
    private void handleSourceDeadOrExhausted(Channel ch, boolean useIjk) {
        boolean switched = switchToNextLine(true);
        if (switched) {
            Log.i(TAG, "auto_switch_line on_error");
            return;
        }
        if (ch != null && ch.lines.size() <= 1) {
            mSingleLineRetryCount++;
            if (mSingleLineRetryCount <= MAX_SINGLE_LINE_RETRY) {
                Log.w(TAG, "single_line_retry=" + mSingleLineRetryCount + "/" + MAX_SINGLE_LINE_RETRY);
                postPlaybackRetry(2000, useIjk);
                return;
            }
        }
        showCenterMessage("本线路临时维护中......", 0);
    }

    private void startBlackscreenDetection() {
        handler.removeCallbacks(blackscreenCheckRunnable);
        if (mBlackscreenDetectInProgress) return;
        mBlackscreenDetectInProgress = true;
        handler.postDelayed(blackscreenCheckRunnable, BLACK_SCREEN_CHECK_DELAY);
        Log.i(TAG, "blackscreen_detection_started delay=" + BLACK_SCREEN_CHECK_DELAY
                + " videoRendered=" + mVideoRendered + " audioRendered=" + mAudioRendered);
    }

    private void switchPlayerToIjk() {
        if (mUseIjkPlayer) return;
        // Android 5.0+ 先在 ExoPlayer 内部逐级降级；4.4 上 IJK 是主力引擎，保持直接切换
        if (Build.VERSION.SDK_INT >= 21 && degradeExoBeforeIjk()) return;
        // 用户显式选择软解时忽略崩溃黑名单，保证拉黑后仍可手动恢复
        if (sIjkCrashed && !PLAYBACK_MODE_SW.equals(playbackMode)) {
            Log.w(TAG, "switch_to_ijk_blocked_previous_native_crash_use_exo_ffmpeg");
            if (Build.VERSION.SDK_INT < 21 && !sVideoDecodeFailed) {
                Log.i(TAG, "switch_to_ijk_blocked_api19_rebuild_exo_with_ffmpeg");
                sVideoDecodeFailed = true;
                initExoPlayer();
                playCurrentWithExo();
            } else if (Build.VERSION.SDK_INT >= 21) {
                showCenterMessage("当前设备解码器不可用，请手动切换解码模式", 5000);
            }
            return;
        }
        if (mIjkPlayerRetryCount >= MAX_IJK_RETRY) {
            Log.w(TAG, "ijk_player_max_retry_reached abort_switch");
            showCenterMessage("自动播放器切换失败，请手动切换解码模式", 5000);
            mIjkPlayerRetryCount = 0;
            return;
        }
        mIjkPlayerRetryCount++;
        Log.i(TAG, "switch_to_ijk retry=" + mIjkPlayerRetryCount + "/" + MAX_IJK_RETRY);
        showCenterMessage("检测到黑屏，正在切换播放器...", 2500);
        cancelPendingRetry("engine_switch");
        handler.removeCallbacks(blackscreenCheckRunnable);
        mBlackscreenDetectInProgress = false;
        mUseIjkPlayer = true;
        initIjkPlayer();
        playCurrentWithIjk();
    }

    private void switchPlayerBackToExo() {
        if (!mUseIjkPlayer) return;
        Log.i(TAG, "switch_back_to_exo");
        releasePlayer();
        mUseIjkPlayer = false;
        if (playerView != null) {
            playerView.setVisibility(View.VISIBLE);
        }
        if (mIjkSurfaceView != null) {
            mIjkSurfaceView.setVisibility(View.GONE);
        }
        initExoPlayer();
        playCurrentWithExo();
    }

    private void initIjkPlayer() {
        // 用户显式选择软解时忽略崩溃黑名单，保证拉黑后仍可手动恢复
        if (sIjkCrashed && !PLAYBACK_MODE_SW.equals(playbackMode)) {
            Log.w(TAG, "init_ijk_player_blocked_previous_native_crash_fallback_exo");
            mUseIjkPlayer = false;
            initExoPlayer();
            return;
        }
        if (!IjkPlayerHelper.isAvailable()) {
            Log.w(TAG, "init_ijk_player_but_native_not_available_fallback_exo");
            mUseIjkPlayer = false;
            initExoPlayer();
            return;
        }
        Log.i(TAG, "init_ijk_player_surfaceview_mode");
        releasePlayer();
        if (mIjkSurfaceView == null) {
            mIjkSurfaceView = new android.view.SurfaceView(this);
            mIjkSurfaceView.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (mIjkSurfaceView.getParent() == null) {
            root.addView(mIjkSurfaceView, 0);
        }
        if (playerView != null) {
            playerView.setVisibility(View.GONE);
        }
        mIjkSurfaceView.setVisibility(View.VISIBLE);
        if (mIjkPlayer == null) {
            mIjkPlayer = new IjkPlayerHelper(mIjkSurfaceView, new IjkPlayerHelper.IjkPlayerCallback() {
                @Override
                public void onPrepared() {
                    Log.i(TAG, "ijk_on_prepared");
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            updateStatus();
                        }
                    });
                }

                @Override
                public void onError(final String msg) {
                    Log.e(TAG, "ijk_on_error msg=" + msg + " videoRendered=" + mVideoRendered);
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            // IJK 只给字符串，按关键字归类后走同一套分级处置
                            int kind = classifyIjkError(msg);
                            Log.e(TAG, "ijk_error_classified kind=" + errorKindName(kind));
                            handlePlaybackError(kind, true);
                        }
                    });
                }

                @Override
                public void onInfo(int what, int extra) {
                    if (what == tv.danmaku.ijk.media.player.IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                mVideoRendered = true;
                                if (loadingOverlay != null && loadingOverlay.getVisibility() == View.VISIBLE) {
                                    loadingOverlay.setVisibility(View.GONE);
                                }
                                overlayText.setVisibility(View.GONE);
                                handler.removeCallbacks(hideOverlayRunnable);
                                resetAbnormalExitCount();
                                Log.i(TAG, "ijk_first_frame_rendered");
                            }
                        });
                    }
                }

                @Override
                public void onCompletion() {
                    Log.i(TAG, "ijk_on_completion");
                }

                @Override
                public void onVideoSizeChanged(int width, int height) {
                    Log.i(TAG, "ijk_video_size_changed w=" + width + " h=" + height);
                }
            });
        }
    }

    private void playCurrentWithIjk() {
        mVideoRendered = false;
        mAudioRendered = false;
        mNoVideoTrackReported = false;
        handler.removeCallbacks(blackscreenCheckRunnable);
        mBlackscreenDetectInProgress = false;
        if (channels.isEmpty() || mIjkPlayer == null) return;
        Channel ch = safeCurrentChannel("playCurrentWithIjk");
        if (ch == null) return;
        markPlaybackEngine(ENGINE_IJK);
        persistCurrentChannelIndex();
        showPlaybackOverlay();
        updateStatus();

        if (ch.lines.isEmpty()) {
            Log.w(TAG, "channel_no_lines name=" + ch.name);
            return;
        }

        sortLinesByLatency(ch);
        pickBestLineIfAuto(ch);

        int lineIdx = Math.min(ch.currentLineIndex, ch.lines.size() - 1);
        if (lineIdx < 0) lineIdx = 0;
        StreamLine line = ch.lines.get(lineIdx);
        String url = line.url;

        String latStr = !line.checked ? "?" : (!line.good ? "TIMEOUT" : line.latencyMs + "ms");
        Log.i(TAG, "ijk_play index=" + currentIndex + " name=" + ch.name
                + " line=" + (lineIdx + 1) + "/" + ch.lines.size()
                + " lat=" + latStr
                + " url=" + url);

        if (url == null || url.isEmpty()) return;
        // 自动模式在 Android 4.4 使用 IJK 硬解；只有用户明确选择“软解”才关闭 MediaCodec。
        mIjkPlayer.setHardwareDecodeEnabled(!PLAYBACK_MODE_SW.equals(playbackMode));
        mIjkPlayer.playUrl(url);
    }

    /**
     * 安全获取当前频道。
     *
     * 后台探测会周期性重建 channels（长度可能骤减），而换台与延迟重试任务持有旧的
     * currentIndex，直接 channels.get(currentIndex) 会抛 IndexOutOfBoundsException
     * 并让主线程崩溃。索引越界时返回 null，由调用方决定跳过本次操作。
     */
    private Channel safeCurrentChannel(String caller) {
        if (channels == null || channels.isEmpty()) return null;
        if (currentIndex < 0 || currentIndex >= channels.size()) {
            Log.w(TAG, "channel_index_out_of_range caller=" + caller
                    + " index=" + currentIndex + " size=" + channels.size());
            return null;
        }
        return channels.get(currentIndex);
    }

    /**
     * 启动时恢复引擎崩溃记忆。
     *
     * native 崩溃（SIGSEGV）无法被 Java 层捕获，也不会走 onDestroy，因此用
     * "上次会话是否正常结束" 反推。但 force-stop、系统低内存回收同样不会走 onDestroy，
     * 单次异常退出不能判定引擎有问题，所以要求连续多次异常退出、且期间从未成功
     * 渲染过首帧，才把对应引擎记入黑名单。
     */
    private void restoreCrashMemory() {
        boolean sessionAlive = preferences.getBoolean(PREF_SESSION_ALIVE, false);
        String lastEngine = preferences.getString(PREF_LAST_ENGINE, "");
        boolean ijkCrashed = preferences.getBoolean(PREF_IJK_CRASHED, false);
        boolean exoHwFailed = preferences.getBoolean(PREF_EXO_HW_FAILED, false);
        boolean exoCrashed = preferences.getBoolean(PREF_EXO_CRASHED, false);
        int abnormal = preferences.getInt(PREF_ABNORMAL_EXIT_COUNT, 0);
        int exoAbnormal = preferences.getInt(PREF_EXO_ABNORMAL_EXIT_COUNT, 0);

        if (!sessionAlive) {
            // 上次正常退出：重置计数
            if (abnormal != 0) preferences.edit().putInt(PREF_ABNORMAL_EXIT_COUNT, 0).apply();
            if (exoAbnormal != 0) preferences.edit().putInt(PREF_EXO_ABNORMAL_EXIT_COUNT, 0).apply();
        } else if (ENGINE_IJK.equals(lastEngine)) {
            abnormal++;
            preferences.edit().putInt(PREF_ABNORMAL_EXIT_COUNT, abnormal).apply();
            if (abnormal >= ABNORMAL_EXIT_THRESHOLD) {
                ijkCrashed = true;
                preferences.edit().putBoolean(PREF_IJK_CRASHED, true).apply();
                Log.w(TAG, "ijk_crash_inferred abnormal_exits=" + abnormal + " block_ijk");
            } else {
                Log.w(TAG, "abnormal_exit_detected engine=ijk count=" + abnormal + " not_blocking_yet");
            }
        } else if (ENGINE_EXO.equals(lastEngine)) {
            exoAbnormal++;
            preferences.edit().putInt(PREF_EXO_ABNORMAL_EXIT_COUNT, exoAbnormal).apply();
            if (exoAbnormal >= ABNORMAL_EXIT_THRESHOLD) {
                exoCrashed = true;
                preferences.edit().putBoolean(PREF_EXO_CRASHED, true).apply();
                Log.w(TAG, "exo_crash_inferred abnormal_exits=" + exoAbnormal + " block_exo_use_ijk");
            } else {
                Log.w(TAG, "abnormal_exit_detected engine=exo count=" + exoAbnormal + " not_blocking_yet");
            }
        }
        sIjkCrashed = ijkCrashed;
        sExoHardwareFailed = exoHwFailed;
        sExoCrashed = exoCrashed;

        // 标记本会话开始；正常退出时由 onDestroy 清除
        preferences.edit().putBoolean(PREF_SESSION_ALIVE, true).apply();

        String lastCrash = preferences.getString(PREF_LAST_CRASH, "");
        if (lastCrash != null && !lastCrash.isEmpty()) {
            Log.w(TAG, "previous_crash_summary: " + lastCrash);
        }
        Log.i(TAG, "crash_memory_restored ijkBlocked=" + sIjkCrashed
                + " exoBlocked=" + sExoCrashed
                + " exoHwFailed=" + sExoHardwareFailed + " lastEngine=" + lastEngine
                + " abnormalExits=" + abnormal + " exoAbnormalExits=" + exoAbnormal);
    }

    /** 引擎成功渲染首帧后调用：证明该引擎在本机可用，清零异常退出计数。 */
    private void resetAbnormalExitCount() {
        if (preferences.getInt(PREF_ABNORMAL_EXIT_COUNT, 0) != 0
                || preferences.getInt(PREF_EXO_ABNORMAL_EXIT_COUNT, 0) != 0) {
            preferences.edit()
                    .putInt(PREF_ABNORMAL_EXIT_COUNT, 0)
                    .putInt(PREF_EXO_ABNORMAL_EXIT_COUNT, 0)
                    .apply();
            Log.i(TAG, "abnormal_exit_count_reset_on_first_frame");
        }
    }

    /** 记录当前使用的播放引擎，供下次启动判断崩溃归属。 */
    private void markPlaybackEngine(String engine) {
        if (engine.equals(preferences.getString(PREF_LAST_ENGINE, ""))) return;
        preferences.edit().putString(PREF_LAST_ENGINE, engine).apply();
    }

    /**
     * 记录 Java 层未捕获异常，供下次启动排查。
     * 用 commit() 同步落盘：进程即将终止，apply() 的异步写入会丢失。
     */
    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringBuilder sb = new StringBuilder();
                    sb.append("thread=").append(t.getName())
                            .append(" engine=").append(mUseIjkPlayer ? ENGINE_IJK : ENGINE_EXO)
                            .append(" sdk=").append(Build.VERSION.SDK_INT)
                            .append(" index=").append(currentIndex)
                            .append(" size=").append(channels.size())
                            .append(" err=").append(e.getClass().getName())
                            .append(": ").append(e.getMessage());
                    StackTraceElement[] st = e.getStackTrace();
                    for (int i = 0; i < Math.min(8, st.length); i++) {
                        sb.append("\n  at ").append(st[i]);
                    }
                    preferences.edit().putString(PREF_LAST_CRASH, sb.toString()).commit();
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    /**
     * 把上次会话的崩溃摘要与设备信息上报到服务端。
     *
     * 5.1 这类 native 断言崩溃没有 tombstone 可查，只能靠设备自己把上下文带回来。
     * 上报走 app_log_upload，不带 app 参数以跳过 RC4/签名校验——崩溃日志不敏感，
     * 且加密失败会让上报静默失效。同一份摘要只上报一次，避免重复刷日志。
     */
    private void reportPendingCrashLog() {
        final String crash = preferences.getString(PREF_LAST_CRASH, "");
        if (crash == null || crash.isEmpty()) return;
        final String digest = String.valueOf(crash.hashCode()) + "_" + crash.length();
        if (digest.equals(preferences.getString(PREF_CRASH_REPORTED, ""))) {
            Log.i(TAG, "crash_report_skipped_already_sent");
            return;
        }
        final String model = Build.MODEL == null ? "unknown" : Build.MODEL;
        final String androidVer = Build.VERSION.RELEASE + " (sdk " + Build.VERSION.SDK_INT + ")";
        final String uid = getDeviceId();
        final int autoStart = autoStartOnBoot ? 1 : 0;
        final StringBuilder body = new StringBuilder();
        body.append("app=com.lwtdzh.yangshipinwrapper4tv\n")
                .append("version=").append(appVersionName()).append("\n")
                .append("abi=").append(Build.CPU_ABI == null ? "" : Build.CPU_ABI).append("\n")
                .append("engine=").append(preferences.getString(PREF_LAST_ENGINE, "")).append("\n")
                .append("abnormal_exits=").append(preferences.getInt(PREF_ABNORMAL_EXIT_COUNT, 0)).append("\n")
                .append("exo_abnormal_exits=").append(preferences.getInt(PREF_EXO_ABNORMAL_EXIT_COUNT, 0)).append("\n")
                .append("codec_blacklist=").append(preferences.getString(PREF_CODEC_BLACKLIST, "")).append("\n")
                .append("--- crash ---\n")
                .append(crash);

        new Thread(new Runnable() {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                HttpURLConnection conn = null;
                try {
                    URL url = new URL("http://ry.400239.com/api.php?act=" + CRASH_LOG_ACT);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                    String payload = "uid=" + java.net.URLEncoder.encode(uid, "UTF-8")
                            + "&model=" + java.net.URLEncoder.encode(model, "UTF-8")
                            + "&android_ver=" + java.net.URLEncoder.encode(androidVer, "UTF-8")
                            + "&auto_start=" + autoStart
                            + "&log=" + java.net.URLEncoder.encode(body.toString(), "UTF-8");
                    java.io.OutputStream os = conn.getOutputStream();
                    os.write(payload.getBytes("UTF-8"));
                    os.flush();
                    try { os.close(); } catch (Throwable ignored) {}
                    int code = conn.getResponseCode();
                    if (code >= 200 && code < 300) {
                        preferences.edit().putString(PREF_CRASH_REPORTED, digest).apply();
                        Log.i(TAG, "crash_report_sent code=" + code + " digest=" + digest);
                    } else {
                        Log.w(TAG, "crash_report_http_failed code=" + code);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "crash_report_failed: " + t.getClass().getSimpleName());
                } finally {
                    if (conn != null) {
                        try { conn.disconnect(); } catch (Throwable ignored) {}
                    }
                }
            }
        }, "CrashReport").start();
    }

    private String appVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /**
     * 同步 codec 交互与 queueing 是 ExoPlayer 的实验性开关，官方仅建议用于规避
     * 特定芯片的 bug。全局开启会在低配设备上串行化编解码交互，造成起播阻塞甚至死锁，
     * 因此改为白名单：仅在已知问题芯片/机型上开启。
     */
    private static boolean needsSyncCodecQueue() {
        String model = Build.MODEL == null ? "" : Build.MODEL.toLowerCase();
        String hardware = Build.HARDWARE == null ? "" : Build.HARDWARE.toLowerCase();
        String[] keywords = {"hi3798", "hi3796", "hisi", "amlogic", "s905", "s912", "rk32", "rk33"};
        for (String k : keywords) {
            if (model.contains(k) || hardware.contains(k)) return true;
        }
        return false;
    }

    /** 低配设备判定：堆不超过 256MB 或双核及以下。 */
    private static boolean isLowMemDevice() {
        long totalMemBytes = java.lang.Runtime.getRuntime().maxMemory();
        int cpuCount = Runtime.getRuntime().availableProcessors();
        return (totalMemBytes > 0 && totalMemBytes <= 256 * 1024 * 1024) || cpuCount <= 2;
    }

    /**
     * 过滤掉会让进程直接死亡的解码器组件。
     *
     * Android 5.1 的 ACodec::configureCodec 在收到非法 eEncoding 时会走到
     * ACodec.cpp 的断言（"Should not be here."），触发 SIGILL，整个进程终止，
     * Java 层完全无法捕获。部分 ROM 注入的 OMX.ffmpeg.* 组件正是返回这类非法值，
     * 且它们登记的 mime（如 audio/mpeg-L2）常不在系统 ACodec 的映射表内。
     * 宁可不用这类组件：返回空列表只会让对应轨道被禁用，不会崩溃。
     */
    private com.google.android.exoplayer2.mediacodec.MediaCodecSelector buildSafeMediaCodecSelector() {
        return new com.google.android.exoplayer2.mediacodec.MediaCodecSelector() {
            @Override
            public List<com.google.android.exoplayer2.mediacodec.MediaCodecInfo> getDecoderInfos(
                    String mimeType, boolean requiresSecureDecoder, boolean requiresTunnelingDecoder)
                    throws com.google.android.exoplayer2.mediacodec.MediaCodecUtil.DecoderQueryException {
                List<com.google.android.exoplayer2.mediacodec.MediaCodecInfo> infos =
                        com.google.android.exoplayer2.mediacodec.MediaCodecUtil.getDecoderInfos(
                                mimeType, requiresSecureDecoder, requiresTunnelingDecoder);
                List<com.google.android.exoplayer2.mediacodec.MediaCodecInfo> safe = new ArrayList<>();
                List<com.google.android.exoplayer2.mediacodec.MediaCodecInfo> blacklisted = new ArrayList<>();
                for (com.google.android.exoplayer2.mediacodec.MediaCodecInfo info : infos) {
                    if (info == null || info.name == null) continue;
                    if (info.name.startsWith(UNSAFE_CODEC_PREFIX)) {
                        Log.w(TAG, "unsafe_codec_filtered name=" + info.name + " mime=" + mimeType);
                        continue;
                    }
                    if (sCodecBlacklist.contains(info.name)) {
                        Log.w(TAG, "blacklisted_codec_skipped name=" + info.name + " mime=" + mimeType);
                        blacklisted.add(info);
                        continue;
                    }
                    safe.add(info);
                }
                // 记录视频轨首选解码器：解码失败时由 rememberFailedCodecIfAny 写入黑名单
                if (mimeType != null && mimeType.startsWith("video/") && !safe.isEmpty()) {
                    mLastVideoCodecName = safe.get(0).name;
                }
                if (safe.isEmpty() && !blacklisted.isEmpty()) {
                    // 全部候选都被拉黑说明黑名单本身有问题，宁可回退到黑名单解码器，
                    // 也不要让该轨道彻底没有解码器（会变成黑屏且无法自愈）。
                    Log.w(TAG, "codec_blacklist_overridden_all_filtered mime=" + mimeType
                            + " fallback=" + blacklisted.size());
                    return blacklisted;
                }
                return safe;
            }
        };
    }

    /** 从 prefs 恢复解码器黑名单。 */
    private void restoreCodecBlacklist() {
        sCodecBlacklist.clear();
        String raw = preferences.getString(PREF_CODEC_BLACKLIST, "");
        if (raw == null || raw.isEmpty()) return;
        for (String name : raw.split("\n")) {
            String n = name.trim();
            if (!n.isEmpty()) sCodecBlacklist.add(n);
        }
        if (!sCodecBlacklist.isEmpty()) {
            Log.w(TAG, "codec_blacklist_restored count=" + sCodecBlacklist.size()
                    + " names=" + sCodecBlacklist);
        }
    }

    private void persistCodecBlacklist() {
        StringBuilder sb = new StringBuilder();
        for (String n : sCodecBlacklist) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(n);
        }
        preferences.edit().putString(PREF_CODEC_BLACKLIST, sb.toString()).apply();
    }

    /**
     * 记录最近一次实际选用的视频解码器，解码失败时把它写进黑名单。
     *
     * MediaCodecSelector 是唯一能稳定拿到"这次会选哪个解码器"的位置，所以在查询时
     * 顺手记下首选组件名；真正确认失败是在 handlePlaybackError 的 ERR_DECODE 分支。
     */
    private void rememberFailedCodecIfAny() {
        String name = mLastVideoCodecName;
        if (name == null || name.isEmpty()) return;
        if (sCodecBlacklist.contains(name)) return;
        sCodecBlacklist.add(name);
        persistCodecBlacklist();
        Log.w(TAG, "codec_blacklisted name=" + name + " total=" + sCodecBlacklist.size());
    }

    /**
     * Android 5.0+ 的降级链：切到 IJK 之前先在 ExoPlayer 内部逐级降级。
     * 顺序：放宽视频尺寸限制 → FFmpeg 软解 → IJK。
     *
     * @return true 表示已执行某一级降级并触发重试，调用方不应继续切 IJK
     */
    private boolean degradeExoBeforeIjk() {
        if (!mVideoSizeLimitRelaxed && isLowMemDevice()) {
            mVideoSizeLimitRelaxed = true;
            Log.w(TAG, "degrade_step1_relax_video_size_limit");
            showCenterMessage("正在尝试兼容模式...", 2500);
            initExoPlayer();
            playCurrentWithExo();
            return true;
        }
        if (!sExoHardwareFailed) {
            sExoHardwareFailed = true;
            preferences.edit().putBoolean(PREF_EXO_HW_FAILED, true).apply();
            Log.w(TAG, "degrade_step2_exo_hw_failed_use_ffmpeg_soft_decode");
            showCenterMessage("硬解不可用，正在切换软解...", 2500);
            initExoPlayer();
            playCurrentWithExo();
            return true;
        }
        return false;
    }

    /**
     * 延迟重试播放。
     *
     * 两条保护：
     * 1. 单一重试槽位——新重试入队前先撤销已排队的旧重试，避免多类重试链（播放中断、
     *    播放列表卡住、单线路重试）叠加成重试风暴。
     * 2. 列表版本号校验——后台探测重建列表后，用过期索引重试会越界崩溃。
     */
    private void postPlaybackRetry(final long delayMs, final boolean useIjk) {
        cancelPendingRetry("superseded");
        final int version = channelListVersion;
        final long token = ++mPendingRetryToken;
        final Runnable r = new Runnable() {
            @Override
            public void run() {
                if (token != mPendingRetryToken) {
                    Log.i(TAG, "playback_retry_skipped_superseded token=" + token
                            + " current=" + mPendingRetryToken);
                    return;
                }
                mPendingRetryRunnable = null;
                if (version != channelListVersion) {
                    Log.i(TAG, "playback_retry_skipped_list_changed version=" + version
                            + " current=" + channelListVersion);
                    return;
                }
                if (useIjk) {
                    playCurrentWithIjk();
                } else {
                    playCurrentWithExo();
                }
            }
        };
        mPendingRetryRunnable = r;
        handler.postDelayed(r, delayMs);
    }

    /** 撤销排队中的重试。换台、换线路、切换引擎与 Activity 销毁时都要调用。 */
    private void cancelPendingRetry(String reason) {
        if (mPendingRetryRunnable != null) {
            handler.removeCallbacks(mPendingRetryRunnable);
            mPendingRetryRunnable = null;
            Log.i(TAG, "playback_retry_cancelled reason=" + reason);
        }
        // 令牌自增让已经 post 的旧任务即使执行也立即返回
        mPendingRetryToken++;
    }

    /**
     * 仅在值变化时写入当前频道索引。
     * 换台路径高频调用，SharedPreferences.apply() 会触发整个 XML 文件重写，
     * 值未变时跳过可省掉这部分 IO。
     */
    private void persistCurrentChannelIndex() {
        String value = String.valueOf(currentIndex);
        if (value.equals(lastPersistedChannelPid)) return;
        lastPersistedChannelPid = value;
        preferences.edit().putString(PREF_CHANNEL_PID, value).apply();
    }

    private void stopPlayer() {
        if (mUseIjkPlayer) {
            if (mIjkPlayer != null) mIjkPlayer.stop();
        } else {
            if (exoPlayer != null) exoPlayer.stop();
        }
    }

    private void releasePlayer() {
        // 两套引擎都显式释放，避免自动/手动切换时旧引擎在后台继续解码并占用 Native 内存。
        if (mIjkPlayer != null) {
            mIjkPlayer.release();
            mIjkPlayer = null;
        }
        if (exoPlayer != null) {
            try { exoPlayer.stop(); } catch (Throwable ignored) {}
            try { exoPlayer.release(); } catch (Throwable ignored) {}
            exoPlayer = null;
        }
    }

    private void trySetMediaCodecLowLatency() {
        if (Build.VERSION.SDK_INT < 28 || exoPlayer == null) return;
        try {
            // renderers 字段位于实现类 ExoPlayerImpl 上，ExoPlayer 本身是接口，
            // 直接用 ExoPlayer.class 取字段会抛 NoSuchFieldException。
            java.lang.reflect.Field renderersField = exoPlayer.getClass().getDeclaredField("renderers");
            renderersField.setAccessible(true);
            Object[] renderers = (Object[]) renderersField.get(exoPlayer);
            if (renderers == null) return;
            Class<?> codecClass = Class.forName("android.media.MediaCodec");
            java.lang.reflect.Field lowLatencyField = codecClass.getField("MEDIA_PERFORMANCE_MODE_LOW_LATENCY");
            final int LOW_LATENCY = lowLatencyField.getInt(null);
            java.lang.reflect.Field powerSavingField = codecClass.getField("MEDIA_PERFORMANCE_MODE_POWER_SAVING");
            final int POWER_SAVING = powerSavingField.getInt(null);
            java.lang.reflect.Method setPerformanceMode = codecClass.getMethod("setPerformanceMode", int.class);
            for (Object renderer : renderers) {
                if (renderer == null) continue;
                String cn = renderer.getClass().getName();
                if (!cn.contains("MediaCodecVideoRenderer") && !cn.contains("MediaCodecAudioRenderer")) {
                    continue;
                }
                try {
                    java.lang.reflect.Method getCodec = renderer.getClass().getDeclaredMethod("getCodec");
                    getCodec.setAccessible(true);
                    Object codec = getCodec.invoke(renderer);
                    if (codec != null && codecClass.isInstance(codec)) {
                        try {
                            setPerformanceMode.invoke(codec, LOW_LATENCY);
                            Log.i(TAG, "exo_android9_mediacodec_low_latency_set on "
                                    + (cn.contains("Video") ? "video" : "audio"));
                        } catch (Throwable ignored) {
                            try {
                                setPerformanceMode.invoke(codec, POWER_SAVING);
                            } catch (Throwable ignored2) {}
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Log.d(TAG, "exo_low_latency_reflect_failed: " + t.getMessage());
        }
    }

    private boolean playerIsPlaying() {
        if (mUseIjkPlayer) {
            return mIjkPlayer != null && mIjkPlayer.isPlaying();
        } else {
            if (exoPlayer != null) {
                int state = exoPlayer.getPlaybackState();
                return state == Player.STATE_READY || state == Player.STATE_BUFFERING;
            }
            return false;
        }
    }

    private static final int M3U_MAX_RETRY = 5;
    private static final long M3U_RETRY_INTERVAL_MS = 4000L;

    private boolean isNetworkReady() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            @SuppressWarnings("deprecation")
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni != null && ni.isConnected()) return true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                if (cm.getActiveNetwork() != null) return true;
                Network[] nets = cm.getAllNetworks();
                if (nets != null) {
                    for (Network n : nets) {
                        if (cm.getNetworkCapabilities(n) != null) return true;
                    }
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private void loadM3uList() {
        loadM3uListWithRetry(0);
    }

    private void loadM3uListWithRetry(final int attempt) {
        if (attempt > 0) {
            Log.i(TAG, "m3u_retry attempt=" + attempt);
            showOverlay("频道列表加载失败，第 " + attempt + " 次重试...", false);
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!isNetworkReady()) {
                        Log.i(TAG, "m3u_network_not_ready, wait 3s then retry");
                        Thread.sleep(3000);
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                loadM3uListWithRetry(attempt + 1);
                            }
                        });
                        return;
                    }
                    HttpURLConnection conn = (HttpURLConnection) new URL(M3U_URL).openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(15000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    int code = conn.getResponseCode();
                    Log.i(TAG, "m3u_http_code=" + code + " attempt=" + attempt);
                    if (code != 200) {
                        throw new IOException("HTTP " + code);
                    }
                    InputStream is = conn.getInputStream();
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = is.read(buf)) != -1) {
                        baos.write(buf, 0, r);
                    }
                    is.close();
                    final String content = new String(baos.toByteArray(), Charset.forName("UTF-8"));
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            parseM3u8(content);
                        }
                    });
                } catch (final Exception e) {
                    Log.e(TAG, "m3u_load_failed attempt=" + attempt, e);
                    if (attempt < M3U_MAX_RETRY) {
                        long wait = M3U_RETRY_INTERVAL_MS * (attempt + 1);
                        final int nextAttempt = attempt + 1;
                        handler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                loadM3uListWithRetry(nextAttempt);
                            }
                        }, wait);
                    } else {
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                showOverlay("频道列表加载失败: " + e.getMessage() + "\n点击重试按钮", true);
                            }
                        });
                    }
                }
            }
        }).start();
    }

    // 预编译正则：normalizeChannelName 对每条 M3U 记录调用，避免重复 Pattern.compile
    private static final java.util.regex.Pattern P_BRACKET_PREFIX =
            java.util.regex.Pattern.compile("^\\[[^\\]]*\\]\\s*");
    private static final java.util.regex.Pattern P_PAREN_SUFFIX =
            java.util.regex.Pattern.compile("[\\(（][^\\)）]*[\\)）]");
    private static final java.util.regex.Pattern P_CN_QUALITY_TRAIL =
            java.util.regex.Pattern.compile("\\s*[-_\\s]\\s*(高清|超清|蓝光|流畅|原画|极速|标清|原画|低码|高码)\\b");
    private static final java.util.regex.Pattern P_CN_QUALITY_LEAD =
            java.util.regex.Pattern.compile("\\b(高清|超清|蓝光|流畅|原画|极速|标清)\\b\\s*[-_]?\\s*");
    private static final java.util.regex.Pattern P_EN_QUALITY_TRAIL =
            java.util.regex.Pattern.compile("\\s*[-_]\\s*(HD|FHD|4K|SD|LD|原画)\\b");
    private static final java.util.regex.Pattern P_EN_QUALITY_LEAD =
            java.util.regex.Pattern.compile("\\b(HD|FHD|4K|SD|LD)\\b\\s*[-_]?\\s*");
    private static final java.util.regex.Pattern P_NUMBER_SUFFIX =
            java.util.regex.Pattern.compile("\\s*[-_]\\s*\\d+[号号频道]?\\s*$");
    private static final java.util.regex.Pattern P_MULTI_SPACE =
            java.util.regex.Pattern.compile("\\s+");
    private static final java.util.regex.Pattern P_CCTV =
            java.util.regex.Pattern.compile("(?i)^(CCTV)\\s*[-_\\s]*(\\d+).*");

    private String normalizeChannelName(String raw) {
        if (raw == null) return "";
        String n = raw.trim();
        n = P_BRACKET_PREFIX.matcher(n).replaceAll("");
        n = P_PAREN_SUFFIX.matcher(n).replaceAll("");
        n = P_CN_QUALITY_TRAIL.matcher(n).replaceAll("");
        n = P_CN_QUALITY_LEAD.matcher(n).replaceAll("");
        n = P_EN_QUALITY_TRAIL.matcher(n).replaceAll("");
        n = P_EN_QUALITY_LEAD.matcher(n).replaceAll("");
        n = P_NUMBER_SUFFIX.matcher(n).replaceAll("");
        n = P_MULTI_SPACE.matcher(n).replaceAll(" ").trim();
        java.util.regex.Matcher cctv = P_CCTV.matcher(n);
        if (cctv.matches()) {
            n = cctv.group(1).toUpperCase() + "-" + cctv.group(2);
        }
        return n;
    }

    private String canonicalDisplayName(String normalized) {
        if (CHANNEL_NAME_MAP.containsKey(normalized)) return CHANNEL_NAME_MAP.get(normalized);
        return normalized;
    }

    private String rewriteGroup(String rawGroup, String channelName) {
        if (rawGroup == null) rawGroup = "默认";
        if (rawGroup.equals("更新时间")) return null;

        if (channelName != null && channelName.contains("卫视")) return "卫视";

        if (rawGroup.equals("央视频道")) return "央视频";
        if (rawGroup.equals("卫视频道")) return "卫视";

        if (rawGroup.equals("地方频道")) {
            String prov = findProvinceByChannelName(channelName);
            if (prov != null) return prov;
            return "地方频道";
        }

        if (rawGroup.contains("景观") || rawGroup.contains("风景")) {
            String prov = findProvinceByGroup(rawGroup);
            if (prov != null) return prov;
        }

        String prov = findProvinceByGroup(rawGroup);
        if (prov != null) return prov;

        return rawGroup;
    }

    private static final String[][] CITY_PROVINCE = {
            {"北京", "北京"}, {"天津", "天津"}, {"河北", "河北"}, {"山西", "山西"},
            {"内蒙古", "内蒙古"}, {"辽宁", "辽宁"}, {"吉林", "吉林"}, {"黑龙江", "黑龙江"},
            {"上海", "上海"}, {"江苏", "江苏"}, {"浙江", "浙江"}, {"安徽", "安徽"},
            {"福建", "福建"}, {"江西", "江西"}, {"山东", "山东"}, {"河南", "河南"},
            {"湖北", "湖北"}, {"湖南", "湖南"}, {"广东", "广东"}, {"广西", "广西"},
            {"海南", "海南"}, {"重庆", "重庆"}, {"四川", "四川"}, {"贵州", "贵州"},
            {"云南", "云南"}, {"西藏", "西藏"}, {"陕西", "陕西"}, {"甘肃", "甘肃"},
            {"青海", "青海"}, {"宁夏", "宁夏"}, {"新疆", "新疆"},
            {"香港", "香港"}, {"澳门", "澳门"}, {"台湾", "台湾"},
            {"兵团", "新疆"}, {"伊犁", "新疆"}, {"可克达拉", "新疆"}, {"奎屯", "新疆"},
            {"石河子", "新疆"}, {"双河", "新疆"}, {"玛纳斯", "新疆"},
            {"青岛", "山东"}, {"烟台", "山东"}, {"济南", "山东"}, {"临沂", "山东"},
            {"泰安", "山东"}, {"威海", "山东"}, {"潍坊", "山东"},
            {"南京", "江苏"}, {"苏州", "江苏"}, {"无锡", "江苏"}, {"常州", "江苏"},
            {"镇江", "江苏"}, {"扬州", "江苏"}, {"泰州", "江苏"}, {"淮安", "江苏"},
            {"盐城", "江苏"}, {"宿迁", "江苏"}, {"徐州", "江苏"}, {"南通", "江苏"},
            {"连云港", "江苏"},
            {"杭州", "浙江"}, {"宁波", "浙江"}, {"温州", "浙江"}, {"嘉兴", "浙江"},
            {"湖州", "浙江"}, {"绍兴", "浙江"}, {"金华", "浙江"}, {"衢州", "浙江"},
            {"舟山", "浙江"}, {"台州", "浙江"}, {"丽水", "浙江"},
            {"海宁", "浙江"}, {"平湖", "浙江"}, {"余姚", "浙江"}, {"慈溪", "浙江"},
            {"上虞", "浙江"}, {"嵊州", "浙江"}, {"新昌", "浙江"}, {"诸暨", "浙江"},
            {"萧山", "浙江"}, {"余杭", "浙江"}, {"东阳", "浙江"}, {"义乌", "浙江"},
            {"兰溪", "浙江"}, {"永康", "浙江"}, {"武义", "浙江"}, {"缙云", "浙江"},
            {"云和", "浙江"}, {"松阳", "浙江"}, {"遂昌", "浙江"}, {"龙泉", "浙江"},
            {"庆元", "浙江"}, {"青田", "浙江"}, {"乐清", "浙江"}, {"永嘉", "浙江"},
            {"苍南", "浙江"}, {"洞头", "浙江"}, {"文成", "浙江"}, {"泰顺", "浙江"},
            {"开化", "浙江"}, {"龙游", "浙江"}, {"衢江", "浙江"}, {"普陀", "浙江"},
            {"嵊泗", "浙江"}, {"象山", "浙江"},
            {"合肥", "安徽"}, {"芜湖", "安徽"}, {"蚌埠", "安徽"}, {"淮南", "安徽"},
            {"马鞍山", "安徽"}, {"淮北", "安徽"}, {"铜陵", "安徽"}, {"安庆", "安徽"},
            {"黄山", "安徽"}, {"滁州", "安徽"}, {"六安", "安徽"}, {"池州", "安徽"},
            {"亳州", "安徽"}, {"宣城", "安徽"}, {"阜阳", "安徽"},
            {"祁门", "安徽"}, {"广德", "安徽"}, {"固镇", "安徽"},
            {"福州", "福建"}, {"厦门", "福建"}, {"泉州", "福建"}, {"漳州", "福建"},
            {"莆田", "福建"}, {"三明", "福建"}, {"南平", "福建"}, {"龙岩", "福建"},
            {"宁德", "福建"}, {"云霄", "福建"},
            {"南昌", "江西"}, {"九江", "江西"}, {"赣州", "江西"}, {"吉安", "江西"},
            {"上饶", "江西"}, {"宜春", "江西"}, {"抚州", "江西"},
            {"郑州", "河南"}, {"开封", "河南"}, {"洛阳", "河南"}, {"平顶山", "河南"},
            {"安阳", "河南"}, {"鹤壁", "河南"}, {"新乡", "河南"}, {"焦作", "河南"},
            {"濮阳", "河南"}, {"许昌", "河南"}, {"漯河", "河南"}, {"三门峡", "河南"},
            {"南阳", "河南"}, {"商丘", "河南"}, {"信阳", "河南"}, {"周口", "河南"},
            {"驻马店", "河南"}, {"荥阳", "河南"}, {"永城", "河南"}, {"新野", "河南"},
            {"武汉", "湖北"}, {"黄石", "湖北"}, {"十堰", "湖北"}, {"宜昌", "湖北"},
            {"襄阳", "湖北"}, {"鄂州", "湖北"}, {"荆门", "湖北"}, {"孝感", "湖北"},
            {"荆州", "湖北"}, {"黄冈", "湖北"}, {"咸宁", "湖北"}, {"随州", "湖北"},
            {"恩施", "湖北"}, {"江夏", "湖北"},
            {"长沙", "湖南"}, {"株洲", "湖南"}, {"湘潭", "湖南"}, {"衡阳", "湖南"},
            {"邵阳", "湖南"}, {"岳阳", "湖南"}, {"常德", "湖南"}, {"张家界", "湖南"},
            {"益阳", "湖南"}, {"郴州", "湖南"}, {"永州", "湖南"}, {"怀化", "湖南"},
            {"娄底", "湖南"},
            {"广州", "广东"}, {"深圳", "广东"}, {"珠海", "广东"}, {"汕头", "广东"},
            {"佛山", "广东"}, {"韶关", "广东"}, {"湛江", "广东"}, {"肇庆", "广东"},
            {"江门", "广东"}, {"茂名", "广东"}, {"惠州", "广东"}, {"梅州", "广东"},
            {"汕尾", "广东"}, {"河源", "广东"}, {"阳江", "广东"}, {"清远", "广东"},
            {"东莞", "广东"}, {"中山", "广东"}, {"潮州", "广东"}, {"揭阳", "广东"},
            {"云浮", "广东"}, {"番禺", "广东"},
            {"南宁", "广西"}, {"柳州", "广西"}, {"桂林", "广西"}, {"梧州", "广西"},
            {"北海", "广西"}, {"防城港", "广西"}, {"钦州", "广西"}, {"贵港", "广西"},
            {"玉林", "广西"}, {"百色", "广西"}, {"贺州", "广西"}, {"河池", "广西"},
            {"来宾", "广西"}, {"崇左", "广西"}, {"灌阳", "广西"},
            {"海口", "海南"}, {"三亚", "海南"},
            {"万州", "重庆"}, {"铜梁", "重庆"}, {"璧山", "重庆"},
            {"成都", "四川"}, {"自贡", "四川"}, {"攀枝花", "四川"}, {"泸州", "四川"},
            {"德阳", "四川"}, {"绵阳", "四川"}, {"广元", "四川"}, {"遂宁", "四川"},
            {"内江", "四川"}, {"乐山", "四川"}, {"南充", "四川"}, {"眉山", "四川"},
            {"宜宾", "四川"}, {"广安", "四川"}, {"达州", "四川"}, {"雅安", "四川"},
            {"巴中", "四川"}, {"资阳", "四川"}, {"阿坝", "四川"}, {"甘孜", "四川"},
            {"凉山", "四川"},
            {"剑阁", "四川"}, {"青川", "四川"}, {"朝天", "四川"}, {"旺苍", "四川"},
            {"夹江", "四川"}, {"井研", "四川"}, {"沐川", "四川"},
            {"仁寿", "四川"}, {"乐至", "四川"}, {"荥经", "四川"}, {"名山", "四川"},
            {"松潘", "四川"}, {"汶川", "四川"}, {"泸县", "四川"}, {"营山", "四川"},
            {"贵阳", "贵州"}, {"六盘水", "贵州"}, {"遵义", "贵州"}, {"安顺", "贵州"},
            {"昆明", "云南"}, {"曲靖", "云南"}, {"玉溪", "云南"}, {"保山", "云南"},
            {"昭通", "云南"}, {"丽江", "云南"}, {"普洱", "云南"}, {"临沧", "云南"},
            {"楚雄", "云南"}, {"红河", "云南"}, {"文山", "云南"}, {"西双版纳", "云南"},
            {"大理", "云南"}, {"德宏", "云南"}, {"怒江", "云南"}, {"迪庆", "云南"},
            {"通海", "云南"}, {"易门", "云南"},
            {"西安", "陕西"}, {"铜川", "陕西"}, {"宝鸡", "陕西"}, {"咸阳", "陕西"},
            {"渭南", "陕西"}, {"延安", "陕西"}, {"汉中", "陕西"}, {"榆林", "陕西"},
            {"安康", "陕西"}, {"商洛", "陕西"},
            {"兰州", "甘肃"}, {"嘉峪关", "甘肃"}, {"金昌", "甘肃"}, {"白银", "甘肃"},
            {"天水", "甘肃"}, {"武威", "甘肃"}, {"张掖", "甘肃"}, {"平凉", "甘肃"},
            {"酒泉", "甘肃"}, {"庆阳", "甘肃"}, {"定西", "甘肃"}, {"陇南", "甘肃"},
            {"临夏", "甘肃"}, {"甘南", "甘肃"},
            {"西峰", "甘肃"}, {"永昌", "甘肃"}, {"天祝", "甘肃"}, {"渭源", "甘肃"},
            {"西宁", "青海"}, {"海东", "青海"},
            {"银川", "宁夏"}, {"石嘴山", "宁夏"}, {"吴忠", "宁夏"}, {"固原", "宁夏"},
            {"中卫", "宁夏"},
            {"呼和浩特", "内蒙古"}, {"包头", "内蒙古"}, {"乌海", "内蒙古"},
            {"赤峰", "内蒙古"}, {"通辽", "内蒙古"}, {"鄂尔多斯", "内蒙古"},
            {"呼伦贝尔", "内蒙古"}, {"巴彦淖尔", "内蒙古"}, {"乌兰察布", "内蒙古"},
            {"兴安盟", "内蒙古"}, {"锡林郭勒", "内蒙古"}, {"阿拉善", "内蒙古"},
            {"长春", "吉林"}, {"吉林", "吉林"}, {"四平", "吉林"}, {"辽源", "吉林"},
            {"通化", "吉林"}, {"白山", "吉林"}, {"松原", "吉林"}, {"白城", "吉林"},
            {"延边", "吉林"},
            {"梅河口", "吉林"}, {"桦甸", "吉林"}, {"舒兰", "吉林"}, {"磐石", "吉林"},
            {"蛟河", "吉林"}, {"德惠", "吉林"}, {"九台", "吉林"}, {"榆树", "吉林"},
            {"农安", "吉林"}, {"东丰", "吉林"}, {"辉南", "吉林"}, {"柳河", "吉林"},
            {"集安", "吉林"}, {"靖宇", "吉林"}, {"长白", "吉林"}, {"抚松", "吉林"},
            {"临江", "吉林"}, {"和龙", "吉林"}, {"敦化", "吉林"}, {"龙井", "吉林"},
            {"图们", "吉林"}, {"汪清", "吉林"},
            {"哈尔滨", "黑龙江"}, {"齐齐哈尔", "黑龙江"}, {"鸡西", "黑龙江"},
            {"鹤岗", "黑龙江"}, {"双鸭山", "黑龙江"}, {"大庆", "黑龙江"},
            {"伊春", "黑龙江"}, {"佳木斯", "黑龙江"}, {"七台河", "黑龙江"},
            {"牡丹江", "黑龙江"}, {"黑河", "黑龙江"}, {"绥化", "黑龙江"},
            {"大兴安岭", "黑龙江"},
            {"甘南", "黑龙江"},
            {"石家庄", "河北"}, {"唐山", "河北"}, {"秦皇岛", "河北"},
            {"邯郸", "河北"}, {"邢台", "河北"}, {"保定", "河北"}, {"张家口", "河北"},
            {"承德", "河北"}, {"沧州", "河北"}, {"廊坊", "河北"}, {"衡水", "河北"},
            {"昌黎", "河北"}, {"滦平", "河北"}, {"平泉", "河北"}, {"兴隆", "河北"},
            {"任丘", "河北"}, {"清河", "河北"},
            {"太原", "山西"}, {"大同", "山西"}, {"阳泉", "山西"}, {"长治", "山西"},
            {"晋城", "山西"}, {"朔州", "山西"}, {"晋中", "山西"}, {"运城", "山西"},
            {"忻州", "山西"}, {"临汾", "山西"}, {"吕梁", "山西"},
            {"平遥", "山西"}, {"太谷", "山西"}, {"定襄", "山西"}, {"汾西", "山西"},
            {"古县", "山西"}, {"长子", "山西"}, {"万荣", "山西"}, {"怀仁", "山西"},
            {"大宁", "山西"},
            {"沈阳", "辽宁"}, {"大连", "辽宁"}, {"鞍山", "辽宁"}, {"抚顺", "辽宁"},
            {"本溪", "辽宁"}, {"丹东", "辽宁"}, {"锦州", "辽宁"}, {"营口", "辽宁"},
            {"阜新", "辽宁"}, {"辽阳", "辽宁"}, {"盘锦", "辽宁"}, {"铁岭", "辽宁"},
            {"朝阳", "辽宁"}, {"葫芦岛", "辽宁"},
            {"宜兴", "江苏"}, {"新沂", "江苏"}, {"涟水", "江苏"}, {"泗洪", "江苏"},
            {"句容", "江苏"}, {"靖江", "江苏"}, {"常熟", "江苏"}, {"武进", "江苏"},
            {"金湖", "江苏"},
            {"滨海", "天津"}, {"津南", "天津"},
            {"双辽", "吉林"}, {"长影", "吉林"},
            {"中国蓝", "浙江"},
            {"香港", "香港"},
    };

    // 城市→省份查找索引：按城市名首字符分桶，避免每次全表线性扫描。
    // 语义与原线性扫描一致：contains 匹配，取数组中最靠前的命中项。
    private static final Map<Character, List<CityEntry>> CITY_INDEX = new HashMap<>();

    private static final class CityEntry {
        final int index;
        final String city;
        final String province;

        CityEntry(int index, String city, String province) {
            this.index = index;
            this.city = city;
            this.province = province;
        }
    }

    static {
        for (int i = 0; i < CITY_PROVINCE.length; i++) {
            String city = CITY_PROVINCE[i][0];
            if (city == null || city.isEmpty()) continue;
            Character key = city.charAt(0);
            List<CityEntry> bucket = CITY_INDEX.get(key);
            if (bucket == null) {
                bucket = new ArrayList<CityEntry>();
                CITY_INDEX.put(key, bucket);
            }
            bucket.add(new CityEntry(i, city, CITY_PROVINCE[i][1]));
        }
    }

    /**
     * 在 CITY_PROVINCE 中查找 text 包含的城市对应的省份。
     * 保持与原实现相同的优先级：数组顺序中最靠前的匹配项胜出。
     */
    private String lookupProvince(String text) {
        if (text == null || text.isEmpty()) return null;
        CityEntry best = null;
        // 遍历 text 中出现的每个字符，只检查以该字符开头的候选桶
        for (int i = 0; i < text.length(); i++) {
            List<CityEntry> bucket = CITY_INDEX.get(text.charAt(i));
            if (bucket == null) continue;
            for (int j = 0; j < bucket.size(); j++) {
                CityEntry e = bucket.get(j);
                if (best != null && e.index >= best.index) continue;
                if (text.contains(e.city)) best = e;
            }
        }
        return best != null ? best.province : null;
    }

    private String findProvinceByChannelName(String channelName) {
        return lookupProvince(channelName);
    }

    private String findProvinceByGroup(String groupName) {
        return lookupProvince(groupName);
    }

    private static final String[] PROVINCE_KEYWORDS = {
            "北京", "天津", "河北", "山西", "内蒙古", "辽宁", "吉林", "黑龙江",
            "上海", "江苏", "浙江", "安徽", "福建", "江西", "山东", "河南",
            "湖北", "湖南", "广东", "广西", "海南", "重庆", "四川", "贵州",
            "云南", "西藏", "陕西", "甘肃", "青海", "宁夏", "新疆",
            "香港", "澳门", "台湾", "青岛", "南京"
    };

    private static final String[] HOT_FRONT = {
            "央视频", "卫视", "电影频道", "直播中国",
            "央视景观", "体育", "纪录频道", "iPanda", "少儿"
    };

    private static final String[] HOT_BACK = {
            "春晚频道", "B站", "斗鱼", "虎牙"
    };

    private boolean isProvinceGroup(String g) {
        if (g == null) return false;
        for (String k : PROVINCE_KEYWORDS) {
            if (g.contains(k)) return true;
        }
        return false;
    }

    private int frontIndex(String g) {
        for (int i = 0; i < HOT_FRONT.length; i++) {
            if (HOT_FRONT[i].equals(g)) return i;
        }
        return -1;
    }

    private int backIndex(String g) {
        for (int i = 0; i < HOT_BACK.length; i++) {
            if (HOT_BACK[i].equals(g)) return i;
        }
        return -1;
    }

    private void sortMenuGroups(List<String> groups) {
        java.util.Collections.sort(groups, (a, b) -> {
            int fa = frontIndex(a);
            int fb = frontIndex(b);
            if (fa >= 0 && fb >= 0) return Integer.compare(fa, fb);
            if (fa >= 0) return -1;
            if (fb >= 0) return 1;

            boolean pa = isProvinceGroup(a);
            boolean pb = isProvinceGroup(b);
            if (pa && !pb) return -1;
            if (!pa && pb) return 1;

            int ba = backIndex(a);
            int bb = backIndex(b);
            if (ba >= 0 && bb >= 0) return Integer.compare(ba, bb);
            if (ba >= 0) return 1;
            if (bb >= 0) return -1;

            return a.compareTo(b);
        });
    }

    private void parseM3u8(String content) {
        List<Channel> parsed = new ArrayList<>();
        String currentGroup = "默认";
        String currentName = null;
        String[] lines = content.split("\\r?\\n");

        Map<String, Channel> merged = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> groupVotes = new LinkedHashMap<>();
        Map<String, Set<String>> seenUrls = new LinkedHashMap<>();

        int rawEntryCount = 0;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                if (trimmed.startsWith("#EXTINF")) {
                    int gtIdx = trimmed.indexOf("group-title=\"");
                    if (gtIdx >= 0) {
                        int start = gtIdx + "group-title=\"".length();
                        int end = trimmed.indexOf("\"", start);
                        if (end > start) {
                            currentGroup = trimmed.substring(start, end);
                        }
                    }
                    int commaIdx = trimmed.lastIndexOf(',');
                    if (commaIdx >= 0) {
                        currentName = trimmed.substring(commaIdx + 1).trim();
                    }
                }
                continue;
            }
            if (trimmed.startsWith("http") && currentName != null) {
                rawEntryCount++;
                String normalized = normalizeChannelName(currentName);
                if (normalized.length() == 0) normalized = currentName;
                String displayName = canonicalDisplayName(normalized);
                String key = displayName;

                String effectiveGroup = rewriteGroup(currentGroup, displayName);
                if (effectiveGroup == null) {
                    currentName = null;
                    continue;
                }

                if (!merged.containsKey(key)) {
                    merged.put(key, new Channel(displayName, effectiveGroup));
                    groupVotes.put(key, new LinkedHashMap<String, Integer>());
                    seenUrls.put(key, new LinkedHashSet<String>());
                }
                Channel ch = merged.get(key);

                if (!groupVotes.get(key).containsKey(effectiveGroup)) {
                    groupVotes.get(key).put(effectiveGroup, 0);
                }
                groupVotes.get(key).put(effectiveGroup, groupVotes.get(key).get(effectiveGroup) + 1);

                if (!seenUrls.get(key).contains(trimmed)) {
                    seenUrls.get(key).add(trimmed);
                    StreamLine sl = new StreamLine(trimmed, effectiveGroup);
                    ch.lines.add(sl);
                }
                currentName = null;
            }
        }

        for (Map.Entry<String, Map<String, Integer>> e : groupVotes.entrySet()) {
            String key = e.getKey();
            Map<String, Integer> votes = e.getValue();
            String bestGroup = "";
            int bestCount = -1;
            for (Map.Entry<String, Integer> ge : votes.entrySet()) {
                if (ge.getValue() > bestCount) {
                    bestCount = ge.getValue();
                    bestGroup = ge.getKey();
                }
            }
            Channel ch = merged.get(key);
            if (ch != null && bestGroup.length() > 0) {
                if (!bestGroup.equals(ch.group)) {
                    merged.remove(key);
                    Channel moved = new Channel(ch.name, bestGroup);
                    moved.lines.addAll(ch.lines);
                    merged.put(key, moved);
                }
            }
        }

        parsed.addAll(merged.values());

        int multiLineCount = 0;
        int totalLines = 0;
        int maxLines = 0;
        for (Channel c : parsed) {
            totalLines += c.lines.size();
            if (c.lines.size() > 1) multiLineCount++;
            if (c.lines.size() > maxLines) maxLines = c.lines.size();
        }
        Log.i(TAG, "m3u_raw_entries=" + rawEntryCount + " unique_channels=" + parsed.size()
                + " merged_multi_line=" + multiLineCount + " total_lines=" + totalLines
                + " max_lines_per_channel=" + maxLines);

        java.util.Collections.sort(parsed, new java.util.Comparator<Channel>() {
            @Override
            public int compare(Channel a, Channel b) {
                if (a.lines.size() != b.lines.size()) return b.lines.size() - a.lines.size();
                return a.name.compareTo(b.name);
            }
        });

        if (parsed.isEmpty()) {
            showOverlay("M3U 解析无频道", false);
            return;
        }

        channels.clear();
        channels.addAll(parsed);
        for (int i = 0; i < channels.size(); i++) channels.get(i).absIndex = i;
        channelsLoaded = true;
        // 列表结构已变化：让排队中的延迟重试任务失效
        channelListVersion++;

        groupChannelMap.clear();
        menuGroups.clear();
        for (Channel ch : parsed) {
            String g = (ch.group != null && ch.group.length() > 0) ? ch.group : "默认";
            if (!groupChannelMap.containsKey(g)) {
                groupChannelMap.put(g, new ArrayList<Channel>());
                menuGroups.add(g);
            }
            groupChannelMap.get(g).add(ch);
        }
        sortMenuGroups(menuGroups);
        Log.i(TAG, "m3u_groups count=" + menuGroups.size() + " order=" + menuGroups);

        String savedPid = preferences.getString(PREF_CHANNEL_PID, "");
        currentIndex = findChannelIndexByPid(savedPid);
        if (currentIndex < 0 || currentIndex >= channels.size()) {
            currentIndex = 0;
        }

        Channel curCh = safeCurrentChannel("parseM3u8");
        if (curCh == null) return;
        String curGroup = (curCh.group != null && curCh.group.length() > 0) ? curCh.group : "默认";
        selectedGroupIndex = menuGroups.indexOf(curGroup);
        if (selectedGroupIndex < 0) selectedGroupIndex = 0;

        selectedChannelInGroup = findChannelIndexInGroup(selectedGroupIndex, curCh);

        groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
        updateMenuHeader();
        playCurrentWithExo();
        detectBadChannels();
    }

    private void playCurrentWithExo() {
        if (mUseIjkPlayer) {
            playCurrentWithIjk();
            return;
        }
        mVideoRendered = false;
        mAudioRendered = false;
        mNoVideoTrackReported = false;
        handler.removeCallbacks(blackscreenCheckRunnable);
        mBlackscreenDetectInProgress = false;
        if (channels.isEmpty() || exoPlayer == null) return;
        Channel ch = safeCurrentChannel("playCurrentWithExo");
        if (ch == null) return;
        markPlaybackEngine(ENGINE_EXO);
        persistCurrentChannelIndex();
        showPlaybackOverlay();
        updateStatus();

        if (ch.lines.isEmpty()) {
            Log.w(TAG, "channel_no_lines name=" + ch.name);
            return;
        }

        sortLinesByLatency(ch);
        pickBestLineIfAuto(ch);

        int lineIdx = Math.min(ch.currentLineIndex, ch.lines.size() - 1);
        if (lineIdx < 0) lineIdx = 0;
        StreamLine line = ch.lines.get(lineIdx);
        String url = line.url;

        String latStr = !line.checked ? "?" : (!line.good ? "TIMEOUT" : line.latencyMs + "ms");
        Log.i(TAG, "exo_play index=" + currentIndex + " name=" + ch.name
                + " line=" + (lineIdx + 1) + "/" + ch.lines.size()
                + " lat=" + latStr
                + " url=" + url);

        if (url == null || url.isEmpty()) return;
        String userAgent = "Mozilla/5.0 (Linux; Android " + Build.VERSION.SDK_INT + ") AppleWebKit/537.36 Chrome/120.0 Mobile";
        if (sSharedOkClient == null) {
            java.util.concurrent.TimeUnit unit = java.util.concurrent.TimeUnit.MINUTES;
            okhttp3.ConnectionPool pool = new okhttp3.ConnectionPool(4, 5, unit);
            okhttp3.Dispatcher dispatcher = new okhttp3.Dispatcher();
            dispatcher.setMaxRequests(4);
            dispatcher.setMaxRequestsPerHost(2);
            javax.net.ssl.X509TrustManager trustAll = new javax.net.ssl.X509TrustManager() {
                @Override public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
                @Override public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
                @Override public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }
            };
            javax.net.ssl.SSLSocketFactory sslSockFactory = null;
            try {
                javax.net.ssl.SSLContext sslContext = javax.net.ssl.SSLContext.getInstance("TLS");
                sslContext.init(null, new javax.net.ssl.TrustManager[]{trustAll}, new java.security.SecureRandom());
                sslSockFactory = sslContext.getSocketFactory();
            } catch (Throwable t) {
                Log.w(TAG, "ssl_context_init_failed: " + t.getMessage());
            }
            javax.net.ssl.HostnameVerifier allHosts = new javax.net.ssl.HostnameVerifier() {
                @Override public boolean verify(String hostname, javax.net.ssl.SSLSession session) { return true; }
            };
            OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                    .hostnameVerifier(allHosts)
                    .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .writeTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .retryOnConnectionFailure(true)
                    .connectionPool(pool)
                    .dispatcher(dispatcher)
                    .pingInterval(15, java.util.concurrent.TimeUnit.SECONDS);
            if (sslSockFactory != null) {
                clientBuilder.sslSocketFactory(sslSockFactory, trustAll);
            }
            sSharedOkClient = clientBuilder.build();
            sSharedOkFactory = new OkHttpDataSource.Factory(sSharedOkClient)
                    .setUserAgent(userAgent);
            // 预加载命中时直接从内存返回播放列表，省掉一次网络往返（切台首帧的主要耗时之一）
            com.google.android.exoplayer2.upstream.DataSource.Factory prefetchAware =
                    new PrefetchDataSourceFactory(sSharedOkFactory);
            sSharedHlsFactory = new HlsMediaSource.Factory(prefetchAware);
            try { sSharedHlsFactory.setAllowChunklessPreparation(true); } catch (Throwable t) {}
            try { sSharedHlsFactory.setLoadErrorHandlingPolicy(new com.lwtdzh.yangshipinwrapper4tv.exo.HlsErrorHandlingPolicy()); } catch (Throwable t) {}
            sSharedProgFactory = new ProgressiveMediaSource.Factory(sSharedOkFactory);
            Log.i(TAG, "exo_datasource_shared_init sdk=" + Build.VERSION.SDK_INT);
        }
        com.google.android.exoplayer2.source.MediaSource source;
        String lowerUrl = url.toLowerCase();
        Uri uri = Uri.parse(url);
        MediaItem mediaItem = MediaItem.fromUri(uri);
        if (lowerUrl.endsWith(".mp4") || lowerUrl.endsWith(".mkv") || lowerUrl.endsWith(".avi")
                || lowerUrl.endsWith(".flv") || lowerUrl.endsWith(".webm") || lowerUrl.endsWith(".mov")) {
            source = sSharedProgFactory.createMediaSource(mediaItem);
            Log.i(TAG, "exo_source=progressive url=" + url);
        } else {
            source = sSharedHlsFactory.createMediaSource(mediaItem);
            Log.i(TAG, "exo_source=hls url=" + url);
        }
        // setMediaSource(reset=true) 已完成换源所需的重置，额外 stop() 只会增加解码器抖动。
        exoPlayer.setMediaSource(source, true);
        exoPlayer.prepare();
        exoPlayer.setPlayWhenReady(true);
        schedulePrefetchNextChannel();
    }

    /**
     * 预加载包装：命中缓存的播放列表直接走内存，未命中则回落到真实网络。
     *
     * 只拦截"从 0 开始、无 Range"的整份读取——这正是 HLS 主播放列表的读取方式；
     * 分片与子播放列表仍走网络，避免把媒体数据塞进内存。
     */
    private static final class PrefetchDataSourceFactory
            implements com.google.android.exoplayer2.upstream.DataSource.Factory {
        private final com.google.android.exoplayer2.upstream.DataSource.Factory delegate;

        PrefetchDataSourceFactory(com.google.android.exoplayer2.upstream.DataSource.Factory delegate) {
            this.delegate = delegate;
        }

        @Override
        public com.google.android.exoplayer2.upstream.DataSource createDataSource() {
            final com.google.android.exoplayer2.upstream.DataSource network = delegate.createDataSource();
            return new com.google.android.exoplayer2.upstream.BaseDataSource(false) {
                private com.google.android.exoplayer2.upstream.ByteArrayDataSource cached = null;
                private Uri cachedUri = null;

                @Override
                public long open(com.google.android.exoplayer2.upstream.DataSpec dataSpec)
                        throws java.io.IOException {
                    transferInitializing(dataSpec);
                    byte[] body = takePrefetchBody(dataSpec.uri);
                    if (body != null && dataSpec.position == 0
                            && dataSpec.length == com.google.android.exoplayer2.C.LENGTH_UNSET) {
                        cached = new com.google.android.exoplayer2.upstream.ByteArrayDataSource(body);
                        cachedUri = dataSpec.uri;
                        long len = cached.open(dataSpec);
                        transferStarted(dataSpec);
                        Log.i(TAG, "prefetch_hit uri=" + dataSpec.uri + " bytes=" + body.length);
                        return len;
                    }
                    cached = null;
                    cachedUri = null;
                    long len = network.open(dataSpec);
                    transferStarted(dataSpec);
                    return len;
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws java.io.IOException {
                    int n = (cached != null) ? cached.read(buffer, offset, length) : network.read(buffer, offset, length);
                    if (n > 0) bytesTransferred(n);
                    return n;
                }

                @Override
                public Uri getUri() {
                    return (cached != null) ? cachedUri : network.getUri();
                }

                @Override
                public java.util.Map<String, java.util.List<String>> getResponseHeaders() {
                    return (cached != null)
                            ? java.util.Collections.<String, java.util.List<String>>emptyMap()
                            : network.getResponseHeaders();
                }

                @Override
                public void close() throws java.io.IOException {
                    transferEnded();
                    try {
                        if (cached != null) cached.close();
                    } finally {
                        cached = null;
                        cachedUri = null;
                        network.close();
                    }
                }
            };
        }
    }

    /** 取出并消费预取缓存；命中即清空，保证同一份缓存只被用一次。 */
    private static byte[] takePrefetchBody(Uri uri) {
        if (uri == null || sPrefetchBody == null || sPrefetchUrl == null) return null;
        if (!sPrefetchUrl.equals(uri.toString())) return null;
        if (System.currentTimeMillis() - sPrefetchTime > PREFETCH_TTL_MS) {
            sPrefetchUrl = null;
            sPrefetchBody = null;
            return null;
        }
        byte[] body = sPrefetchBody;
        sPrefetchUrl = null;
        sPrefetchBody = null;
        return body;
    }

    /**
     * 起播后预取"下一个频道"的播放列表。
     *
     * 只 GET 播放列表本身（几百字节），不拉分片，对带宽和 CPU 的影响可忽略；
     * 换台方向与遥控器上下键一致，因此命中率高。
     */
    private void schedulePrefetchNextChannel() {
        if (!mPrefetchEnabled || mPrefetchRunning || activityDestroyed) return;
        final int version = channelListVersion;
        final int index = currentIndex;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (activityDestroyed || mPrefetchRunning) return;
                if (version != channelListVersion || index != currentIndex) {
                    Log.i(TAG, "prefetch_skipped_state_changed");
                    return;
                }
                if (channels.isEmpty()) return;
                final String url = pickNextChannelUrl(index + 1);
                if (url == null) return;
                if (url.equals(sPrefetchUrl)) return;
                mPrefetchRunning = true;
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        try {
                            byte[] body = fetchPlaylist(url);
                            if (body != null && body.length > 0) {
                                sPrefetchUrl = url;
                                sPrefetchBody = body;
                                sPrefetchTime = System.currentTimeMillis();
                                Log.i(TAG, "prefetch_ok url=" + url + " bytes=" + body.length);
                            } else {
                                Log.i(TAG, "prefetch_empty url=" + url);
                            }
                        } finally {
                            mPrefetchRunning = false;
                        }
                    }
                }, "ChannelPrefetch").start();
            }
        }, PREFETCH_DELAY_MS);
    }

    /** 取列表中 startIndex 起的下一个频道的最优线路地址（与上下键换台顺序一致）。 */
    private String pickNextChannelUrl(int startIndex) {
        int size = channels.size();
        if (size == 0) return null;
        for (int step = 0; step < size; step++) {
            int idx = (startIndex + step) % size;
            if (idx == currentIndex) continue;
            Channel ch = channels.get(idx);
            if (ch.lines.isEmpty()) continue;
            StreamLine best = null;
            for (StreamLine sl : ch.lines) {
                if (sl.checked && sl.good && (best == null || sl.latencyMs < best.latencyMs)) best = sl;
            }
            if (best == null) best = ch.lines.get(0);
            String url = best.url;
            if (url == null || url.isEmpty()) continue;
            // 只预取 HLS 播放列表；渐进式媒体（mp4 等）没有"索引"可预取
            String lower = url.toLowerCase();
            if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".avi")
                    || lower.endsWith(".flv") || lower.endsWith(".webm") || lower.endsWith(".mov")) {
                continue;
            }
            return url;
        }
        return null;
    }

    /** 拉取播放列表全文，超过上限或内容不是播放列表时放弃。 */
    private byte[] fetchPlaylist(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            int code = conn.getResponseCode();
            if (code >= 400) return null;
            java.io.InputStream is = conn.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > PREFETCH_MAX_BYTES) {
                    // 超过上限说明这不是播放列表（可能是直接返回的媒体流），放弃预取
                    return null;
                }
                bos.write(buf, 0, n);
            }
            try { is.close(); } catch (Throwable ignored) {}
            byte[] body = bos.toByteArray();
            if (!looksLikeMedia(body)) return null;
            return body;
        } catch (Throwable t) {
            Log.i(TAG, "prefetch_failed url=" + url + " err=" + t.getClass().getSimpleName());
            return null;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private void detectBadChannels() {
        // 低内存设备同样需要过滤坏源；后台始终使用单线程、小读取和短超时控制开销。
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                startChannelDetect();
            }
        }, CHANNEL_DETECT_DELAY_MS);
    }

    private void startChannelDetect() {
        if (channelDetectRunning || channels.isEmpty() || activityDestroyed) return;
        channelDetectRunning = true;
        final List<Channel> snapshot = new ArrayList<>(channels);
        Log.i(TAG, "channel_detect start async total=" + snapshot.size());

        new Thread(new Runnable() {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                int completed = 0;
                int badChannels = 0;
                try {
                    // 单线程低速扫描全部频道，仅用于采集线路可用性与延迟，供线路排序和列表展示；
                    // 找到一个正常线路即停止该频道的后续探测。探测结果不会移除任何频道。
                    for (Channel ch : snapshot) {
                        if (activityDestroyed) break;
                        boolean hasGood = false;
                        for (StreamLine sl : ch.lines) {
                            if (sl.checked) {
                                if (sl.good) {
                                    hasGood = true;
                                    break;
                                }
                                continue;
                            }
                            ProbeResult r = probeLine(sl.url, CHANNEL_DETECT_TIMEOUT_MS);
                            sl.good = r.good;
                            sl.latencyMs = r.latencyMs;
                            sl.checked = true;
                            if (r.good) {
                                hasGood = true;
                                Log.d(TAG, "line_ok lat=" + r.latencyMs + "ms url="
                                        + sl.url.substring(0, Math.min(60, sl.url.length())));
                                break;
                            }
                            Log.w(TAG, "line_bad reason=" + r.failReason + " url="
                                    + sl.url.substring(0, Math.min(60, sl.url.length())));
                        }
                        if (!ch.lines.isEmpty() && !hasGood) badChannels++;
                        completed++;
                        if (completed % 20 == 0) {
                            Log.i(TAG, "channel_detect_progress done=" + completed + "/" + snapshot.size()
                                    + " bad=" + badChannels);
                            refreshChannelsAfterDetect();
                        }
                    }
                } finally {
                    channelDetectRunning = false;
                    Log.i(TAG, "channel_detect done scanned=" + completed + "/" + snapshot.size()
                            + " bad=" + badChannels);
                    refreshChannelsAfterDetect();
                }
            }
        }, "ChannelDetectAsync").start();
    }

    private void refreshChannelsAfterDetect() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (activityDestroyed) return;
                // 探测只更新线路状态（延迟、可用性），列表结构始终保持完整
                groupAdapter.notifyDataSetChanged();
                safeNotifyChannelAdapter();
                updateMenuHeader();
                updateStatus();
            }
        });
    }

    /**
     * 探测单条线路是否真正可播放。
     *
     * 不能只看 HTTP 状态码：实测服务端对任何路径都返回 200，包括返回业务提示
     * JSON（如"请更新至最新版本"）的非媒体地址，会导致"延时几十毫秒却显示维护中"。
     * 因此必须读取响应首字节，确认是 HLS 播放列表或常见媒体容器。
     *
     * @return 探测结果；good 表示内容确实是可播放的媒体
     */
    private ProbeResult probeLine(String url, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            long start = System.currentTimeMillis();
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            // 用 GET + Range 取首字节：HEAD 无法拿到响应体，无法校验内容
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            conn.setRequestProperty("Range", "bytes=0-1023");
            int code = conn.getResponseCode();
            if (code >= 400) {
                return new ProbeResult(false, 99999, "http " + code);
            }
            byte[] head = readHead(conn.getInputStream(), 512);
            long latency = System.currentTimeMillis() - start;
            if (!looksLikeMedia(head)) {
                // 200 但内容不是媒体：服务端返回了业务提示或错误页
                return new ProbeResult(false, 99999, "not_media");
            }
            return new ProbeResult(true, latency, null);
        } catch (Exception e) {
            return new ProbeResult(false, 99999, e.getClass().getSimpleName());
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private static byte[] readHead(java.io.InputStream is, int max) {
        if (is == null) return new byte[0];
        try {
            byte[] buf = new byte[max];
            int total = 0;
            while (total < max) {
                int n = is.read(buf, total, max - total);
                if (n < 0) break;
                total += n;
                // 拿到足够字节即可停止，不必读完整个响应
                if (total >= 64) break;
            }
            byte[] out = new byte[total];
            System.arraycopy(buf, 0, out, 0, total);
            return out;
        } catch (Throwable t) {
            return new byte[0];
        } finally {
            try { is.close(); } catch (Throwable ignored) {}
        }
    }

    /**
     * 判断响应首字节是否为可播放媒体。
     * 覆盖 HLS 播放列表、常见媒体容器魔数，以及 FLV/RTMP 等二进制流。
     */
    private static boolean looksLikeMedia(byte[] head) {
        if (head == null || head.length < 4) return false;
        // 跳过 UTF-8 BOM
        int off = 0;
        if (head.length >= 3 && (head[0] & 0xFF) == 0xEF && (head[1] & 0xFF) == 0xBB && (head[2] & 0xFF) == 0xBF) {
            off = 3;
        }
        String text = new String(head, off, head.length - off, Charset.forName("UTF-8"));
        String trimmed = text.trim();
        // HLS 播放列表
        if (trimmed.startsWith("#EXTM3U")) return true;
        // 明确的服务端业务提示 / 错误页：直接判死
        if (trimmed.startsWith("{") || trimmed.startsWith("<") || trimmed.startsWith("地址格式错误")) return false;
        // FLV
        if (head.length >= 3 && head[0] == 'F' && head[1] == 'L' && head[2] == 'V') return true;
        // MPEG-TS 同步字节 0x47
        if ((head[0] & 0xFF) == 0x47) return true;
        // MP4 / MOV: 'ftyp' at offset 4
        if (head.length >= 8 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') return true;
        // 文本开头是纯中文/数字提示（服务端拦截文案），判死
        if (trimmed.length() > 0 && isMostlyNonAscii(trimmed)) return false;
        // 其余无法识别内容的，保守判死，避免误标为可用
        return false;
    }

    private static boolean isMostlyNonAscii(String s) {
        int nonAscii = 0;
        int len = Math.min(s.length(), 64);
        for (int i = 0; i < len; i++) {
            if (s.charAt(i) > 127) nonAscii++;
        }
        return nonAscii > len / 2;
    }

    private static final class ProbeResult {
        final boolean good;
        final long latencyMs;
        final String failReason;

        ProbeResult(boolean good, long latencyMs, String failReason) {
            this.good = good;
            this.latencyMs = latencyMs;
            this.failReason = failReason;
        }
    }

    private void detectSingleChannelLines(final Channel ch, final boolean refreshOverlay) {
        if (ch == null || ch.lines.isEmpty()) return;
        boolean allChecked = true;
        for (StreamLine sl : ch.lines) {
            if (!sl.checked) { allChecked = false; break; }
        }
        if (allChecked) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                for (final StreamLine sl : ch.lines) {
                    if (sl.checked) continue;
                    ProbeResult r = probeLine(sl.url, 3000);
                    sl.good = r.good;
                    sl.latencyMs = r.latencyMs;
                    sl.checked = true;
                    if (!r.good) {
                        Log.w(TAG, "line_bad reason=" + r.failReason + " url="
                                + sl.url.substring(0, Math.min(60, sl.url.length())));
                    }
                }
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        safeNotifyChannelAdapter();
                        groupAdapter.notifyDataSetChanged();
                        updateStatus();
                        if (refreshOverlay) {
                            showPlaybackOverlay();
                        }
                    }
                });
            }
        }, "SingleChDetect").start();
    }

    private void safeNotifyChannelAdapter() {
        if (channelItemAdapter == null) return;
        if (Build.VERSION.SDK_INT >= 20 && channelRecyclerView == null) return;
        if (Build.VERSION.SDK_INT < 20) {
            Log.d(TAG, "safeNotify API19 mode: manualRender");
            // API 19: 绕过 RecyclerView 适配器，直接手动构建视图
            channelItemAdapter.setItems(getCurrentGroupChannels());
            manualRenderChannelList();
        } else {
            channelItemAdapter.updateData(getCurrentGroupChannels());
            channelItemAdapter.notifyDataSetChanged();
        }
    }

    @android.annotation.TargetApi(19)
    private void forceRebindAllVisibleItems() {
        if (Build.VERSION.SDK_INT < 20) return;
        if (channelRecyclerView == null || channelItemAdapter == null) return;
        channelRecyclerView.post(new Runnable() {
            @Override
            public void run() {
                int childCount = channelRecyclerView.getChildCount();
                if (childCount == 0) {
                    // API 19 RecyclerView 尚未完成首次布局，直接强制整个列表刷新
                    channelRecyclerView.post(new Runnable() {
                        @Override
                        public void run() {
                            channelItemAdapter.notifyDataSetChanged();
                            channelRecyclerView.requestLayout();
                            channelRecyclerView.invalidate();
                        }
                    });
                    return;
                }
                for (int i = 0; i < childCount; i++) {
                    View child = channelRecyclerView.getChildAt(i);
                    int pos = channelRecyclerView.getChildAdapterPosition(child);
                    if (pos >= 0) {
                        channelItemAdapter.notifyItemChanged(pos);
                    }
                }
                // 二次刷新确保所有视图重绘
                channelRecyclerView.post(new Runnable() {
                    @Override
                    public void run() {
                        int childCount2 = channelRecyclerView.getChildCount();
                        for (int i = 0; i < childCount2; i++) {
                            View child = channelRecyclerView.getChildAt(i);
                            int pos = channelRecyclerView.getChildAdapterPosition(child);
                            if (pos >= 0) {
                                channelItemAdapter.notifyItemChanged(pos);
                            }
                        }
                        // 强制 RecyclerView 重新布局
                        channelRecyclerView.requestLayout();
                        channelRecyclerView.invalidate();
                    }
                });
            }
        });
    }
    // API 19 列表窗口化：只渲染焦点附近的行，其余用定高占位，避免为几百个频道创建 View。
    private static final int MANUAL_RENDER_WINDOW = 24;

    /** 行高（含上下 margin），用于计算窗口外占位的高度。 */
    private int manualRowHeight() {
        return dp(46) + dp(2) * 2;
    }

    private void manualRenderChannelList() {
        if (channelItemAdapter == null) return;
        if (channelListInnerLayout == null) return;
        // 仅在菜单可见时才重建视图（避免后台重建大量View浪费内存）
        if (menuPanel.getVisibility() != View.VISIBLE) return;

        List<Channel> items = channelItemAdapter.getItems();
        int total = (items == null) ? 0 : items.size();
        if (total == 0) {
            channelListInnerLayout.removeAllViews();
            return;
        }

        // 行高固定，因此可以只渲染焦点附近的窗口，窗口外用定高空白占位。
        // 这样无论分组里有 30 还是 300 个频道，实际创建的 View 数量都有上限。
        int focusPos = Math.min(selectedChannelInGroup, total - 1);
        if (focusPos < 0) focusPos = 0;
        int half = MANUAL_RENDER_WINDOW / 2;
        int start = Math.max(0, focusPos - half);
        int end = Math.min(total, start + MANUAL_RENDER_WINDOW);
        if (end - start < MANUAL_RENDER_WINDOW) {
            start = Math.max(0, end - MANUAL_RENDER_WINDOW);
        }
        final int winStart = start;
        final int winCount = end - start;
        final int rowH = manualRowHeight();

        // 窗口结构固定为：[顶部占位] + winCount 行 + [底部占位]，因此按位置复用已有子 View
        int existing = channelListInnerLayout.getChildCount();
        int needed = winCount + 2;
        for (int i = 0; i < needed; i++) {
            boolean isSpacer = (i == 0) || (i == needed - 1);
            int spacerHeight = (i == 0) ? winStart * rowH : (total - end) * rowH;
            if (isSpacer) {
                View spacer = (i < existing) ? channelListInnerLayout.getChildAt(i) : null;
                if (!(spacer instanceof Space)) {
                    if (spacer != null) channelListInnerLayout.removeViewAt(i);
                    spacer = new Space(this);
                    spacer.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, spacerHeight));
                    channelListInnerLayout.addView(spacer, i);
                    existing++;
                } else {
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) spacer.getLayoutParams();
                    if (lp.height != spacerHeight) {
                        lp.height = spacerHeight;
                        spacer.setLayoutParams(lp);
                    }
                }
                continue;
            }
            int posInWindow = i - 1;
            int position = winStart + posInWindow;
            Channel ch = items.get(position);
            if (i < existing) {
                View child = channelListInnerLayout.getChildAt(i);
                if (child instanceof LinearLayout) {
                    channelItemAdapter.bindItemView((LinearLayout) child, ch, position);
                    continue;
                }
                channelListInnerLayout.removeViewAt(i);
                existing--;
            }
            channelListInnerLayout.addView(channelItemAdapter.createItemView(ch, position), i);
            existing++;
        }
        // 多余的行移除
        while (channelListInnerLayout.getChildCount() > needed) {
            channelListInnerLayout.removeViewAt(channelListInnerLayout.getChildCount() - 1);
        }

        // 保持滚动位置并聚焦当前项
        final int focusInWindow = focusPos - winStart;
        channelListContainer.post(new Runnable() {
            @Override
            public void run() {
                int childCount = channelListInnerLayout.getChildCount();
                int targetIdx = focusInWindow + 1; // +1 跳过顶部占位
                if (childCount > targetIdx && targetIdx >= 0) {
                    View target = channelListInnerLayout.getChildAt(targetIdx);
                    if (target != null) {
                        int top = target.getTop();
                        channelListContainer.scrollTo(0, Math.max(0, top - dp(4)));
                    }
                }
                channelListContainer.requestLayout();
                channelListContainer.invalidate();
            }
        });
    }
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupProtocolBridge() {
        WebView.setWebContentsDebuggingEnabled(true);
        bridgeWebView = new WebView(this);
        bridgeWebView.setFocusable(false);
        bridgeWebView.setBackgroundColor(Color.BLACK);
        applyPlaybackModeToWebView();
        WebSettings settings = bridgeWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadsImagesAutomatically(false);
        settings.setBlockNetworkImage(true);
        settings.setUserAgentString("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/147.0.0.0 Safari/537.36");
        bridgeWebView.setWebChromeClient(new WebChromeClient());
        bridgeWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                scheduleBridgeInjection(2500);
            }
        });
        bridgeWebView.addJavascriptInterface(new BridgeCallbacks(), "YspAndroid");
        bridgeWebView.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams bridgeParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(bridgeWebView, 0, bridgeParams);

        loadingOverlay = new FrameLayout(this);
        loadingOverlay.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams loadingParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(loadingOverlay, 1, loadingParams);

        bridgeWebView.loadUrl(YSP_HOME_URL);
    }

    private void applyPlaybackModeToWebView() {
        if (bridgeWebView == null) {
            return;
        }
        // Android WebView video is backed by a separate accelerated surface. Forcing
        // the WebView itself into a software layer leaves the official player with
        // audio but a black video surface on TV/emulator builds.
        bridgeWebView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    private void applyPlaybackModeToPlayerEngine() {
        String effective = resolveEffectiveMode();
        boolean useIjk;
        boolean api19 = Build.VERSION.SDK_INT < 21;
        if (PLAYBACK_MODE_SW.equals(effective)) {
            // 用户显式选择软解：优先于崩溃黑名单，否则拉黑后无法手动恢复
            useIjk = true;
        } else if (PLAYBACK_MODE_HW.equals(effective)) {
            useIjk = false;
        } else if (sIjkCrashed) {
            useIjk = false;
            Log.w(TAG, "playback_engine force_exo_ijk_previously_crashed sdk="
                    + Build.VERSION.SDK_INT);
        } else { // auto
            useIjk = api19 && IjkPlayerHelper.isAvailable();
        }
        if (useIjk != mUseIjkPlayer) {
            mUseIjkPlayer = useIjk;
            Log.i(TAG, "playback_engine mode=" + playbackMode + " effective=" + effective
                    + " useIjk=" + useIjk + " sdk=" + Build.VERSION.SDK_INT);
        }
    }

    private String resolveEffectiveMode() {
        if (PLAYBACK_MODE_AUTO.equals(playbackMode)) {
            if (sIjkCrashed) return PLAYBACK_MODE_HW;
            // ExoPlayer 链路已确认会 native 崩溃：只要 IJK 可用就整体改用它
            if (sExoCrashed && IjkPlayerHelper.isAvailable()) return PLAYBACK_MODE_SW;
            return (Build.VERSION.SDK_INT < 21 && IjkPlayerHelper.isAvailable())
                    ? PLAYBACK_MODE_SW : PLAYBACK_MODE_HW;
        }
        return playbackMode;
    }

    private void scheduleBridgeInjection(long delayMs) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                injectBridge();
            }
        }, delayMs);
    }

    private void injectBridge() {
        if (bridgeWebView == null) {
            return;
        }
        bridgeAttempts++;
        try {
            bridgeWebView.evaluateJavascript(loadAsset("ysp_bridge.js"), null);
        } catch (Exception e) {
            showOverlay("Protocol bridge failed: " + e.getMessage(), false);
        }
        if (!channelsLoaded && bridgeAttempts < 12) {
            scheduleBridgeInjection(2500);
        }
    }

    private String loadAsset(String name) throws Exception {
        InputStream input = getAssets().open(name);
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), Charset.forName("UTF-8"));
        } finally {
            input.close();
        }
    }

    private void onChannelsLoaded(String json) {
        Log.d(TAG, "onChannelsLoaded_ignored len=" + (json == null ? 0 : json.length()));
    }

    private int findChannelIndexByPid(String pid) {
        if (pid == null || pid.length() == 0) {
            return -1;
        }
        try {
            int idx = Integer.parseInt(pid.trim());
            if (idx >= 0 && idx < channels.size()) return idx;
        } catch (NumberFormatException ignored) {}
        return -1;
    }

    private void requestCurrentStream() {
        requestCurrentStream("channel");
    }

    private void requestCurrentStream(String reason) {
        if (channels.isEmpty()) return;
        playCurrentWithExo();
    }

    private void onPlaybackResult(String requestId, String json) {
        Log.d(TAG, "onPlaybackResult_ignored id=" + requestId);
    }

    private String quoteJs(String value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private void changeChannel(int delta) {
        if (channels.isEmpty()) {
            return;
        }
        if (centerModule != null) centerModule.onChannelChanged();

        Channel curCh = safeCurrentChannel("changeChannel");
        if (curCh == null) return;
        String curGroupName = (curCh.group != null && curCh.group.length() > 0) ? curCh.group : "默认";
        int startGroupIdx = menuGroups.indexOf(curGroupName);
        if (startGroupIdx < 0) startGroupIdx = 0;

        int totalGroups = menuGroups.size();
        Channel found = null;

        for (int groupOffset = 0; groupOffset < totalGroups && found == null; groupOffset++) {
            int groupIdx = (startGroupIdx + groupOffset * delta + totalGroups) % totalGroups;
            String gName = menuGroups.get(groupIdx);
            List<Channel> groupChans = groupChannelMap.get(gName);
            if (groupChans == null || groupChans.isEmpty()) continue;

            if (groupOffset == 0) {
                int idxInGroup = findChannelIndexInGroup(groupIdx, curCh);
                int candidate = idxInGroup + delta;
                if (candidate >= 0 && candidate < groupChans.size()) {
                    found = groupChans.get(candidate);
                }
            } else {
                // 跨组时落到相邻分组的首/末频道，保证上下键始终按列表顺序移动
                found = delta > 0 ? groupChans.get(0) : groupChans.get(groupChans.size() - 1);
            }
        }

        if (found == null) {
            int next = (currentIndex + delta + channels.size()) % channels.size();
            found = channels.get(next);
        }

        currentIndex = channels.indexOf(found);
        if (currentIndex < 0) currentIndex = 0;
        // 换台必须清掉上一频道排队中的重试，否则它会在新频道上重放错误的恢复动作
        cancelPendingRetry("channel_changed");
        mAutoSwitchFailCount = 0;
        mPlaybackRecoverCount = 0;
        mPlaylistStuckRetryCount = 0;
        mSingleLineRetryCount = 0;
        Channel ch = safeCurrentChannel("changeChannelTail");
        if (ch == null) return;
        Log.i(TAG, "channel_change index=" + currentIndex + " name=" + ch.name);
        String g = (ch.group != null && ch.group.length() > 0) ? ch.group : "默认";
        selectedGroupIndex = menuGroups.indexOf(g);
        if (selectedGroupIndex < 0) selectedGroupIndex = 0;
        selectedChannelInGroup = findChannelIndexInGroup(selectedGroupIndex, ch);
        groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
        requestCurrentStream("channel");
        // 不在换台时重复拉取同一媒体地址，后台统一探测会稍后覆盖该频道。
    }

    private void switchLine(int delta) {
        if (channels.isEmpty()) return;
        Channel ch = safeCurrentChannel("switchLine");
        if (ch == null) return;
        if (ch.lines.size() <= 1) {
            showOverlay("当前频道只有1条线路", true);
            return;
        }
        sortLinesByLatency(ch);
        cancelPendingRetry("line_switched");
        ch.currentLineIndex = (ch.currentLineIndex + delta + ch.lines.size()) % ch.lines.size();
        // 手动切换后不再自动改回最优线路，尊重用户选择
        ch.userPickedLine = true;
        StreamLine line = ch.lines.get(ch.currentLineIndex);
        String prefix = "切换线路: " + (ch.currentLineIndex + 1) + "/" + ch.lines.size() + "  ";
        showOverlay(buildColoredLatencySpan(prefix, line), true);
        Log.i(TAG, "switch_line channel=" + ch.name + " line=" + (ch.currentLineIndex + 1) + "/" + ch.lines.size());
        playCurrentWithExo();
    }

    private boolean switchToNextLine(boolean fromError) {
        if (channels.isEmpty()) return false;
        Channel ch = safeCurrentChannel("switchToNextLine");
        if (ch == null) return false;
        if (ch.lines.size() <= 1) return false;

        if (fromError) {
            StreamLine cur = ch.lines.get(ch.currentLineIndex);
            if (cur != null && cur.checked) {
                cur.good = false;
                cur.latencyMs = 99999;
            }
            mAutoSwitchFailCount++;
            if (mAutoSwitchFailCount >= MAX_AUTO_SWITCH_FAIL) {
                Log.w(TAG, "auto_switch_fuse_triggered failCount=" + mAutoSwitchFailCount
                        + " stop auto-switching for channel=" + ch.name);
                return false;
            }
        } else {
            mAutoSwitchFailCount = 0;
            mSingleLineRetryCount = 0;
        }

        int startIdx = ch.currentLineIndex;
        sortLinesByLatency(ch);

        for (int i = 1; i <= ch.lines.size(); i++) {
            int candidate = (startIdx + i) % ch.lines.size();
            StreamLine line = ch.lines.get(candidate);
            if (!line.checked || line.good) {
                ch.currentLineIndex = candidate;
                Log.i(TAG, "auto_switch_line fromError=" + fromError + " failCount=" + mAutoSwitchFailCount
                        + " newIdx=" + candidate
                        + " url=" + line.url.substring(0, Math.min(60, line.url.length())));
                playCurrentWithExo();
                return true;
            }
        }
        return false;
    }

    private void sortLinesByLatency(Channel ch) {
        if (ch.lines.size() < 2) return;
        try {
            java.util.Collections.sort(ch.lines, new java.util.Comparator<StreamLine>() {
                @Override
                public int compare(StreamLine a, StreamLine b) {
                    boolean aBad = a.checked && !a.good;
                    boolean bBad = b.checked && !b.good;
                    if (aBad != bBad) return aBad ? 1 : -1;
                    if (a.latencyMs < 0 && b.latencyMs < 0) return 0;
                    if (a.latencyMs < 0) return 1;
                    if (b.latencyMs < 0) return -1;
                    return Long.compare(a.latencyMs, b.latencyMs);
                }
            });
            int newIdx = 0;
            for (int i = 0; i < ch.lines.size(); i++) {
                if (ch.lines.get(i).url.equals(ch.lines.get(ch.currentLineIndex).url)) {
                    newIdx = i;
                    break;
                }
            }
            ch.currentLineIndex = newIdx;
        } catch (Exception ignored) {}
    }

    /**
     * 换台时默认落在延迟最优线路上（须在 sortLinesByLatency 之后调用）。
     *
     * 排序后 index 0 就是"已检测可用且延迟最低"的线路，只有满足这个前提才自动切换；
     * 用户手动选过线路的频道保留其选择，避免自动优化覆盖用户意图。
     */
    private void pickBestLineIfAuto(Channel ch) {
        if (ch == null || ch.userPickedLine || ch.lines.size() < 2) return;
        StreamLine first = ch.lines.get(0);
        if (!first.checked || !first.good) return;
        if (ch.currentLineIndex == 0) return;
        StreamLine cur = ch.lines.get(Math.min(ch.currentLineIndex, ch.lines.size() - 1));
        // 当前线路不可用，或明显慢于最优线路（差 1.5 倍以上）时才自动换
        boolean curBad = cur.checked && !cur.good;
        boolean muchSlower = cur.checked && cur.good && first.latencyMs >= 0
                && cur.latencyMs > first.latencyMs * 3 / 2;
        if (!curBad && !muchSlower) return;
        Log.i(TAG, "auto_pick_best_line channel=" + ch.name
                + " from=" + (ch.currentLineIndex + 1) + " to=1"
                + " lat=" + first.latencyMs + "ms");
        ch.currentLineIndex = 0;
    }

    private String playbackModeLabel() {
        if (PLAYBACK_MODE_AUTO.equals(playbackMode)) return "自动";
        return PLAYBACK_MODE_SW.equals(playbackMode) ? "软解" : "硬解";
    }

    private int latencyColor(long ms, boolean good) {
        if (!good) return Color.parseColor("#B71C1C");
        if (ms <= 50) return Color.parseColor("#00E676");
        if (ms <= 120) return Color.parseColor("#4CAF50");
        if (ms <= 250) return Color.parseColor("#FFEB3B");
        if (ms <= 500) return Color.parseColor("#FF9800");
        if (ms <= 1000) return Color.parseColor("#FF5252");
        return Color.parseColor("#D32F2F");
    }

    private String latencyText(StreamLine sl) {
        if (sl == null) return "—";
        if (!sl.checked) return "检测中...";
        if (!sl.good) return "本线路临时维护中......";
        return sl.latencyMs + "ms";
    }

    private CharSequence buildColoredLatencySpan(String prefix, StreamLine sl) {
        String text = prefix + latencyText(sl);
        SpannableString ss = new SpannableString(text);
        if (sl != null && sl.checked) {
            int start = prefix.length();
            int color = latencyColor(sl.latencyMs, sl.good);
            ss.setSpan(new ForegroundColorSpan(color), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if (sl != null && !sl.checked) {
            int start = prefix.length();
            ss.setSpan(new ForegroundColorSpan(0xFF888888), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ss;
    }

    private CharSequence buildColoredLineInfo(Channel ch, boolean includeChannelName) {
        StringBuilder sb = new StringBuilder();
        if (includeChannelName) {
            sb.append(ch.name);
            sb.append("  ");
        }
        if (!ch.lines.isEmpty()) {
            StreamLine sl = ch.lines.get(Math.min(ch.currentLineIndex, ch.lines.size() - 1));
            sb.append("线路").append(ch.currentLineIndex + 1).append("/").append(ch.lines.size()).append("  ");
            String prefix = sb.toString();
            return buildColoredLatencySpan(prefix, sl);
        }
        return sb.toString();
    }

    private void updateStatus() {
        if (channels.isEmpty()) {
            statusText.setText("");
            return;
        }
        Channel ch = safeCurrentChannel("updateStatus");
        if (ch == null) {
            statusText.setText("");
            return;
        }
        statusText.setText(buildColoredLineInfo(ch, true));
    }

    private void showPlaybackOverlay() {
        if (channels.isEmpty()) {
            return;
        }
        Channel ch = safeCurrentChannel("showPlaybackOverlay");
        if (ch == null) {
            return;
        }
        CharSequence title = buildColoredLineInfo(ch, true);
        String text = title.toString() + "\n" + PLAYBACK_HELP_TEXT;
        SpannableString overlay = new SpannableString(text);
        overlay.setSpan(new RelativeSizeSpan(0.45f), title.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (title instanceof SpannableString) {
            SpannableString titleSS = (SpannableString) title;
            ForegroundColorSpan[] fcs = titleSS.getSpans(0, titleSS.length(), ForegroundColorSpan.class);
            for (ForegroundColorSpan span : fcs) {
                int s = titleSS.getSpanStart(span);
                int e = titleSS.getSpanEnd(span);
                overlay.setSpan(new ForegroundColorSpan(span.getForegroundColor()), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        showOverlay(overlay, true);
    }

    private void showOverlay(CharSequence text, boolean autoHide) {
        handler.removeCallbacks(hideOverlayRunnable);
        overlayText.setText(text);
        overlayText.setVisibility(View.VISIBLE);
        if (autoHide) {
            handler.postDelayed(hideOverlayRunnable, 5000);
        }
    }

    private void showCenterMessage(final String msg, long durationMs) {
        handler.removeCallbacks(hideOverlayRunnable);
        overlayText.setTextColor(Color.WHITE);
        overlayText.setTextSize(32);
        overlayText.setText("\n\n" + msg + "\n\n");
        overlayText.setBackgroundColor(0xCC000000);
        overlayText.setGravity(Gravity.CENTER);
        overlayText.setVisibility(View.VISIBLE);
        if (durationMs > 0) {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    overlayText.setVisibility(View.GONE);
                    overlayText.setBackgroundColor(Color.TRANSPARENT);
                    overlayText.setTextSize(44);
                    overlayText.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                }
            }, durationMs);
        }
    }

    private void toggleMenu() {
        Log.d(TAG, "toggleMenu called vis=" + (menuPanel.getVisibility() == View.VISIBLE));
        if (menuPanel.getVisibility() == View.VISIBLE) {
            hideMenu();
        } else {
            if (centerModule != null && centerModule.isVisible()) centerModule.hide();
            showMenu();
        }
    }

    private void showMenu() {
        if (channels.isEmpty()) {
            showOverlay("频道列表加载中...", true);
            return;
        }
        showGroupsMenu();
    }

    /** 左键入口：直接显示节目频道列表，焦点落在频道侧。 */
    private void showChannelsMenu() {
        if (channels.isEmpty()) {
            showOverlay("频道列表加载中...", true);
            return;
        }
        if (centerModule != null && centerModule.isVisible()) centerModule.hide();
        menuOpenedByLeftKey = true;
        showGroupChannelsMenu();
    }

    private void showGroupsMenu() {
        menuOpenedByLeftKey = false;
        Log.d(TAG, "showGroupsMenu grpSize=" + menuGroups.size() + " selGrp=" + selectedGroupIndex);
        if (menuGroups.size() > 0 && selectedGroupIndex >= menuGroups.size()) {
            selectedGroupIndex = 0;
        }
        focusOnGroupSide = true;
        menuPage = MENU_PAGE_GROUPS;
        updateMenuHeader();
        menuPanel.setVisibility(View.VISIBLE);
        groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
        scrollGroupToPosition(selectedGroupIndex);
        syncRightPanel();
        groupRecyclerView.requestFocus();
        resetMenuAutoHide();
    }

    private void showGroupChannelsMenu() {
        if (menuGroups.size() > 0 && selectedGroupIndex >= menuGroups.size()) {
            selectedGroupIndex = 0;
        }
        menuPage = MENU_PAGE_GROUP_CHANNELS;
        focusOnGroupSide = false;
        updateMenuHeader();
        menuPanel.setVisibility(View.VISIBLE);
        groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
        scrollGroupToPosition(selectedGroupIndex);
        scrollChannelToPosition(selectedChannelInGroup);
        if (Build.VERSION.SDK_INT < 20 && channelListContainer != null) {
            channelListContainer.requestFocus();
        } else if (channelRecyclerView != null) {
            channelRecyclerView.requestFocus();
        }
        resetMenuAutoHide();
    }

    private void showSettingsMenu() {
        menuPage = MENU_PAGE_SETTINGS;
        updateMenuHeader();
        handler.removeCallbacks(menuAutoHideRunnable);

        final String[] items = new String[]{
                "解码器模式  " + playbackModeLabel(),
                "开机自启    " + (autoStartOnBoot ? "开" : "关"),
                "关闭"
        };

        ListView listView = new ListView(this);
        final android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, items) {
            @Override
            public android.view.View getView(int position, android.view.View convertView,
                                             android.view.ViewGroup parent) {
                android.widget.TextView tv = (android.widget.TextView) super.getView(position, convertView, parent);
                tv.setTextSize(16);
                tv.setPadding(dp(16), dp(12), dp(16), dp(12));
                return tv;
            }
        };
        listView.setAdapter(adapter);

        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("设置")
                .setView(listView)
                .setCancelable(true)
                .setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(android.content.DialogInterface di) {
                        menuPage = MENU_PAGE_GROUPS;
                        groupRecyclerView.requestFocus();
                        resetMenuAutoHide();
                    }
                })
                .create();

        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, android.view.View view,
                                    int position, long id) {
                if (position == 0) {
                    togglePlaybackMode();
                    items[0] = "解码器模式  " + playbackModeLabel();
                    adapter.notifyDataSetChanged();
                } else if (position == 1) {
                    toggleAutoStart();
                    items[1] = "开机自启    " + (autoStartOnBoot ? "开" : "关");
                    adapter.notifyDataSetChanged();
                } else if (position == 2) {
                    dialog.dismiss();
                }
            }
        });

        dialog.show();
    }

    private void hideMenu() {
        Log.d(TAG, "hideMenu");
        handler.removeCallbacks(menuAutoHideRunnable);
        menuPanel.setVisibility(View.GONE);
        menuOpenedByLeftKey = false;
        hideSystemUi();
    }

    private void resetMenuAutoHide() {
        handler.removeCallbacks(menuAutoHideRunnable);
        handler.postDelayed(menuAutoHideRunnable, MENU_AUTO_HIDE_MS);
    }

    private void updateMenuHeader() {
        if (menuHeader == null) return;
        if (menuPage == MENU_PAGE_SETTINGS) {
            menuHeader.setText("设置");
        } else {
            String g = (selectedGroupIndex >= 0 && selectedGroupIndex < menuGroups.size())
                    ? menuGroups.get(selectedGroupIndex) : "全部";
            int sz = groupChannelMap.containsKey(g) ? groupChannelMap.get(g).size() : 0;
            menuHeader.setText(g + " (" + sz + ")  |  共 " + channels.size() + " 频道");
        }
    }

    private void syncRightPanel() {
        safeNotifyChannelAdapter();
        scrollChannelToPosition(selectedChannelInGroup);
    }

    private void onGroupSelected(int groupIdx) {
        selectedGroupIndex = groupIdx;
        selectedChannelInGroup = 0;
        groupAdapter.notifyDataSetChanged();
        syncRightPanel();
        updateMenuHeader();
        resetMenuAutoHide();
    }

    private void onGroupItemClicked(int position) {
        Log.d(TAG, "onGroupItemClicked pos=" + position + " totalGroups=" + menuGroups.size());
        if (position < menuGroups.size()) {
            onGroupSelected(position);
            focusOnGroupSide = false;
            if (Build.VERSION.SDK_INT < 20 && channelListContainer != null) {
                channelListContainer.requestFocus();
            } else if (channelRecyclerView != null) {
                channelRecyclerView.requestFocus();
            }
        } else if (position == menuGroups.size()) {
            showSettingsMenu();
        } else if (position == menuGroups.size() + 1) {
            hideMenu();
        }
    }

    private void onChannelClicked(int position) {
        Channel picked = getCurrentGroupChannels().get(position);
        int absIdx = channels.indexOf(picked);
        if (absIdx < 0) {
            absIdx = 0;
        }
        currentIndex = absIdx;
        selectedChannelInGroup = position;
        Log.i(TAG, "select_play channel=" + picked.name + " absIdx=" + absIdx);
        Channel playedCh = safeCurrentChannel("onChannelClicked");
        if (playedCh == null) return;
        String playedGroup = (playedCh.group != null && playedCh.group.length() > 0) ? playedCh.group : "默认";
        selectedGroupIndex = menuGroups.indexOf(playedGroup);
        if (selectedGroupIndex < 0) selectedGroupIndex = 0;
        requestCurrentStream();
        groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
        hideMenu();
    }

    private void togglePlaybackMode() {
        if (PLAYBACK_MODE_AUTO.equals(playbackMode)) {
            playbackMode = PLAYBACK_MODE_HW;
        } else if (PLAYBACK_MODE_HW.equals(playbackMode)) {
            playbackMode = PLAYBACK_MODE_SW;
        } else {
            playbackMode = PLAYBACK_MODE_AUTO;
        }
        preferences.edit().putString(PREF_PLAYBACK_MODE, playbackMode).apply();
        applyPlaybackModeToPlayerEngine();
        initExoPlayer();
        applyPlaybackModeToWebView();
    }

    private void toggleAutoStart() {
        autoStartOnBoot = !autoStartOnBoot;
        preferences.edit().putBoolean(PREF_AUTO_START, autoStartOnBoot).apply();
        if (autoStartOnBoot) {
            scheduleBootAlarm();
        } else {
            cancelBootAlarm();
        }
    }

    private List<Channel> getCurrentGroupChannels() {
        if (selectedGroupIndex < 0 || selectedGroupIndex >= menuGroups.size()) {
            return new ArrayList<>();
        }
        String g = menuGroups.get(selectedGroupIndex);
        List<Channel> chans = groupChannelMap.get(g);
        return chans != null ? chans : new ArrayList<Channel>();
    }

    private int findChannelIndexInGroup(int groupIndex, Channel target) {
        if (groupIndex < 0 || groupIndex >= menuGroups.size() || target == null) return 0;
        List<Channel> chans = groupChannelMap.get(menuGroups.get(groupIndex));
        if (chans == null) return 0;
        for (int i = 0; i < chans.size(); i++) {
            if (chans.get(i) == target || target.name.equals(chans.get(i).name)) {
                return i;
            }
        }
        return 0;
    }

    private void scrollGroupToPosition(int position) {
        if (groupRecyclerView == null) return;
        if (position < 0) position = 0;
        int total = menuGroups.size() + 2;
        if (position >= total) position = total - 1;
        final int targetPos = position;
        if (groupRecyclerView.getLayoutManager() instanceof LinearLayoutManager) {
            ((LinearLayoutManager) groupRecyclerView.getLayoutManager()).scrollToPositionWithOffset(targetPos, dp(4));
        } else {
            groupRecyclerView.scrollToPosition(targetPos);
        }
        groupRecyclerView.post(new Runnable() {
            @Override
            public void run() {
                RecyclerView.ViewHolder vh = groupRecyclerView.findViewHolderForAdapterPosition(targetPos);
                if (vh != null && vh.itemView != null) {
                    vh.itemView.requestFocus();
                }
            }
        });
    }

    private void scrollChannelToPosition(int position) {
        if (Build.VERSION.SDK_INT < 20) {
            if (channelListContainer == null || channelListInnerLayout == null) return;
            if (position < 0) position = 0;
            int total = channelItemAdapter.getItemCount();
            if (position >= total) position = Math.max(0, total - 1);
            final int targetPos = position;
            channelListContainer.post(new Runnable() {
                @Override
                public void run() {
                    int childCount = channelListInnerLayout.getChildCount();
                    if (childCount > 0 && targetPos < childCount) {
                        View target = channelListInnerLayout.getChildAt(targetPos);
                        if (target != null) {
                            int top = target.getTop();
                            channelListContainer.scrollTo(0, Math.max(0, top - dp(4)));
                            target.requestFocus();
                        }
                    }
                }
            });
        } else {
            if (channelRecyclerView == null) return;
            if (position < 0) position = 0;
            int total = channelItemAdapter.getItemCount();
            if (position >= total) position = Math.max(0, total - 1);
            final int targetPos = position;
            if (channelRecyclerView.getLayoutManager() instanceof LinearLayoutManager) {
                ((LinearLayoutManager) channelRecyclerView.getLayoutManager()).scrollToPositionWithOffset(targetPos, dp(4));
            } else {
                channelRecyclerView.scrollToPosition(targetPos);
            }
            channelRecyclerView.post(new Runnable() {
                @Override
                public void run() {
                    RecyclerView.ViewHolder vh = channelRecyclerView.findViewHolderForAdapterPosition(targetPos);
                    if (vh != null && vh.itemView != null) {
                        vh.itemView.requestFocus();
                    }
                }
            });
        }
    }

    private void refreshMenuAdapters() {
        if (groupAdapter != null) groupAdapter.notifyDataSetChanged();
        safeNotifyChannelAdapter();
    }

    private void appendNumber(int digit) {
        handler.removeCallbacks(numberCommitRunnable);
        if (numberBuffer.length() >= 3) {
            numberBuffer.setLength(0);
        }
        numberBuffer.append(digit);
        showOverlay("Channel " + numberBuffer.toString(), true);
        handler.postDelayed(numberCommitRunnable, 1200);
    }

    private void commitNumberInput() {
        if (numberBuffer.length() == 0 || channels.isEmpty()) return;
        try {
            int oneBased = Integer.parseInt(numberBuffer.toString());
            numberBuffer.setLength(0);
            if (oneBased >= 1 && oneBased <= channels.size()) {
                currentIndex = oneBased - 1;
                Channel ch = channels.get(currentIndex);
                String g = (ch.group != null && ch.group.length() > 0) ? ch.group : "默认";
                selectedGroupIndex = menuGroups.indexOf(g);
                if (selectedGroupIndex < 0) selectedGroupIndex = 0;
                selectedChannelInGroup = findChannelIndexInGroup(selectedGroupIndex, ch);
                requestCurrentStream();
            } else {
                showOverlay("Channel out of range", true);
            }
        } catch (NumberFormatException ignored) {
            numberBuffer.setLength(0);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        int keyCode = event.getKeyCode();
        boolean centerVisible = centerModule != null && centerModule.isVisible();
        boolean menuVisible = menuPanel.getVisibility() == View.VISIBLE;
        Log.d(TAG, "dispatchKey key=" + keyCode + "(" + KeyEvent.keyCodeToString(keyCode)
                + ") center=" + centerVisible + " menu=" + menuVisible);
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            appendNumber(keyCode - KeyEvent.KEYCODE_0);
            return true;
        }

        if (centerVisible) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_BACK) {
                centerModule.handleKey(keyCode);
                return true;
            }
        }

        if (menuVisible) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (focusOnGroupSide) moveGroupSelection(-1);
                else moveChannelSelection(-1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (focusOnGroupSide) moveGroupSelection(1);
                else moveChannelSelection(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (menuOpenedByLeftKey) {
                    // 左键打开的列表：再次按左键取消显示
                    hideMenu();
                    return true;
                }
                // OK 键打开的菜单：保留原有分组导航（频道侧 → 分组侧）
                if (!focusOnGroupSide) {
                    focusOnGroupSide = true;
                    groupRecyclerView.requestFocus();
                    refreshMenuAdapters();
                    resetMenuAutoHide();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (focusOnGroupSide) {
                    if (selectedGroupIndex < menuGroups.size()) {
                        focusOnGroupSide = false;
                        View focusTarget = (Build.VERSION.SDK_INT < 20 && channelListContainer != null) ? channelListContainer : channelRecyclerView;
                        if (focusTarget != null) focusTarget.requestFocus();
                        refreshMenuAdapters();
                    } else {
                        onGroupItemClicked(selectedGroupIndex);
                    }
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                if (focusOnGroupSide) {
                    onGroupItemClicked(selectedGroupIndex);
                } else {
                    List<Channel> chans = getCurrentGroupChannels();
                    if (selectedChannelInGroup >= 0 && selectedChannelInGroup < chans.size()) {
                        onChannelClicked(selectedChannelInGroup);
                    }
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                hideMenu();
                return true;
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) { changeChannel(-1); return true; }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { changeChannel(1); return true; }
        // 左键：显示节目频道列表（不再呼出个人中心）；列表已显示时由上面的 menuVisible 分支处理关闭
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { showChannelsMenu(); return true; }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { switchLine(1); return true; }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MENU) {
            toggleMenu(); return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) { finish(); return true; }
        return super.dispatchKeyEvent(event);
    }

    private void moveGroupSelection(int delta) {
        int adapterTotal = menuGroups.size() + 2;
        if (adapterTotal <= 0) return;
        int oldIdx = selectedGroupIndex;
        selectedGroupIndex = (selectedGroupIndex + delta + adapterTotal) % adapterTotal;

        boolean isGroup = selectedGroupIndex < menuGroups.size();
        if (isGroup && (oldIdx >= menuGroups.size() || !menuGroups.get(selectedGroupIndex).equals(
                (oldIdx >= 0 && oldIdx < menuGroups.size()) ? menuGroups.get(oldIdx) : null))) {
            selectedChannelInGroup = 0;
            syncRightPanel();
            updateMenuHeader();
        } else if (!isGroup) {
            safeNotifyChannelAdapter();
        }
        if (Build.VERSION.SDK_INT >= 20) {
            groupAdapter.notifyItemChanged(oldIdx);
            groupAdapter.notifyItemChanged(selectedGroupIndex);
        } else {
            groupAdapter.notifyDataSetChanged();
        }
        scrollGroupToPosition(selectedGroupIndex);
        resetMenuAutoHide();
    }

    private void moveChannelSelection(int delta) {
        List<Channel> chans = getCurrentGroupChannels();
        int total = chans.size();
        if (total <= 0) return;
        int oldSel = selectedChannelInGroup;
        selectedChannelInGroup = (selectedChannelInGroup + delta + total) % total;
        if (Build.VERSION.SDK_INT >= 20) {
            channelItemAdapter.notifyItemChanged(oldSel);
            channelItemAdapter.notifyItemChanged(selectedChannelInGroup);
        } else {
            safeNotifyChannelAdapter();
        }
        scrollChannelToPosition(selectedChannelInGroup);
        resetMenuAutoHide();
    }

    private void handleTouchTap(float x, float y) {
        Log.d(TAG, "handleTouchTap x=" + (int)x + " y=" + (int)y
                + " menuVis=" + (menuPanel.getVisibility() == View.VISIBLE)
                + " inMenu=" + isPointInsideMenu(x, y));
        if (menuPanel.getVisibility() == View.VISIBLE) {
            if (!isPointInsideMenu(x, y)) {
                hideMenu();
            }
            return;
        }
        toggleMenu();
    }

    private void handleTouchSwipe(float dx, float dy, boolean startedInMenu) {
        if (centerModule != null && centerModule.isVisible()) {
            if (Math.abs(dx) > Math.abs(dy) && dx < 0) {
                centerModule.hide();
            }
            return;
        }
        if (menuPanel.getVisibility() == View.VISIBLE && startedInMenu) {
            if (Math.abs(dx) > Math.abs(dy)) {
                if (dx < 0) {
                    focusOnGroupSide = false;
                    View focusTarget = (Build.VERSION.SDK_INT < 20 && channelListContainer != null) ? channelListContainer : channelRecyclerView;
                    if (focusTarget != null) focusTarget.requestFocus();
                    refreshMenuAdapters();
                } else {
                    focusOnGroupSide = true;
                    groupRecyclerView.requestFocus();
                    refreshMenuAdapters();
                }
            }
            return;
        }
        if (Math.abs(dx) > Math.abs(dy)) {
            if (dx < 0) {
                if (centerModule != null) centerModule.toggle();
            } else {
                switchLine(1);
            }
        } else {
            changeChannel(dy > 0 ? 1 : -1);
        }
    }

    private boolean isPointInsideMenu(float x, float y) {
        return menuPanel.getVisibility() == View.VISIBLE
                && x >= menuPanel.getLeft() && x <= menuPanel.getRight()
                && y >= menuPanel.getTop() && y <= menuPanel.getBottom();
    }

    private void hideSystemUi() {
        root.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUi();
        }
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return (int) (value * density + 0.5f);
    }

    private String getDeviceId() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.length() == 0) {
            androidId = "dev_" + Build.MODEL.replaceAll("[^a-zA-Z0-9]", "_");
        }
        return "tv_" + androidId.substring(0, Math.min(16, androidId.length()));
    }

    private void initRuyi() {
        String deviceId = getDeviceId();
        Log.i(TAG, "ruyi_init deviceId=" + deviceId);
        ruyiApi = new RuyiApi(this, deviceId);

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "version_check_first_attempt");
                checkAppVersion();
            }
        }, 3000);

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                Log.i(TAG, "version_check_retry_network_ready");
                checkAppVersion();
            }
        }, 12000);

        ruyiApi.autoRegisterOrLogin(new RuyiApi.RuyiCallback() {
            @Override
            public void onResult(final RuyiApi.RuyiResult result) {
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (result.isSuccess()) {
                            Log.i(TAG, "ruyi_login_ok vip=" + ruyiApi.getVipTime() + " user=" + ruyiApi.getUsername());
                            ruyiStatusStr = "Ruyi: OK | User: " + ruyiApi.getUsername()
                                    + " | VIP: " + (ruyiApi.isVip() ? "Yes" : "No")
                                    + " | Dev: " + ruyiApi.getDeviceId();
                            applyBlockedState(false, null);
                            if (centerModule != null) centerModule.refreshAccountInfo();
                        } else {
                            Log.w(TAG, "ruyi_login_fail code=" + result.code + " msg=" + result.message);
                            ruyiStatusStr = "Ruyi: code=" + result.code + " msg=" + result.message;
                            if (result.code == 114) {
                                applyBlockedState(true, "ban");
                            } else if (result.code == 102) {
                                applyBlockedState(true, "app_closed");
                            }
                        }
                        updateRuyiStatus();
                    }
                });
            }
        });
        handler.postDelayed(ruyiHeartbeatRunnable, 60000);
    }

    private void checkAppVersion() {
        try {
            String currentVer = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            Log.i(TAG, "version_check_start currentVer=" + currentVer + " ruyiApi=" + (ruyiApi != null));
            if (ruyiApi == null) {
                Log.w(TAG, "version_check_abort ruyiApi is null");
                return;
            }
            ruyiApi.checkVersion(currentVer, new RuyiApi.VersionCallback() {
                @Override
                public void onVersionResult(final RuyiApi.VersionInfo info) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            Log.i(TAG, "version_check_result hasUpdate=" + info.hasUpdate
                                    + " remoteVer=" + info.remoteVersion
                                    + " url=" + info.updateUrl
                                    + " compel=" + info.compel);
                            if (info.hasUpdate) {
                                showVersionDialog(info);
                            } else {
                                Log.i(TAG, "version_check_no_update current=" + currentVer + " remote=" + info.remoteVersion);
                            }
                        }
                    });
                }
            });
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "checkAppVersion error: " + e.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "checkAppVersion crash: " + e.getMessage());
        }
    }

    private void showVersionDialog(final RuyiApi.VersionInfo info) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (versionDialogShown) {
                        Log.i(TAG, "showVersionDialog skip_already_shown");
                        return;
                    }
                    versionDialogShown = true;
                    Log.i(TAG, "showVersionDialog hasUpdate=true url=" + info.updateUrl + " compel=" + info.compel);
                    if (isFinishing()) {
                        Log.w(TAG, "showVersionDialog SKIP_ACTIVITY_FINISHING");
                        return;
                    }
                    AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                    builder.setTitle("发现新版本 v" + info.remoteVersion);
                    StringBuilder msg = new StringBuilder();
                    msg.append("当前版本: ").append(getVersionNameShort()).append("\n");
                    msg.append("最新版本: ").append(info.remoteVersion).append("\n\n");
                    if (info.updateNotes != null && info.updateNotes.length() > 0) {
                        msg.append("更新内容:\n").append(info.updateNotes).append("\n\n");
                    }
                    msg.append("是否立即下载并更新?");
                    builder.setMessage(msg.toString());
                    builder.setPositiveButton("立即更新", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            dialog.dismiss();
                            downloadAndInstall(info);
                        }
                    });
                    if (!info.compel) {
                        builder.setNegativeButton("稍后再说", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                dialog.dismiss();
                            }
                        });
                    }
                    builder.setCancelable(!info.compel);
                    Log.i(TAG, "showVersionDialog BEFORE_SHOW");
                    builder.show();
                    Log.i(TAG, "showVersionDialog AFTER_SHOW");
                } catch (Exception e) {
                    Log.w(TAG, "showVersionDialog error: " + e.getMessage());
                }
            }
        });
    }

    private String getVersionNameShort() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private File getUpdateDownloadDir() {
        File dir;
        if (Build.VERSION.SDK_INT >= 29) {
            dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "apk_updates");
        } else {
            dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "apk_updates");
        }
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private String buildTargetApkName(String url) {
        String suffix = "";
        try {
            int q = url.indexOf('?');
            String clean = q > 0 ? url.substring(0, q) : url;
            int sl = clean.lastIndexOf('/');
            if (sl > 0) suffix = clean.substring(sl + 1);
        } catch (Exception ignored) {}
        if (suffix == null || suffix.isEmpty() || !suffix.endsWith(".apk")) {
            try {
                String md5 = Integer.toHexString(url.hashCode());
                suffix = "update_" + md5 + ".apk";
            } catch (Exception e) {
                suffix = "update.apk";
            }
        }
        return suffix;
    }

    private File findExistingApk(String url, long expectedSize) {
        File dir = getUpdateDownloadDir();
        String targetName = buildTargetApkName(url);
        File target = new File(dir, targetName);
        if (target.exists()) {
            if (expectedSize > 0 && target.length() == expectedSize) {
                Log.i(TAG, "update_found_existing_apk size=" + target.length() + " file=" + target.getAbsolutePath());
                return target;
            }
            if (expectedSize <= 0 && target.length() > 1024 * 1024) {
                Log.i(TAG, "update_found_existing_apk (no size check) file=" + target.getAbsolutePath());
                return target;
            }
        }
        File[] olds = dir.listFiles(new java.io.FileFilter() {
            @Override
            public boolean accept(File f) {
                return f.getName().endsWith(".apk") && !f.getName().endsWith(".part");
            }
        });
        if (olds != null) {
            for (File f : olds) {
                if (expectedSize > 0 && f.length() == expectedSize) {
                    Log.i(TAG, "update_found_matching_size_apk size=" + f.length() + " file=" + f.getAbsolutePath());
                    return f;
                }
            }
        }
        return null;
    }

    private void downloadAndInstall(final RuyiApi.VersionInfo info) {
        Log.i(TAG, "downloadAndInstall ENTER url=" + info.updateUrl);
        if (info.updateUrl == null || info.updateUrl.length() == 0) {
            Log.w(TAG, "updateUrl is empty, cannot download");
            return;
        }

        if (downloadingNow) {
            Log.i(TAG, "downloadAndInstall SKIP_ALREADY_DOWNLOADING");
            return;
        }
        downloadingNow = true;

        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                File targetFile = null;
                File partFile = null;
                BufferedInputStream bis = null;
                FileOutputStream fos = null;
                try {
                    File downloadDir = getUpdateDownloadDir();
                    String targetName = buildTargetApkName(info.updateUrl);
                    targetFile = new File(downloadDir, targetName);

                    File existing = findExistingApk(info.updateUrl, -1);
                    if (existing != null && existing.exists()) {
                        final File apkFile = existing;
                        Log.i(TAG, "update_found_existing_skip_network=" + apkFile.getAbsolutePath() + " size=" + apkFile.length());
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                showInstallConfirmDialog(apkFile);
                            }
                        });
                        return;
                    }

                    Log.i(TAG, "update_no_local_apk_connecting_server...");
                    URL url = new URL(info.updateUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(15000);
                    conn.setRequestMethod("GET");
                    conn.setInstanceFollowRedirects(true);
                    conn.connect();
                    int responseCode = conn.getResponseCode();
                    Log.i(TAG, "update_server_response code=" + responseCode);
                    if (responseCode != 200 && responseCode != 206) {
                        throw new IOException("HTTP " + responseCode);
                    }
                    long contentLength = -1;
                    String clHeader = conn.getHeaderField("Content-Length");
                    if (clHeader != null) {
                        try { contentLength = Long.parseLong(clHeader); } catch (NumberFormatException ignored) {}
                    }
                    if (contentLength < 0) {
                        int clInt = conn.getContentLength();
                        contentLength = clInt > 0 ? clInt : -1;
                    }
                    Log.i(TAG, "update_server_content_length=" + contentLength);
                    conn.disconnect();
                    conn = null;

                    existing = findExistingApk(info.updateUrl, contentLength);
                    if (existing != null && existing.exists() && existing.length() >= contentLength - 1024) {
                        final File apkFile = existing;
                        Log.i(TAG, "update_skip_download_after_check=" + apkFile.getAbsolutePath() + " size=" + apkFile.length());
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                showInstallConfirmDialog(apkFile);
                            }
                        });
                        return;
                    }

                    partFile = new File(downloadDir, targetName + ".part");
                    long downloaded = partFile.exists() ? partFile.length() : 0;
                    long totalSize = contentLength > 0 ? contentLength : -1;
                    if (downloaded > 0 && totalSize > 0 && downloaded >= totalSize - 1024) {
                        if (!partFile.renameTo(targetFile)) {
                            copyFile(partFile, targetFile);
                        }
                        if (partFile.exists()) {
                            partFile.delete();
                        }
                        final File apkFile = targetFile;
                        Log.i(TAG, "update_part_already_complete renamed=" + apkFile.getAbsolutePath());
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                showInstallConfirmDialog(apkFile);
                            }
                        });
                        return;
                    }

                    final long fTotalSize = totalSize;
                    final long fResumeFrom = downloaded;
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (fResumeFrom > 0) {
                                showUpdatePanel("断点续传中 " + (fResumeFrom / 1024) + "KB ...");
                            } else {
                                showUpdatePanel("正在连接服务器...");
                            }
                        }
                    });

                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    conn.setRequestMethod("GET");
                    conn.setInstanceFollowRedirects(true);
                    if (downloaded > 0) {
                        conn.setRequestProperty("Range", "bytes=" + downloaded + "-");
                    }
                    conn.connect();
                    responseCode = conn.getResponseCode();
                    if (downloaded > 0 && responseCode == 206) {
                        Log.i(TAG, "update_resume_supported resumeFrom=" + downloaded);
                        String clHeader2 = conn.getHeaderField("Content-Length");
                        long cl = -1;
                        if (clHeader2 != null) { try { cl = Long.parseLong(clHeader2); } catch (NumberFormatException ignored) {} }
                        if (cl > 0 && totalSize < 0) totalSize = downloaded + cl;
                        fos = new FileOutputStream(partFile, true);
                    } else if (responseCode == 200) {
                        if (downloaded > 0) {
                            Log.i(TAG, "update_resume_not_supported restart_from_zero");
                            downloaded = 0;
                            if (partFile.exists()) partFile.delete();
                        }
                        String clHeader3 = conn.getHeaderField("Content-Length");
                        if (clHeader3 != null) { try { totalSize = Long.parseLong(clHeader3); } catch (NumberFormatException ignored) {} }
                        if (totalSize < 0) {
                            int clInt2 = conn.getContentLength();
                            totalSize = clInt2 > 0 ? clInt2 : -1;
                        }
                        fos = new FileOutputStream(partFile, false);
                    } else {
                        throw new IOException("HTTP " + responseCode);
                    }

                    bis = new BufferedInputStream(conn.getInputStream(), 65536);
                    byte[] buf = new byte[8192];
                    long totalNow = downloaded;
                    long lastUpdate = 0;
                    while (true) {
                        if (downloadCancelled) {
                            Log.i(TAG, "update_cancelled_while_downloading");
                            break;
                        }
                        int read = bis.read(buf);
                        if (read == -1) break;
                        fos.write(buf, 0, read);
                        totalNow += read;
                        long now = System.currentTimeMillis();
                        if (now - lastUpdate > 400) {
                            final long fDownloaded = totalNow;
                            final int pct = totalSize > 0 ? (int)(fDownloaded * 100 / totalSize) : -1;
                            final long kbDone = fDownloaded / 1024;
                            final long kbTotal = totalSize / 1024;
                            final String progressText;
                            if (pct >= 0) {
                                progressText = "下载中 " + pct + "% (" + kbDone + "/" + kbTotal + "KB)";
                            } else {
                                progressText = "下载中 " + kbDone + "KB";
                            }
                            handler.post(new Runnable() {
                                @Override
                                public void run() {
                                    updateProgressPanel(pct, progressText);
                                }
                            });
                            lastUpdate = now;
                        }
                    }
                    fos.flush();

                    if (downloadCancelled) {
                        Log.i(TAG, "update_cancelled_partial saved=" + totalNow);
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                hideUpdatePanel();
                            }
                        });
                        return;
                    }

                    if (totalSize > 0 && totalNow < totalSize - 1024) {
                        Log.w(TAG, "update_incomplete_download saved=" + totalNow + " expected=" + totalSize);
                        final long fSaved = totalNow;
                        final long fExpected = totalSize;
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                hideUpdatePanel();
                                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                                builder.setTitle("下载中断");
                                builder.setMessage("检测到下载未完成，下次将自动断点续传。\n\n已保存 " + (fSaved/1024) + "KB / " + (fExpected/1024) + "KB");
                                builder.setPositiveButton("好的", null);
                                builder.show();
                            }
                        });
                        return;
                    }

                    if (!partFile.renameTo(targetFile)) {
                        copyFile(partFile, targetFile);
                    }
                    if (partFile.exists()) {
                        partFile.delete();
                    }
                    cleanOldApks(downloadDir, targetFile);

                    Log.i(TAG, "update_download_complete file=" + targetFile.getAbsolutePath() + " size=" + targetFile.length());
                    final File apkFile = targetFile;
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            hideUpdatePanel();
                            showInstallConfirmDialog(apkFile);
                        }
                    });
                } catch (Exception e) {
                    Log.e(TAG, "download failed: " + e.getMessage());
                    final String errMsg = e.getMessage();
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            hideUpdatePanel();
                            AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                            builder.setTitle("下载失败");
                            builder.setMessage("无法下载更新包: " + errMsg + "\n\n是否改用浏览器下载?");
                            builder.setPositiveButton("浏览器下载", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface dialog, int which) {
                                    dialog.dismiss();
                                    try {
                                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(info.updateUrl)));
                                    } catch (Exception ex) {
                                        Log.w(TAG, "open browser failed: " + ex.getMessage());
                                    }
                                }
                            });
                            builder.setNegativeButton("取消", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface dialog, int which) {
                                    dialog.dismiss();
                                }
                            });
                            builder.show();
                        }
                    });
                } finally {
                    try { if (fos != null) fos.close(); } catch (Exception ignored) {}
                    try { if (bis != null) bis.close(); } catch (Exception ignored) {}
                    try { if (conn != null) conn.disconnect(); } catch (Exception ignored) {}
                    downloadingNow = false;
                }
            }
        }).start();
    }

    private void copyFile(File src, File dst) throws IOException {
        BufferedInputStream bis = new BufferedInputStream(new java.io.FileInputStream(src));
        BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(dst));
        byte[] buf = new byte[8192];
        int n;
        while ((n = bis.read(buf)) > 0) bos.write(buf, 0, n);
        bis.close();
        bos.close();
    }

    private void cleanOldApks(File dir, File keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.equals(keep)) continue;
            if (f.getName().endsWith(".apk") || f.getName().endsWith(".part")) {
                try {
                    f.delete();
                    Log.d(TAG, "update_clean_old=" + f.getName());
                } catch (Exception ignored) {}
            }
        }
    }

    private void showInstallConfirmDialog(final File apkFile) {
        Log.i(TAG, "showInstallConfirmDialog CALLED file=" + apkFile.getAbsolutePath() + " exists=" + apkFile.exists() + " size=" + apkFile.length());
        if (apkFile == null || !apkFile.exists() || apkFile.length() < 1024 * 1024) {
            Log.w(TAG, "showInstallConfirmDialog invalid apk file");
            return;
        }
        if (isFinishing()) {
            Log.w(TAG, "showInstallConfirmDialog activity finishing, skip dialog, direct install");
            installApk(apkFile);
            return;
        }
        try {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("下载完成");
        builder.setMessage("新版本已下载就绪，是否立即安装?");
        builder.setPositiveButton("立即安装", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface dialog, int which) {
                dialog.dismiss();
                installApk(apkFile);
            }
        });
        builder.setNegativeButton("稍后安装", new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface dialog, int which) {
                dialog.dismiss();
            }
        });
        builder.setCancelable(true);
        builder.show();
        } catch (Exception e) {
            Log.e(TAG, "showInstallConfirmDialog error: " + e.getMessage());
            installApk(apkFile);
        }
    }

    private void installApk(File apkFile) {
        try {
            if (apkFile == null || !apkFile.exists()) {
                Log.e(TAG, "installApk SKIP_FILE_NOT_EXISTS");
                return;
            }
            long sz = apkFile.length();
            if (sz < 1024 * 1024) {
                Log.e(TAG, "installApk SKIP_FILE_TOO_SMALL size=" + sz);
                return;
            }
            Log.i(TAG, "installApk ENTER file=" + apkFile.getAbsolutePath() + " size=" + sz);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Uri apkUri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                apkUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", apkFile);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                apkUri = Uri.fromFile(apkFile);
            }
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            startActivity(intent);
            Log.i(TAG, "installApk launched uri=" + apkUri);
        } catch (Exception e) {
            Log.e(TAG, "installApk error: " + e.getMessage());
        }
    }

    private void updateRuyiStatus() {
        if (ruyiStatusText != null) {
            if (ruyiApi != null && ruyiApi.isRegistered()) {
                ruyiStatusStr = "Ruyi: OK | " + ruyiApi.getUsername()
                        + " | VIP:" + (ruyiApi.isVip() ? "Yes" : "No");
            }
            ruyiStatusText.setText(ruyiStatusStr);
            ruyiStatusText.setVisibility(View.VISIBLE);
            handler.removeCallbacks(hideRuyiStatusRunnable);
            handler.postDelayed(hideRuyiStatusRunnable, 7000);
        }
    }

    private final Runnable hideRuyiStatusRunnable = new Runnable() {
        @Override
        public void run() {
            if (ruyiStatusText != null) {
                ruyiStatusText.setVisibility(View.GONE);
            }
        }
    };

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        // 正常退出：清除会话存活标记。保留该标记意味着进程被异常杀死，
        // 下次启动会据此判断上次使用的引擎是否需要拉黑。
        try {
            preferences.edit().putBoolean(PREF_SESSION_ALIVE, false).apply();
        } catch (Throwable ignored) {
        }
        if (centerModule != null) {
            centerModule.destroy();
            centerModule = null;
        }
        handler.removeCallbacksAndMessages(null);
        if (bridgeWebView != null) {
            bridgeWebView.stopLoading();
            bridgeWebView.loadUrl("about:blank");
            bridgeWebView.removeJavascriptInterface("YspAndroid");
            bridgeWebView.destroy();
            bridgeWebView = null;
        }
        releasePlayer();
        if (mUseIjkPlayer) {
            if (mIjkSurfaceView != null) {
                mIjkSurfaceView.setVisibility(View.GONE);
                mIjkSurfaceView = null;
            }
        } else {
            if (playerView != null) {
                playerView.setPlayer(null);
                playerView = null;
            }
        }
        Log.i(TAG, "destroy_cleanup_complete");
        super.onDestroy();
    }

    private final class BridgeCallbacks {
        @JavascriptInterface
        public void onChannels(final String json) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    onChannelsLoaded(json);
                }
            });
        }

        @JavascriptInterface
        public void onError(final String scope, final String message) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if ("channels".equals(scope) && !channelsLoaded && bridgeAttempts < 12) {
                        return;
                    }
                    Log.w(TAG, "protocol_error scope=" + scope + " message=" + message);
                    showOverlay("Protocol error (" + scope + "): " + message, false);
                }
            });
        }

        @JavascriptInterface
        public void onPlayback(final String requestId, final String json) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    Log.i(TAG, "web_playback id=" + requestId + " result=" + json);
                    onPlaybackResult(requestId, json);
                }
            });
        }
    }

    private static final class StreamLine {
        final String url;
        final String source;
        volatile boolean good = false;
        volatile boolean checked = false;
        volatile long latencyMs = -1;

        StreamLine(String url, String source) {
            this.url = url;
            this.source = source;
        }
    }

    private static final class Channel {
        final String name;
        final String group;
        final List<StreamLine> lines = new ArrayList<>();
        int currentLineIndex = 0;
        int absIndex = 0;
        // 用户手动切换过线路：换台时保留其选择，不再自动改回延迟最优线路
        boolean userPickedLine = false;

        Channel(String name, String group) {
            this.name = name;
            this.group = group;
        }
    }

    private final class GroupAdapter extends RecyclerView.Adapter<GroupAdapter.VH> {

        @Override
        public VH onCreateViewHolder(android.view.ViewGroup parent, int viewType) {
            TextView tv = new TextView(MainActivity.this);
            tv.setTextSize(19);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setSingleLine(true);
            tv.setFocusable(true);
            tv.setClickable(true);
            int h = dp(44);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, h);
            int innerPad = dp(10);
            tv.setPadding(innerPad, dp(4), innerPad, dp(4));
            tv.setTextColor(Color.WHITE);
            tv.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(6));
            tv.setBackground(bg);
            return new VH(tv);
        }

        @Override
        public void onBindViewHolder(VH holder, final int position) {
            TextView tv = holder.textView;
            int total = menuGroups.size() + 2;
            if (position == total - 2) {
                tv.setText("⚙ 设置");
                tv.setTextColor(0xFFCCCCCC);
            } else if (position == total - 1) {
                tv.setText("✕ 关闭");
                tv.setTextColor(0xFFCCCCCC);
            } else if (position < menuGroups.size()) {
                String g = menuGroups.get(position);
                int sz = groupChannelMap.containsKey(g) ? groupChannelMap.get(g).size() : 0;
                tv.setText(g + " (" + sz + ")");
                tv.setTextColor(0xFFE0E0E0);
            } else {
                tv.setText("—");
                tv.setTextColor(0xFF888888);
            }

            GradientDrawable bg = (GradientDrawable) tv.getBackground();
            if (position == selectedGroupIndex) {
                bg.setColor(0xFF1D6FFF);
                bg.setStroke(0, 0);
                tv.setTextColor(Color.WHITE);
            } else {
                bg.setColor(Color.TRANSPARENT);
                bg.setStroke(0, 0);
            }

            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onGroupItemClicked(position);
                }
            });
        }

        @Override
        public int getItemCount() {
            return menuGroups.size() + 2;
        }

        class VH extends RecyclerView.ViewHolder {
            TextView textView;
            VH(TextView v) {
                super(v);
                textView = v;
            }
        }
    }

    private final class ChannelItemAdapter extends RecyclerView.Adapter<ChannelItemAdapter.VH> {

        private List<Channel> items = new ArrayList<>();

        List<Channel> getItems() {
            return items;
        }

        void updateData(List<Channel> newList) {
            items = new ArrayList<>(newList != null ? newList : new ArrayList<Channel>());
            notifyDataSetChanged();
        }

        void setItems(List<Channel> newList) {
            items = new ArrayList<>(newList != null ? newList : new ArrayList<Channel>());
        }

        /** 缓存行内子 View 引用，供复用时重新绑定内容，避免重复创建 View。 */
        private final class RowHolder {
            final LinearLayout container;
            final TextView numView;
            final TextView nameView;
            final TextView latencyView;
            final GradientDrawable bg;

            RowHolder(LinearLayout container, TextView numView, TextView nameView,
                    TextView latencyView, GradientDrawable bg) {
                this.container = container;
                this.numView = numView;
                this.nameView = nameView;
                this.latencyView = latencyView;
                this.bg = bg;
            }
        }

        private static final int TAG_ROW_HOLDER = 0x7F0A0001;

        LinearLayout createItemView(final Channel ch, final int position) {
            LinearLayout container = new LinearLayout(MainActivity.this);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setFocusable(true);
            container.setClickable(true);
            int h = dp(46);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, h);
            clp.setMargins(dp(4), dp(2), dp(4), dp(2));
            container.setLayoutParams(clp);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(6));
            container.setBackground(bg);

            TextView numView = new TextView(MainActivity.this);
            numView.setTextSize(13);
            int numW = dp(44);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(numW, ViewGroup.LayoutParams.WRAP_CONTENT);
            numView.setLayoutParams(nlp);
            numView.setGravity(Gravity.CENTER);
            numView.setSingleLine(true);

            TextView nameView = new TextView(MainActivity.this);
            nameView.setTextSize(19);
            nameView.setSingleLine(true);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            nameView.setLayoutParams(mlp);

            TextView latencyView = new TextView(MainActivity.this);
            latencyView.setTextSize(12);
            latencyView.setGravity(Gravity.CENTER);
            latencyView.setSingleLine(true);
            int latW = dp(70);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(latW, ViewGroup.LayoutParams.WRAP_CONTENT);
            latencyView.setLayoutParams(llp);

            container.addView(numView);
            container.addView(nameView);
            container.addView(latencyView);
            container.setTag(TAG_ROW_HOLDER, new RowHolder(container, numView, nameView, latencyView, bg));

            bindItemView(container, ch, position);
            return container;
        }

        /**
         * 把频道数据绑定到已有的行 View 上。每次调用都会重置所有可变样式，
         * 因此同一 View 可在任意频道之间复用而不会残留上一次的状态。
         */
        void bindItemView(LinearLayout container, final Channel ch, final int position) {
            Object tag = container.getTag(TAG_ROW_HOLDER);
            if (!(tag instanceof RowHolder)) return;
            RowHolder h = (RowHolder) tag;

            // 先重置为默认样式，再按状态覆盖，避免复用时颜色串位
            h.numView.setTextColor(0xFFBBBBBB);
            h.nameView.setTextColor(Color.WHITE);
            h.latencyView.setTextColor(Color.GRAY);
            h.bg.setColor(0x00000000);

            h.numView.setText(String.format("%03d", position + 1));
            h.nameView.setText(ch.name);

            StreamLine best = findBestLine(ch);
            if (best != null) {
                if (!best.checked) {
                    h.latencyView.setText("...");
                    h.latencyView.setTextColor(0xFF888888);
                } else if (!best.good) {
                    h.latencyView.setText("维护中");
                    h.latencyView.setTextColor(Color.parseColor("#B71C1C"));
                } else {
                    h.latencyView.setText(best.latencyMs + "ms");
                    h.latencyView.setTextColor(latencyColor(best.latencyMs, true));
                }
            } else {
                h.latencyView.setText("—");
                h.latencyView.setTextColor(0xFF555555);
            }

            int absIdx = ch.absIndex;
            if (position == selectedChannelInGroup && !focusOnGroupSide) {
                h.bg.setColor(0xFF1D6FFF);
                h.numView.setTextColor(0xFFFFFFFF);
                h.latencyView.setTextColor(Color.WHITE);
            } else if (absIdx == currentIndex) {
                h.bg.setColor(0x44222222);
                h.nameView.setTextColor(0xFFE0E0E0);
            }

            container.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onChannelClicked(position);
                }
            });
        }

        @Override
        public VH onCreateViewHolder(android.view.ViewGroup parent, int viewType) {
            LinearLayout container = new LinearLayout(MainActivity.this);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setFocusable(true);
            container.setClickable(true);
            int h = dp(46);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, h);
            clp.setMargins(dp(4), dp(2), dp(4), dp(2));
            container.setLayoutParams(clp);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(6));
            container.setBackground(bg);

            TextView numView = new TextView(MainActivity.this);
            numView.setTextSize(13);
            numView.setTextColor(0xFFBBBBBB);
            int numW = dp(44);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(numW, ViewGroup.LayoutParams.WRAP_CONTENT);
            numView.setLayoutParams(nlp);
            numView.setGravity(Gravity.CENTER);
            numView.setSingleLine(true);
            // API 19 必须设置初始文本，否则空文本测量高度=0，setText后也不重绘
            numView.setText("000");

            TextView nameView = new TextView(MainActivity.this);
            nameView.setTextSize(19);
            nameView.setTextColor(Color.WHITE);
            nameView.setSingleLine(true);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            nameView.setLayoutParams(mlp);

            TextView latencyView = new TextView(MainActivity.this);
            latencyView.setTextSize(12);
            latencyView.setTextColor(Color.GRAY);
            latencyView.setGravity(Gravity.CENTER);
            latencyView.setSingleLine(true);
            int latW = dp(70);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(latW, ViewGroup.LayoutParams.WRAP_CONTENT);
            latencyView.setLayoutParams(llp);
            // API 19 必须设置初始文本
            latencyView.setText("---");

            container.addView(numView);
            container.addView(nameView);
            container.addView(latencyView);
            return new VH(container, numView, nameView, latencyView);
        }

        @Override
        public void onBindViewHolder(VH holder, final int position) {
            if (position < 0 || position >= items.size()) return;
            Channel ch = items.get(position);
            int absIdx = ch.absIndex;

            holder.numView.setText(String.format("%03d", position + 1));
            holder.numView.setTextColor(0xFFBBBBBB);
            holder.nameView.setText(ch.name);

            StreamLine best = findBestLine(ch);
            if (best != null) {
                if (!best.checked) {
                    holder.latencyView.setText("...");
                    holder.latencyView.setTextColor(0xFF888888);
                } else if (!best.good) {
                    holder.latencyView.setText("维护中");
                    holder.latencyView.setTextColor(Color.parseColor("#B71C1C"));
                } else {
                    holder.latencyView.setText(best.latencyMs + "ms");
                    holder.latencyView.setTextColor(latencyColor(best.latencyMs, true));
                }
            } else {
                holder.latencyView.setText("—");
                holder.latencyView.setTextColor(0xFF555555);
            }

            GradientDrawable bg = (GradientDrawable) holder.container.getBackground();
            if (position == selectedChannelInGroup && !focusOnGroupSide) {
                bg.setColor(0xFF1D6FFF);
                bg.setStroke(0, 0);
                holder.nameView.setTextColor(Color.WHITE);
                holder.numView.setTextColor(0xFFFFFFFF);
                holder.latencyView.setTextColor(Color.WHITE);
            } else if (absIdx == currentIndex) {
                bg.setColor(0x44222222);
                bg.setStroke(0, 0);
                holder.numView.setTextColor(0xFFBBBBBB);
                holder.nameView.setTextColor(0xFFE0E0E0);
            } else {
                bg.setColor(Color.TRANSPARENT);
                bg.setStroke(0, 0);
                holder.numView.setTextColor(0xFFBBBBBB);
                holder.nameView.setTextColor(Color.WHITE);
            }

            // API 19 兼容：强制子视图重绘以确保文本显示
            if (Build.VERSION.SDK_INT < 20) {
                holder.numView.invalidate();
                holder.latencyView.invalidate();
                holder.itemView.invalidate();
            }

            holder.container.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onChannelClicked(position);
                }
            });
        }

        /** 找到频道中最优线路：优先已检测且正常的，其次已检测的，最后取 currentLineIndex */
        private StreamLine findBestLine(Channel ch) {
            if (ch == null || ch.lines.isEmpty()) return null;
            // 1. 已检测且正常的线路中选延迟最低的
            StreamLine best = null;
            long bestLat = Long.MAX_VALUE;
            for (StreamLine sl : ch.lines) {
                if (sl.checked && sl.good) {
                    if (sl.latencyMs >= 0 && sl.latencyMs < bestLat) {
                        bestLat = sl.latencyMs;
                        best = sl;
                    }
                }
            }
            if (best != null) return best;
            // 2. 取已检测的线路（无论好坏）
            for (StreamLine sl : ch.lines) {
                if (sl.checked) return sl;
            }
            // 3. 取 currentLineIndex 对应的线路
            int idx = Math.min(ch.currentLineIndex, ch.lines.size() - 1);
            if (idx >= 0) return ch.lines.get(idx);
            // 4. 最后保底取第一条
            return ch.lines.get(0);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            LinearLayout container;
            TextView numView;
            TextView nameView;
            TextView latencyView;
            VH(LinearLayout c, TextView n, TextView na, TextView la) {
                super(c);
                container = c;
                numView = n;
                nameView = na;
                latencyView = la;
            }
        }
    }

    private final class GestureTraceView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private float downX;
        private float downY;
        private float lastY;
        private boolean downInMenu;
        private boolean moved;

        private final Runnable clearPathRunnable = new Runnable() {
            @Override
            public void run() {
                path.reset();
                invalidate();
            }
        };

        GestureTraceView(Context context) {
            super(context);
            paint.setColor(0xFF35D7FF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(dp(4));
            setWillNotDraw(false);
            setFocusable(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawPath(path, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    Log.d(TAG, "touchDOWN x=" + (int)x + " y=" + (int)y + " inMenu=" + isPointInsideMenu(x, y));
                    handler.removeCallbacks(clearPathRunnable);
                    downX = x;
                    downY = y;
                    lastY = y;
                    downInMenu = isPointInsideMenu(x, y);
                    moved = false;
                    path.reset();
                    path.moveTo(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    path.lineTo(x, y);
                    float totalDx = x - downX;
                    float totalDy = y - downY;
                    if (Math.abs(totalDx) > touchSlop || Math.abs(totalDy) > touchSlop) {
                        moved = true;
                    }
                    if (menuPanel.getVisibility() == View.VISIBLE && downInMenu) {
                        float stepDy = y - lastY;
                        if (Math.abs(stepDy) >= 1f) {
                            if (focusOnGroupSide && groupRecyclerView != null) {
                                groupRecyclerView.scrollBy(0, (int) -stepDy);
                            } else if (channelRecyclerView != null || channelListContainer != null) {
                                View sv = (Build.VERSION.SDK_INT < 20 && channelListContainer != null) ? channelListContainer : channelRecyclerView;
                                if (sv != null) sv.scrollBy(0, (int) -stepDy);
                            }
                        }
                    }
                    lastY = y;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    path.lineTo(x, y);
                    invalidate();
                    float dx = x - downX;
                    float dy = y - downY;
                    boolean isSwipe = moved && Math.max(Math.abs(dx), Math.abs(dy)) >= dp(48);
                    if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                        if (isSwipe) {
                            handleTouchSwipe(dx, dy, downInMenu);
                        } else {
                            handleTouchTap(x, y);
                        }
                    }
                    handler.postDelayed(clearPathRunnable, 450);
                    return true;
                default:
                    return true;
            }
        }
    }

    private void scheduleBootAlarm() {
        try {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 10001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null) {
                long trigger = SystemClock.elapsedRealtime() + 5000;
                am.setRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        trigger, 60000L, pi);
                Log.i("YSPTV", "scheduleBootAlarm: alarm set every 60s");
            }
        } catch (Throwable t) {
            Log.e("YSPTV", "scheduleBootAlarm failed", t);
        }
    }

    private void cancelBootAlarm() {
        try {
            Intent intent = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 10001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null) am.cancel(pi);
            pi.cancel();
            Log.i(TAG, "scheduleBootAlarm: cancelled");
        } catch (Throwable t) {
            Log.e(TAG, "cancelBootAlarm failed", t);
        }
    }

    private void ensureBootReceiverEnabled() {
        try {
            ComponentName cn = new ComponentName(this, BootReceiver.class);
            PackageManager pm = getPackageManager();
            int state = pm.getComponentEnabledSetting(cn);
            if (state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(cn,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP);
                Log.i("YSPTV", "ensureBootReceiverEnabled: re-enabled BootReceiver (was=" + state + ")");
            }
        } catch (Throwable t) {
            Log.e("YSPTV", "ensureBootReceiverEnabled failed", t);
        }
    }
}
package com.lwtdzh.yangshipinwrapper4tv;

import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkLibLoader;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import xyz.doikki.videoplayer.ijk.IjkPlayer;
import xyz.doikki.videoplayer.player.AbstractPlayer;

public class IjkPlayerHelper {

    public interface IjkPlayerCallback {
        void onPrepared();
        void onError(String msg);
        void onInfo(int what, int extra);
        void onCompletion();
        void onVideoSizeChanged(int width, int height);
    }

    private static boolean sLibLoaded = false;
    private static boolean sLibAvailable = false;

    private IjkMediaPlayer mNativePlayer;
    private SurfaceView mSurfaceView;
    private IjkPlayerCallback mCallback;
    private Surface mSurface;
    private boolean mPrepared = false;
    private boolean mSurfaceReady = false;
    private boolean mUseSurfaceView = false;
    // SurfaceHolder 回调只注册一次，换台复用播放器时不再重复挂载
    private SurfaceHolder.Callback mSurfaceCallback = null;
    private boolean mNativePlayerCreated = false;
    private boolean mHardwareDecodeEnabled = true;

    private TextureView mTextureView;
    private IjkPlayer mDoikkiPlayer;

    public static boolean isAvailable() {
        loadLibrariesOnce();
        return sLibAvailable;
    }

    private static synchronized void loadLibrariesOnce() {
        if (sLibLoaded) return;
        try {
            IjkMediaPlayer.loadLibrariesOnce(new IjkLibLoader() {
                @Override
                public void loadLibrary(String s) throws UnsatisfiedLinkError, SecurityException {
                    try {
                        System.loadLibrary(s);
                    } catch (Throwable th) {
                        th.printStackTrace();
                    }
                }
            });
            IjkMediaPlayer.native_setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);
            sLibAvailable = true;
        } catch (Throwable th) {
            th.printStackTrace();
            sLibAvailable = false;
        }
        sLibLoaded = true;
    }

    public IjkPlayerHelper(SurfaceView surfaceView, IjkPlayerCallback callback) {
        this.mSurfaceView = surfaceView;
        this.mCallback = callback;
        this.mUseSurfaceView = true;
        loadLibrariesOnce();
        initNativePlayer();
    }

    public IjkPlayerHelper(TextureView textureView, IjkPlayerCallback callback) {
        this.mTextureView = textureView;
        this.mCallback = callback;
        this.mUseSurfaceView = false;
        loadLibrariesOnce();
        mDoikkiPlayer = new IjkPlayer(textureView.getContext());
        mDoikkiPlayer.initPlayer();
        setupDoikkiListeners();
        applyLiveOptimizations();
        setupTextureViewListener();
    }

    private void initNativePlayer() {
        try {
            mNativePlayer = new IjkMediaPlayer();
            mNativePlayerCreated = true;
            applyLiveOptimizations();
            mNativePlayer.setOnPreparedListener(new IMediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(IMediaPlayer mp) {
                    mPrepared = true;
                    if (mCallback != null) mCallback.onPrepared();
                }
            });
            mNativePlayer.setOnErrorListener(new IMediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(IMediaPlayer mp, int what, int extra) {
                    if (mCallback != null) mCallback.onError("ijk error what=" + what + " extra=" + extra);
                    return true;
                }
            });
            mNativePlayer.setOnInfoListener(new IMediaPlayer.OnInfoListener() {
                @Override
                public boolean onInfo(IMediaPlayer mp, int what, int extra) {
                    if (mCallback != null) mCallback.onInfo(what, extra);
                    return true;
                }
            });
            mNativePlayer.setOnCompletionListener(new IMediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(IMediaPlayer mp) {
                    if (mCallback != null) mCallback.onCompletion();
                }
            });
            mNativePlayer.setOnVideoSizeChangedListener(new IMediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(IMediaPlayer mp, int width, int height,
                        int sarNum, int sarDen) {
                    if (mCallback != null) mCallback.onVideoSizeChanged(width, height);
                }
            });
            attachSurfaceCallbackIfNeeded();
            bindSurfaceToPlayer();
        } catch (Throwable th) {
            th.printStackTrace();
        }
    }

    /**
     * SurfaceHolder 回调只注册一次。重复 addCallback 会让每个匿名内部类实例
     * 隐式持有 IjkPlayerHelper -> SurfaceView -> Activity，造成换台累积泄漏。
     */
    private void attachSurfaceCallbackIfNeeded() {
        if (mSurfaceView == null || mSurfaceCallback != null) return;
        mSurfaceCallback = new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                mSurface = holder.getSurface();
                mSurfaceReady = true;
                if (mNativePlayer != null) {
                    try {
                        mNativePlayer.setSurface(mSurface);
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                if (mNativePlayer != null) {
                    try {
                        mNativePlayer.setSurface(holder.getSurface());
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                mSurfaceReady = false;
                // Surface 由 SurfaceView 持有并管理生命周期，此处只解除引用，
                // 避免 release() 与框架回收重复释放导致 IllegalStateException。
                mSurface = null;
            }
        };
        mSurfaceView.getHolder().addCallback(mSurfaceCallback);
    }

    private void detachSurfaceCallback() {
        if (mSurfaceView != null && mSurfaceCallback != null) {
            try {
                mSurfaceView.getHolder().removeCallback(mSurfaceCallback);
            } catch (Throwable ignored) {}
        }
        mSurfaceCallback = null;
    }

    /** 把当前 Surface 绑定到播放器实例；SurfaceView 已就绪时需重新绑定。 */
    private void bindSurfaceToPlayer() {
        if (mNativePlayer == null || mSurfaceView == null) return;
        try {
            Surface s = mSurface != null ? mSurface : mSurfaceView.getHolder().getSurface();
            if (s != null && s.isValid()) {
                mSurface = s;
                mSurfaceReady = true;
                mNativePlayer.setSurface(s);
            }
        } catch (Throwable ignored) {}
    }

    private void setupDoikkiListeners() {
        if (mDoikkiPlayer == null) return;
        mDoikkiPlayer.setPlayerEventListener(new AbstractPlayer.PlayerEventListener() {
            @Override
            public void onPrepared() {
                mPrepared = true;
                if (mCallback != null) mCallback.onPrepared();
            }

            @Override
            public void onInfo(int what, int extra) {
                if (mCallback != null) mCallback.onInfo(what, extra);
            }

            @Override
            public void onError() {
                if (mCallback != null) mCallback.onError("IjkPlayer error");
            }

            @Override
            public void onCompletion() {
                if (mCallback != null) mCallback.onCompletion();
            }

            @Override
            public void onVideoSizeChanged(int width, int height) {
                if (mCallback != null) mCallback.onVideoSizeChanged(width, height);
            }
        });
    }

    private void setupTextureViewListener() {
        if (mTextureView == null) return;
        mTextureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
                mSurface = new Surface(surfaceTexture);
                mSurfaceReady = true;
                if (mDoikkiPlayer != null) {
                    mDoikkiPlayer.setSurface(mSurface);
                }
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
                if (mDoikkiPlayer != null && mSurface != null) {
                    mDoikkiPlayer.setSurface(mSurface);
                }
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                mSurfaceReady = false;
                if (mSurface != null) {
                    mSurface.release();
                    mSurface = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {}
        });
        SurfaceTexture existing = mTextureView.getSurfaceTexture();
        if (existing != null) {
            mSurface = new Surface(existing);
            mSurfaceReady = true;
            if (mDoikkiPlayer != null) {
                mDoikkiPlayer.setSurface(mSurface);
            }
        }
    }

    public void setHardwareDecodeEnabled(boolean enabled) {
        mHardwareDecodeEnabled = enabled;
    }

    public void playUrl(String url) {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", "Mozilla/5.0");
        mPrepared = false;
        if (mUseSurfaceView) {
            if (mNativePlayer == null || !mNativePlayerCreated) {
                // 首次播放或实例已释放：创建新实例
                initNativePlayer();
            } else {
                // 换台：复用现有实例，只重置数据源，避免重建整个 FFmpeg 上下文
                try {
                    mNativePlayer.stop();
                    mNativePlayer.reset();
                    android.util.Log.i("YSPTV", "ijk_reuse_instance url=" + url);
                } catch (Throwable t) {
                    // reset 失败（如 native 状态异常）时回退到重建
                    android.util.Log.w("YSPTV", "ijk_reset_failed_recreate: " + t.getMessage());
                    try { mNativePlayer.release(); } catch (Throwable ignored) {}
                    mNativePlayer = null;
                    mNativePlayerCreated = false;
                    initNativePlayer();
                }
            }
            if (mNativePlayer == null) {
                if (mCallback != null) mCallback.onError("ijk player init failed");
                return;
            }
            applyLiveOptimizations();
            try {
                bindSurfaceToPlayer();
                mNativePlayer.setDataSource(url, headers);
                mNativePlayer.prepareAsync();
            } catch (Throwable th) {
                th.printStackTrace();
                if (mCallback != null) mCallback.onError("ijk prepare error: " + th.getMessage());
            }
        } else if (mDoikkiPlayer != null) {
            try {
                mDoikkiPlayer.reset();
                applyLiveOptimizations();
                if (mSurface != null && mSurfaceReady) {
                    mDoikkiPlayer.setSurface(mSurface);
                }
                mDoikkiPlayer.setDataSource(url, headers);
                mDoikkiPlayer.prepareAsync();
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
    }

    private IjkMediaPlayer getNativeIjkPlayer() {
        if (mUseSurfaceView) return mNativePlayer;
        if (mDoikkiPlayer == null) return null;
        if (mNativePlayer != null) return mNativePlayer;
        try {
            Field f = IjkPlayer.class.getDeclaredField("mMediaPlayer");
            f.setAccessible(true);
            Object obj = f.get(mDoikkiPlayer);
            if (obj instanceof IjkMediaPlayer) {
                mNativePlayer = (IjkMediaPlayer) obj;
            }
        } catch (Throwable th) {
            th.printStackTrace();
        }
        return mNativePlayer;
    }

    private void applyLiveOptimizations() {
        IjkMediaPlayer mp = getNativeIjkPlayer();
        if (mp == null) return;
        try {
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "enable-accurate-seek", 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max_cached_duration", 3000);
            // 至少积累两帧再显示，配合真实首帧回调，避免 READY 时过早暴露未稳定画面。
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", 2);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", mHardwareDecodeEnabled ? 1 : 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-rotate", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-handle-resolution-change", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "opensles", 0);
            // 原配置跳过全部环路滤波并丢非参考帧，容易造成换台后的首屏模糊/块效应。
            // 硬解不做软件滤镜裁剪；纯软解仅跳过非参考帧滤波，且不再主动丢帧。
            int skipLoopFilter = mHardwareDecodeEnabled ? 0 : 8;
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "skip_loop_filter", skipLoopFilter);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "skip_frame", 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "sync", "audio");
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max-fps", 30);

            int cpuCount = Runtime.getRuntime().availableProcessors();
            // 单核设备收敛到 1，避免解码线程与主线程/探测线程争抢同一核心。
            int codecThreads = Math.max(1, Math.min(4, cpuCount));
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "threads", String.valueOf(codecThreads));
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_frame", 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_loop_filter", skipLoopFilter);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_CODEC, "low-power", 1);

            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "flush_packets", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "safe", 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "infbuf", 0);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "max-buffer-size", 4 * 1024 * 1024);
            // 32KB/200ms 探测窗口过小，部分 HLS 会以不完整流参数起播；适度提高但保留切台速度。
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "probesize", 128 * 1000);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "analyzeduration", 500 * 1000);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect_streamed", 1);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "timeout", 10 * 1000 * 1000);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp");
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_timeout", 60 * 1000 * 1000L);
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_clear", 0);
            // 保留有限的包缓冲以吸收网络抖动，不再使用 nobuffer/avioflags=direct。
            mp.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "packet-buffering", 1);
        } catch (Throwable th) {
            th.printStackTrace();
        }
    }

    public void stop() {
        if (mUseSurfaceView && mNativePlayer != null) {
            try { mNativePlayer.stop(); } catch (Throwable ignored) {}
        } else if (mDoikkiPlayer != null) {
            mDoikkiPlayer.stop();
        }
    }

    public void release() {
        if (mUseSurfaceView && mNativePlayer != null) {
            try { mNativePlayer.release(); } catch (Throwable ignored) {}
            mNativePlayer = null;
            mNativePlayerCreated = false;
        } else if (mDoikkiPlayer != null) {
            mDoikkiPlayer.release();
            mDoikkiPlayer = null;
        }
        detachSurfaceCallback();
        // SurfaceView 持有的 Surface 由框架回收；仅 TextureView 路径创建的 Surface 需手动释放
        if (mTextureView != null && mSurface != null) {
            try { mSurface.release(); } catch (Throwable ignored) {}
        }
        mSurface = null;
        mSurfaceReady = false;
    }

    public boolean isPlaying() {
        if (mUseSurfaceView && mNativePlayer != null) {
            try { return mNativePlayer.isPlaying(); } catch (Throwable ignored) { return false; }
        }
        return mDoikkiPlayer != null && mDoikkiPlayer.isPlaying();
    }

    public void pause() {
        if (mUseSurfaceView && mNativePlayer != null) {
            try { mNativePlayer.pause(); } catch (Throwable ignored) {}
        } else if (mDoikkiPlayer != null) {
            try { mDoikkiPlayer.pause(); } catch (Throwable ignored) {}
        }
    }

    public void start() {
        if (mUseSurfaceView && mNativePlayer != null) {
            try { mNativePlayer.start(); } catch (Throwable ignored) {}
        } else if (mDoikkiPlayer != null) {
            try { mDoikkiPlayer.start(); } catch (Throwable ignored) {}
        }
    }
}
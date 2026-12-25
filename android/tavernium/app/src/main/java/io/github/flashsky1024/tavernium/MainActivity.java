/*
 * Copyright (C) 2026 flashsky1024
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package io.github.flashsky1024.tavernium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.ConsoleMessage;
import android.webkit.DownloadListener;
import android.webkit.HttpAuthHandler;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String TAG = "TavernKeep";

    /**
     * JS 错误捕获：页面里未处理的异常、Promise rejection 以及**资源加载失败**转发到
     * console.error，由 onConsoleMessage 收进日志——SillyTavern 前端报错时不用连电脑看控制台。
     * capture=true 会同时收到 &lt;script&gt;/&lt;link&gt;/&lt;img&gt; 的加载失败事件，这类事件没有
     * message，必须从 e.target 取 src/href 才能知道是哪个资源挂了。
     * 每秒最多 5 条，避免错误风暴刷爆日志。
     */
    private static final String JS_ERROR_HOOK = "(function(){try{if(window.__tkErrHooked)return;window.__tkErrHooked=1;var n=0,t=0;function r(m){var now=Date.now();if(now-t>1000){n=0;t=now;}if(++n>5)return;console.error('[tk-js] '+m);}function dg(el){try{var s=el.tagName||'?';if(el.id)s+='#'+el.id;var c=el.className;if(typeof c==='string'&&c.trim())s+='.'+c.trim().split(' ').slice(0,3).join('.');var p=el.parentElement;if(!p)return s+'{detached}';var ps=p.tagName;if(p.id)ps+='#'+p.id;var pc=p.className;if(typeof pc==='string'&&pc.trim())ps+='.'+pc.trim().split(' ').slice(0,2).join('.');return s+' in '+ps}catch(e){return '?'}}window.addEventListener('error',function(e){var x=e.target;if(x&&(x.src||x.href)){try{if(x.tagName==='IMG'){if(x.naturalWidth===1){return;}if(x.hasAttribute&&x.hasAttribute('src')){var _s=x.getAttribute('src');if(_s!==null&&String(_s).trim()===''){return;}}}}catch(_e0){}var u=String(x.src||x.href);if(u.length>110)u=u.slice(0,107)+'...';var h=String(x.outerHTML||'');if(h.length>130)h=h.slice(0,130)+'...';r('resource failed: '+(x.tagName||'?')+' '+u+' | el='+dg(x)+' | connected='+(x.isConnected===false?'no':'yes')+' | html='+h);return;}r((e.message||'error')+' @ '+(e.filename||'?')+':'+(e.lineno||0));},true);window.addEventListener('unhandledrejection',function(e){var y=e.reason;r('unhandled rejection: '+(y&&y.message?y.message:String(y)));});}catch(e){}})();";

    private static final long HEARTBEAT_INTERVAL_MS = 30_000L;
    private static final long NET_WAKELOCK_MS = 300_000L;
    private static final long NET_WAKELOCK_RENEW_MS = 60_000L;

    private static final String EMPTY = "";
    private static final String DEFAULT_SERVER_URL = "";
    private static final String SERVER_URL_HELP =
            "公网服务器请优先使用 HTTPS。其他明文地址可在「网络与账号」中单独允许。";
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int REPLY_PERMISSION_REQUEST = 1002;
    private static final String PREFS_NAME = "tavernkeep_prefs";
    private static final String PREF_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String PREF_PASS = "basic_auth_pass";
    private static final String PREF_PAUSE_IN_BACKGROUND = "pause_in_background";
    private static final String PREF_SERVER_URL = "server_url";
    private static final String PREF_USER = "basic_auth_user";
    private static final String PREF_PERF_MONITOR = "perf_monitor";
    private static final String PREF_VERBOSE_LOG = "verbose_log";
    private static final String PREF_FRAME_RATE = "frame_rate_limit";
    private static final String PREF_REPLY_NOTIFICATIONS = "reply_notifications";
    /** jsDelivr 加速：开启后用第三方镜像替换 cdn.jsdelivr.net（仅静态资源）。 */
    private static final String PREF_JSD_ACCEL = "jsd_accel";
    private static final String JSD_MIRROR_BASE = "https://jsd.onmicrosoft.cn";
    private static final String JSD_PROBE_PATH = "/npm/jquery@3.7.1/package.json";

    /** 新版三态：0 关闭 / 1 普通挂机 / 2 防烧屏挂机。 */
    private static final String PREF_IDLE_MODE = "idle_mode_v2";
    /** 是否已提示过"普通挂机不防烧屏"（只提示一次，避免每次切换都弹）。 */
    private static final String PREF_NORMAL_IDLE_WARNED = "idle_normal_warned";
    /** 电池优化白名单只在首次自动引导一次，之后从「调试与诊断」手动进入。 */
    private static final String PREF_BATTERY_PROMPTED = "battery_opt_prompted";
    /** blob 下载的 base64 上限：64MB 文本约 48MB 文件，再大基本是异常调用，宁可拒绝也别 OOM。 */
    private static final int MAX_BLOB_BASE64_CHARS = 64 * 1024 * 1024;
    private static final int IDLE_OFF = 0;
    private static final int IDLE_NORMAL = 1;
    private static final int IDLE_BURNIN = 2;

    /**
     * 挂机模式锁定的帧率上限。取 1fps：页面几乎是静止的（一秒钟只重绘一次），
     * 聊天生成仍由 JS 定时器与网络驱动，不依赖帧率。若用户原本设得更低则沿用更低值。
     */
    private static final int IDLE_FPS = 1;

    /** 帧率上限候选值：0 表示系统默认（不节流），其余从省电到流畅排列。 */
    private static final int[] FRAME_RATE_OPTIONS = {0, 20, 30, 45, 60, 90, 120};
    private static final String[] FRAME_RATE_LABELS = {
            "系统默认（不限制）", "20 fps（挂机最省电）", "30 fps（省电）", "45 fps（平衡）",
            "60 fps（流畅）", "90 fps（高刷屏）", "120 fps（高刷屏）"};
    /** 自定义帧率的合法区间。 */
    private static final int FRAME_RATE_MIN = 5;
    private static final int FRAME_RATE_MAX = 240;

    /**
     * 帧率上限的 JS 侧实现：包装 requestAnimationFrame，按 window.__tkMinFrameInterval
     * （毫秒）限制最小帧间隔。前台值为 0 时仍使用原生绘制回调。
     * 开启保活且页面不可见时，以一个按需的 1Hz 定时器交付待执行回调，
     * 避免初始化/生成等待已暂停的原生 rAF；没有待办时不运行定时器。
     * 之所以在页面里做节流而不是只调系统刷新率：系统级 API 只是"首选刷新率"提示，
     * 真正吃掉 CPU 的是每帧的 JS 回调 + 布局 + 绘制，必须在源头减少帧数。
     * 用单引号书写，避免 Java 字符串转义（该常量会被验证脚本原样提取给 node 测试）。
     */
    private static final String FRAME_RATE_HOOK_JS = "(function(){try{if(window.__tkRafHooked)return;window.__tkRafHooked=1;var O=window.requestAnimationFrame;var C=window.cancelAnimationFrame;var T={};var N=1073741824;var L=0;var B=false;var S=0;function now(){return (window.performance&&window.performance.now)?window.performance.now():Date.now();}function clear(r){if(r.r!==null&&C)C.call(window,r.r);if(r.t!==null)clearTimeout(r.t);r.r=r.t=null;}function deliver(id,t){var r=T[id];if(!r)return;delete T[id];L=t;r.cb.call(window,t);}function arm(){if(S||!Object.keys(T).length)return;var iv=Math.max(1000,window.__tkMinFrameInterval||0);S=setTimeout(function(){S=0;var ids=Object.keys(T);var t=now();L=t;for(var i=0;i<ids.length;i++){try{deliver(ids[i],t);}catch(e){setTimeout((function(error){return function(){throw error;};})(e),0);}}arm();},Math.max(0,iv-(now()-L)));}function schedule(id){var r=T[id];if(!r)return;if(B){arm();return;}var iv=window.__tkMinFrameInterval||0;if(iv>0){r.t=setTimeout(function(){deliver(id,now());},Math.max(0,iv-(now()-L)));}else{r.r=O.call(window,function(t){deliver(id,t);});}}window.requestAnimationFrame=function(cb){if(typeof cb!=='function')throw new TypeError('Frame callback must be a function');var id=N++;T[id]={cb:cb,r:null,t:null};schedule(id);return id;};window.cancelAnimationFrame=function(id){var r=T[id];if(!r){if(C)C.call(window,id);return;}clear(r);delete T[id];if(S&&!Object.keys(T).length){clearTimeout(S);S=0;}};window.__tkSetBackgroundFrames=function(enabled){enabled=!!enabled;if(B===enabled)return;B=enabled;if(S){clearTimeout(S);S=0;}var ids=Object.keys(T);for(var i=0;i<ids.length;i++)clear(T[ids[i]]);for(var j=0;j<ids.length;j++)schedule(ids[j]);};}catch(e){}})();";

    /** 页面完成后安装 rAF hook；后续帧率设置复用同一变量。 */
    /** rAF hook 是否确实装进了当前页面（供报告展示，防止"设了没生效"却无感知）。 */
    private volatile boolean rafHookInstalled = false;
    /**
     * 当前站点是否使用 SillyTavern 自己的账号系统（页面出现登录表单）。
     * 仅用于菜单文案，不参与任何认证决策——用户不该被迫先判断自己是哪种登录。
     */
    private volatile boolean loginModeNative = false;
    /** 首次检测完成后置位，避免页面每次刷新都刷新日志。 */
    private boolean loginModeProbed = false;


    /** JS 性能探针：rAF 计数出 FPS + PerformanceObserver 统计 long task。随注入脚本播种。 */
    private static final String PERF_PROBE_SEED = "(function(){try{if(window.__tkPerfSeeded)return;window.__tkPerfSeeded=1;window.__tkFps=0;window.__tkLongTasks=0;window.__tkLtMax=0;try{new PerformanceObserver(function(es){var a=es.getEntries();window.__tkLongTasks+=a.length;for(var i=0;i<a.length;i++){if(a[i].duration>(window.__tkLtMax||0)){window.__tkLtMax=a[i].duration;}}}).observe({entryTypes:['longtask']});}catch(e2){}function burst(){var f=0,t0=window.performance.now();(function loop(){f++;var el=window.performance.now()-t0;if(el<500){window.requestAnimationFrame(loop);}else{window.__tkFps=Math.round(f*1000/el);}})();}burst();window.setInterval(burst,3000);}catch(e){}})();";

    /**
     * 采集一次：帧计数、DOM 节点数、long task 累计、窗口内最长 long task、JS 堆、窗口毫秒数。
     * ltMax 用于定位"卡顿发生在哪一刻"——Java 侧超过 100ms 会单独写一条 W 日志。
     */
    private static final String PERF_PROBE_JS = "(function(){try{var f=window.__tkFps||0;var d=document.getElementsByTagName('*').length;var l=window.__tkLongTasks||0;var m=window.__tkLtMax||0;var h=(window.performance&&performance.memory)?performance.memory.usedJSHeapSize:0;window.__tkLtMax=0;return {fps:f,dom:d,lt:l,ltMax:Math.round(m),heap:h,ms:1000};}catch(e){return null}})()";

    private CacheManager cacheManager;
    private IdleController idleController;
    private final BridgeSession bridgeSession = new BridgeSession();
    private ReplyNotifier replyNotifier;
    private final PasskeyHint passkeyHint = new PasskeyHint();
    private String keepAliveScript = EMPTY;
    private String downloadScript = EMPTY;
    private String saveFileScript = EMPTY;
    private String replyScript = EMPTY;
    private String hostLoaderScript = EMPTY;
    private String hostThemeBarsScript = EMPTY;
    private String hostThemeLinkageScript = EMPTY;
    private String committedDocumentToken = EMPTY;
    private String wineThemeTint = EMPTY;
    private String wineThemeText = EMPTY;
    private static final String LOADING_GIF_PATH = "/__qianjisan__/loading-animation.gif";
    private PowerManager.WakeLock netWakeLock;
    private ValueCallback<Uri[]> filePathCallback;
    private Handler handler;
    private SharedPreferences prefs;
    private WebView webView;
    private FrameLayout contentRoot;
    private FrameLayout homeContainer;
    /** 酒馆页面回首页时保留实例，显式关闭页面才销毁。 */
    private FrameLayout browserContainer;
    private boolean browserVisible;
    private HomeController homeController;
    private LocalAppearance appearance;
    private boolean keepAliveStarted;
    private String imageTarget = "";
    private static final int IMAGE_PICK_REQUEST = 1003;
    private static final int LOG_EXPORT_REQUEST = 1004;
    private static final int UPDATE_INSTALL_REQUEST = 1005;
    private boolean updateChecking;
    private boolean updateSurfaceActive;
    private boolean updateUiDestroyed;
    private boolean startupUpdateChecked;
    private boolean startupUpdateNoticePending;
    private java.util.List<java.util.function.BiConsumer<String,String>> updateCheckWaiters;

    private UpdateManager.Release offeredUpdate;
    private java.util.concurrent.atomic.AtomicBoolean updateDownloadCancel;
    private boolean updatePermissionOpening;
    private UpdateManager.Release pendingUpdate;
    private File pendingUpdateApk;

    /** 以下字段在 UI 线程写、在 WebView 网络线程读，用 volatile 保证可见性。 */
    private volatile String userAgent = EMPTY;
    private volatile String authUser = EMPTY;
    private volatile String authPass = EMPTY;
    private volatile String serverUrl = EMPTY;

    private static final long AUTH_RETRY_WINDOW_MS = 3000L;
    private static final int AUTH_RETRY_LIMIT = 12;
    private int authRetryCount;
    private long authRetryWindowStart;
    private boolean authDialogShowing = false;
    private NetworkSettings networkSettings;
    private boolean safeMode;
    private static final String PREF_LAST_SEEN_VERSION = "last_seen_version_code";
    private static final int TEXT_LOG_EXPORT_REQUEST = 9217;
    private ExternalWebPage externalPage;
    private LinearLayout loadFailure;
    private int wineCutoutMode;
    private boolean wineEdgeToEdge;
    private boolean wineStatusHidden;
    private boolean wineNavigationHidden;
    private boolean webViewPaused = false;
    private boolean webViewTimersPaused;
    private boolean activityStopped;
    private boolean checkDeliveryOnReturn;
    private long lastHeartbeatAt, pendingHeartbeatAt, lastHeartbeatLog;
    /** 当前是否处于 resumed 状态：决定渲染进程死亡时当场重建还是等回前台。 */
    private boolean activityResumed = false;
    /** 后台期间渲染进程被回收/崩溃，回到前台后需要重建 WebView。 */
    private boolean pendingWebViewRecovery = false;
    private long netWakeLockExpiry = 0L;
    /** 页面加载计时（onPageStarted -> onPageFinished）。 */
    private long pageStartMs = 0L;
    private String pageUrl = EMPTY;
    /** 主文档最近一次地址（导航开始与结束各更新一次），供 JS 接口做来源校验。 */
    private volatile String lastMainUrl = EMPTY;
    /** 本进程内累计的页面加载/完成次数。两者持续增长 = 页面在反复重载（不是进程重启）。 */
    private int pageStarts = 0;
    private int pageFinishes = 0;

    /** 重载风暴检测：60 秒窗口内的加载次数。 */
    private long reloadWindowStart = 0L;
    private int reloadsInWindow = 0;
    /** 冷启动只报一次，避免每次重载都打一条单调上涨的假"冷启动"。 */
    private boolean firstFinishLogged = false;
    /** 进程启动时刻（elapsedRealtime），用于算"点击图标到页面可见"的真实冷启动耗时。 */
    private long processStartMs = 0L;

    /** jsDelivr 加速探测结果（毫秒，-1 表示失败），供菜单显示。 */
    private volatile long jsdOfficialMs = -1;
    private volatile long jsdMirrorMs = -1;
    /** 当前生效线路：关 / 探测中 / 官方 / 镜像。 */
    private volatile String jsdActiveLine = "关";

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private final Runnable heartbeatRunnable = new Runnable() {
        @Override
        public void run() {
            long t0 = System.nanoTime();
            long now = SystemClock.elapsedRealtime();
            if (lastHeartbeatAt != 0 && now - lastHeartbeatAt > HEARTBEAT_INTERVAL_MS * 2) {
                PerfLog.w("KeepAlive", "native heartbeat gapMs=" + (now - lastHeartbeatAt));
            }
            lastHeartbeatAt = now;
            checkPageHeartbeat("tick");
            PerfMonitor.mark("heartbeat", System.nanoTime() - t0);
            if (MainActivity.this.handler != null && MainActivity.this.webView != null
                    && !safeMode && !prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)) {
                MainActivity.this.handler.postDelayed(this, HEARTBEAT_INTERVAL_MS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        this.prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        this.networkSettings = new NetworkSettings(this.prefs);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        reloadPrefs();
        PerfLog.init(this);
        int failures = CrashReporter.streak(this);
        if (failures >= CrashReporter.SAFE_MODE_THRESHOLD) showStartupRecovery(failures);
        else initializeUi();
    }

    private String readScript(String asset) {
        try (InputStream in = getAssets().open(asset)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            PerfLog.w(TAG, "script unavailable: " + asset);
            return EMPTY;
        }
    }

    private void initializeUi() {
        CrashReporter.markBoot(this);
        if (handler == null) handler = new Handler();
        handler.postDelayed(() -> CrashReporter.markBootCompleted(getApplicationContext()), CrashReporter.BOOT_WINDOW_MS);
        PerfLog.setVerbose(this.prefs.getBoolean(PREF_VERBOSE_LOG, false));
        this.replyNotifier = new ReplyNotifier(this);
        this.keepAliveScript = readScript("bainiao/host-keepalive.js");
        this.saveFileScript = readScript("bainiao/host-save-file.js");
        this.downloadScript = readScript("bainiao/host-download.js");
        this.replyScript = readScript("reply-notifications.js");
        this.hostLoaderScript = readScript("bainiao/host-loader.js");
        this.hostThemeBarsScript = readScript("bainiao/host-theme-bars.js");
        this.hostThemeLinkageScript = readScript("bainiao/host-theme-linkage.js");
        try {
            // 进程 fork 时刻：与 onPageFinished 相减得到真实冷启动耗时
            this.processStartMs = Process.getStartElapsedRealtime();
        } catch (Throwable ignored) {
        }
        PerfLog.i(TAG, "onCreate sdk=" + Build.VERSION.SDK_INT + " device=" + Build.MANUFACTURER + "/" + Build.MODEL
                + " server=" + TextKit.shortUrl(this.serverUrl));
        this.cacheManager = new CacheManager(this);
        this.cacheManager.setCredentialOrigin(networkSettings.allows(this.serverUrl) ? this.serverUrl : "");
        applySystemBars();
        applyKeepScreenOn(false);
        ensureIdleController();
        this.appearance = new LocalAppearance(this, this.prefs);
        this.appearance.updateExistingShortcutIntent();
        this.homeController = new HomeController(this, this.prefs, new HomeController.Host() {
            public void clearHttpAuthentication() { MainActivity.this.clearHttpAuthentication(); }
            public void connectionChanged() { reloadPrefs(); if (MainActivity.this.webView != null) { MainActivity.this.closeBrowser(); MainActivity.this.showHome(); } }
            public void enterBrowser() { MainActivity.this.enterBrowser(); }
            public void networkPolicyChanged() {
                reloadPrefs();
                if (MainActivity.this.webView != null && !networkSettings.allows(serverUrl)) {
                    MainActivity.this.closeBrowser();
                    MainActivity.this.showHome();
                }
            }
            public void closeBrowser() { MainActivity.this.closeBrowser(); MainActivity.this.showHome(); }
            public boolean browserOpen() { return MainActivity.this.webView != null; }
            public boolean browserCanGoBack() { return MainActivity.this.browserCanGoBack(); }
            public void browserGoBack() {
                if (!MainActivity.this.browserCanGoBack()) return;
                MainActivity.this.enterBrowser();
                MainActivity.this.webView.goBack();
            }
            public void settingsChanged(String key) { applyLocalSetting(key); }
            public void readThemes(java.util.function.BiConsumer<org.json.JSONObject,String> completed) { MainActivity.this.readThemes(completed); }
            public void clearConnection(boolean delete, Runnable completed) { MainActivity.this.clearConnection(delete, completed); }
            public void clearLegacyCache() { if (cacheManager != null) cacheManager.clearCache(); }
            public void openSystemPermission(String target) { MainActivity.this.openSystemPermission(target); }
            public void exportLog() { exportPerfLog(); }
            public void pickImage(String target) { chooseLocalImage(target); }
            public void checkUpdates(java.util.function.BiConsumer<String,String> completed) { MainActivity.this.checkUpdates(completed); }
            public void appUpdateAction(String operation) { MainActivity.this.appUpdateAction(operation); }
            public boolean appResumed() { return activityResumed&&!updateUiDestroyed&&!isFinishing()&&!isDestroyed(); }
            public void updateSurfaceChanged(boolean showing) { updateSurfaceActive=showing;applySystemBars();showFloatingOverlay(); }
        }, this.appearance);
        if (this.serverUrl.isEmpty() || safeMode) showHome();
        else enterBrowser();
        if (!safeMode) {
            handleReplyIntent(getIntent());
            startStartupUpdateCheck();
            maybeShowWhatsNew();
        }
    }

    private void showStartupRecovery(int failures) {
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setGravity(android.view.Gravity.CENTER);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        actions.setPadding(padding, padding, padding, padding);
        TextView heading = new TextView(this);
        heading.setText("千机伞启动恢复");
        heading.setTextSize(22);
        actions.addView(heading);
        TextView detail = new TextView(this);
        detail.setText("连续 " + failures + " 次启动失败。可先导出诊断，或进入首页检查连接。\n\n" + CrashReporter.logHint(this));
        detail.setPadding(0, padding / 2, 0, padding / 2);
        actions.addView(detail);
        android.widget.Button continueSafe = new android.widget.Button(this);
        continueSafe.setText("进入安全模式");
        continueSafe.setOnClickListener(button -> {
            safeMode = true;
            initializeUi();
        });
        actions.addView(continueSafe);
        android.widget.Button export = new android.widget.Button(this);
        export.setText("导出诊断 ZIP");
        export.setOnClickListener(button -> exportPerfLog());
        actions.addView(export);
        if (failures >= CrashReporter.RECOVERY_THRESHOLD) {
            android.widget.Button repair = new android.widget.Button(this);
            repair.setText("清理本机网页数据");
            repair.setOnClickListener(button -> new AlertDialog.Builder(this).setTitle("清理本机网页数据？")
                    .setMessage("会删除此 App 的网页登录状态、本机网页存储和缓存。酒馆地址、入口账号、App 设置和服务器数据会保留。")
                    .setNegativeButton("取消", null).setPositiveButton("清理并进入安全模式", (dialog, which) -> {
                        repair.setEnabled(false);
                        new Thread(() -> {
                            try {
                                CrashReporter.clearWebData(this);
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed() || this.homeController != null) return;
                                    safeMode = true;
                                    initializeUi();
                                });
                            } catch (IOException error) {
                                runOnUiThread(() -> {
                                    repair.setEnabled(true);
                                    continueSafe.setEnabled(true);
                                    Toast.makeText(this, "清理未完成，可以导出诊断或进入安全模式。", Toast.LENGTH_LONG).show();
                                });
                            }
                        }, "qianjisan-recovery").start();
                        continueSafe.setEnabled(false);
                    }).show());
            actions.addView(repair);
        }
        setContentView(actions);
    }

    private void maybeShowWhatsNew() {
        int previous = prefs.getInt(PREF_LAST_SEEN_VERSION, 0);
        if (previous >= BuildConfig.VERSION_CODE) return;
        if (previous == 0 && serverUrl.isEmpty()) {
            prefs.edit().putInt(PREF_LAST_SEEN_VERSION, BuildConfig.VERSION_CODE).apply();
            return;
        }
        handler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            new AlertDialog.Builder(this).setTitle("千机伞 " + BuildConfig.VERSION_NAME + " 更新说明")
                    .setMessage("调整了后台生成时的保活。返回酒馆时会检查 Luker 的回复连接。诊断日志新增了后台运行和连接状态。")
                    .setPositiveButton("知道了", null).show();
            prefs.edit().putInt(PREF_LAST_SEEN_VERSION, BuildConfig.VERSION_CODE).apply();
        }, 700L);
    }

    private void ensureIdleController() {
        if (this.idleController != null) return;
        this.idleController = new IdleController(this, this.handler, new IdleController.Listener() {
            @Override public void onApplied(int mode) {
                applyFrameRateLimit(effectiveFrameRate());
                applyBackgroundExecutionPolicy();
                applySystemBars();
            }
            @Override public void onUnlocked() {
                setIdleMode(IDLE_OFF);
                Toast.makeText(MainActivity.this, "已解除挂机模式", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void applySystemBars() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int localColor = SystemBars.localColor(dark);
        boolean wine = this.webView != null && this.browserVisible && !this.updateSurfaceActive;
        boolean full = wine && (isBurnInIdle() || this.customView != null);
        boolean hideStatus = wine && (full || !this.prefs.getBoolean("show_status_bar", true));
        int statusColor = wine ? SystemBars.themeColor(this.wineThemeTint, this.wineThemeText, localColor) : localColor;
        int cutout = wine ? prefs.getInt("cutout_mode", 0) : 2;
        wineCutoutMode = cutout;
        wineEdgeToEdge = wine && Build.VERSION.SDK_INT >= 28 && cutout != 2;
        wineStatusHidden = hideStatus;
        wineNavigationHidden = full;
        try {
            SystemBars.applyCutout(getWindow(), cutout);
            SystemBars.apply(getWindow(), hideStatus, full, statusColor, localColor, wineEdgeToEdge);
        } catch (RuntimeException error) {
            wineEdgeToEdge = false;
            PerfLog.w(TAG, "window appearance unavailable");
        }
        if (contentRoot != null) {
            contentRoot.setBackgroundColor(full ? Color.BLACK : statusColor);
            if (!wineEdgeToEdge) contentRoot.setPadding(0, 0, 0, 0);
            contentRoot.requestApplyInsets();
        }
        if (this.homeController != null) this.homeController.systemBarsChanged();
    }

    private void showHome() {
        closeExternalPage();
        this.browserVisible = false;
        applySystemBars();
        if (this.appearance != null) this.appearance.hideOverlay();
        applyKeepScreenOn(false);
        resetWindowRefreshRate();
        WebView home = this.homeController.create();
        if (this.homeContainer == null) this.homeContainer = new FrameLayout(this);
        if (home.getParent() != this.homeContainer) {
            if (home.getParent() instanceof ViewGroup) ((ViewGroup) home.getParent()).removeView(home);
            this.homeContainer.addView(home, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        showContent(this.homeContainer);
        if (this.webView != null) this.webView.setVisibility(View.INVISIBLE);
        applyBackgroundExecutionPolicy();
        this.homeController.visibilityChanged(true);
        this.homeController.stateChanged();
        PerfLog.i("Home", "local home entered; remote browser retained=" + (this.webView != null));
    }

    private void enterBrowser() {
        reloadPrefs();
        if (this.serverUrl.isEmpty()) {
            Toast.makeText(this, "请先保存酒馆地址", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!networkSettings.allows(this.serverUrl)) {
            showHome();
            showConnectionEditor(false);
            return;
        }
        this.homeController.visibilityChanged(false);
        if (this.webView != null && this.browserContainer != null) {
            this.browserVisible = true;
            showContent(this.browserContainer);
            applySystemBars();
            this.webView.setVisibility(isBurnInIdle() ? View.INVISIBLE : View.VISIBLE);
            applyFrameRateLimit(effectiveFrameRate());
            applyIdleMode(idleMode());
            applyPageSettings();
            injectThemeLinkage(this.webView, true);
            PerfLog.i("Browser", "resumed retained page");
            return;
        }
        createWebView();
        PerfLog.i("Browser", "entered");
    }

    private boolean browserCanGoBack() {
        WebView view = this.webView;
        if (view == null || !view.canGoBack()) return false;
        android.webkit.WebBackForwardList history = view.copyBackForwardList();
        android.webkit.WebHistoryItem previous = history.getItemAtIndex(history.getCurrentIndex() - 1);
        return previous != null && sameServerOrigin(previous.getUrl()) && networkSettings.allows(previous.getUrl());
    }

    /** Both pages stay attached; only their containers stop drawing and accepting touches. */
    private void showContent(View content) {
        if (this.contentRoot == null) {
            this.contentRoot = new FrameLayout(this);
            this.contentRoot.setOnApplyWindowInsetsListener((view, insets) -> {
                SystemBars.applyContentInsets(view, insets, wineEdgeToEdge, wineStatusHidden, wineNavigationHidden, wineCutoutMode);
                return wineEdgeToEdge ? insets.consumeSystemWindowInsets() : insets;
            });
            setContentView(this.contentRoot);
        }
        if (content.getParent() != this.contentRoot) {
            if (content.getParent() instanceof ViewGroup) ((ViewGroup) content.getParent()).removeView(content);
            this.contentRoot.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        for (int i = 0; i < this.contentRoot.getChildCount(); i++) {
            View child = this.contentRoot.getChildAt(i);
            child.setVisibility(child == content ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void removeBrowserContainer() {
        FrameLayout container = this.browserContainer;
        this.browserContainer = null;
        if (container != null && container.getParent() instanceof ViewGroup)
            ((ViewGroup) container.getParent()).removeView(container);
    }

    private void applyPageSettings() {
        boolean keepalive = !safeMode && !this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false);
        applyBackgroundExecutionPolicy();
        applySystemBars();
        this.handler.removeCallbacks(this.heartbeatRunnable);
        if (this.webView != null && keepalive) {
            if (isTrustedPage(this.committedDocumentToken)) injectScripts(this.webView);
            this.handler.post(this.heartbeatRunnable);
            startKeepAliveService();
        } else {
            lastHeartbeatAt = pendingHeartbeatAt = 0;
            releaseNetWakeLock();
            stopPageService();
        }
        applyKeepScreenOn(this.webView != null && this.browserVisible
                && this.prefs.getBoolean(PREF_KEEP_SCREEN_ON, true));
        showFloatingOverlay();
        PerfLog.i("PageSettings", "consumed browser=" + (this.webView != null && this.browserVisible)
                + " keepalive=" + keepalive + " ball=" + this.prefs.getBoolean("ball_enabled", false));
    }

    private void showFloatingOverlay() {
        if(this.appearance==null)return;
        if(updateSurfaceActive||updateUiDestroyed){this.appearance.hideOverlay();return;}
        this.appearance.showOverlay(this.webView != null && this.browserVisible, () -> {
                    showHome();
                    startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                },
                () -> { if (this.webView != null) this.webView.reload(); });
    }

    /** 保活服务、网页进程优先级和隐藏页面调度使用同一偏好，独立于悬浮球。 */
    private void applyBackgroundExecutionPolicy() {
        WebView current = this.webView;
        if (current == null) return;
        boolean keepalive = !safeMode && !this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false);
        if (current instanceof KeepAliveWebView) ((KeepAliveWebView) current).setKeepAliveEnabled(keepalive);
        boolean pausePage = !keepalive && (!this.activityResumed || !this.browserVisible);
        boolean pauseTimers = !keepalive && this.activityStopped;
        boolean pauseChanged = pausePage != this.webViewPaused || pauseTimers != this.webViewTimersPaused;
        if (pausePage != this.webViewPaused) {
            this.webViewPaused = pausePage;
            if (pausePage) current.onPause(); else current.onResume();
        }
        // pauseTimers is process-wide: a foreground local home/update page must keep running.
        if (pauseTimers != this.webViewTimersPaused) {
            this.webViewTimersPaused = pauseTimers;
            if (pauseTimers) current.pauseTimers(); else current.resumeTimers();
        }
        if (pauseChanged) PerfLog.i("RemoteWindow", "pause page=" + pausePage + " timers=" + pauseTimers
                + " keepalive=" + keepalive + " resumed=" + this.activityResumed
                + " browser=" + this.browserVisible + " attached=" + current.isAttachedToWindow());
        if (Build.VERSION.SDK_INT >= 26) {
            current.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, !keepalive);
        }
        if (sameServerOrigin(current.getUrl())) {
            current.evaluateJavascript(FRAME_RATE_HOOK_JS + backgroundFrameStateJs(), null);
        }
        if (!keepalive) {
            checkDeliveryOnReturn = false;
        } else if (this.activityStopped || !this.browserVisible) {
            if (!checkDeliveryOnReturn) checkPageHeartbeat("background");
            checkDeliveryOnReturn = true;
        } else if (this.activityResumed && checkDeliveryOnReturn) {
            checkDeliveryOnReturn = false;
            checkPageHeartbeat("resume");
        }
    }

    private synchronized boolean netWakeHeld() {
        return netWakeLock != null && netWakeLock.isHeld();
    }

    /** A callback distinguishes a delayed Android timer from an unresponsive page.
     * The page reports only activity flags, never the content of a request. */
    private void checkPageHeartbeat(String phase) {
        WebView page = webView;
        String token = committedDocumentToken;
        if (page == null || safeMode || prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)
                || !isTrustedPage(token) || !sameServerOrigin(page.getUrl())) return;
        long sent = SystemClock.elapsedRealtime();
        boolean tick = "tick".equals(phase);
        boolean background = !activityResumed || !browserVisible;
        if (tick && pendingHeartbeatAt != 0) {
            if (sent - pendingHeartbeatAt >= HEARTBEAT_INTERVAL_MS && sent - lastHeartbeatLog >= HEARTBEAT_INTERVAL_MS) {
                PerfLog.w("KeepAlive", "webview pendingMs=" + (sent - pendingHeartbeatAt) + " wake=" + netWakeHeld());
                lastHeartbeatLog = sent;
            }
            return;
        }
        if (!tick) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) PerfLog.i("KeepAlive", phase + " wake=" + netWakeHeld()
                    + " screen=" + pm.isInteractive() + " idle=" + pm.isDeviceIdleMode()
                    + " saver=" + pm.isPowerSaveMode() + " exempt=" + pm.isIgnoringBatteryOptimizations(getPackageName()));
        }
        pendingHeartbeatAt = sent;
        String js = "typeof window.__tkHbPing==='function'?window.__tkHbPing("
                + "resume".equals(phase) + "," + (tick && background) + "):null";
        page.evaluateJavascript(js, value -> {
            if (page != webView || !isTrustedPage(token)) return;
            if (pendingHeartbeatAt == sent) pendingHeartbeatAt = 0;
            if (safeMode || prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)) return;
            long now = SystemClock.elapsedRealtime();
            long lag = now - sent;
            if (value == null || !value.matches("[0-9]|1[0-5]")) {
                PerfLog.w("KeepAlive", "missing page heartbeat, reinstalling");
                injectScripts(page);
                return;
            }
            int flags = Integer.parseInt(value);
            boolean active = (flags & 1) != 0;
            boolean held = netWakeHeld();
            if (!tick || lag >= 3000 || (active && !held) || PerfLog.isVerbose()
                    || (background && (active || now - lastHeartbeatLog >= 300000))) {
                PerfLog.i("KeepAlive", phase + " jsMs=" + lag + " work=" + active
                        + " generating=" + ((flags & 2) != 0) + " wake=" + held
                        + " socket=" + ((flags & 4) != 0 ? "open" : (flags & 8) != 0 ? "disconnected" : "n/a"));
                lastHeartbeatLog = now;
            }
        });
    }

    private String backgroundFrameStateJs() {
        boolean background = !this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)
                && (!this.activityResumed || !this.browserVisible || isBurnInIdle());
        return "window.__tkSetBackgroundFrames(" + background + ");";
    }

    private void applyLocalSetting(String key) {
        if (key.equals("themeLinkage") || key.equals("lightTheme") || key.equals("darkTheme")) {
            injectThemeLinkage(this.webView, false);
            return;
        }
        PerfLog.setVerbose(this.prefs.getBoolean(PREF_VERBOSE_LOG, false));
        if (key.equals("replyNotifications")) {
            if (!this.prefs.getBoolean(PREF_REPLY_NOTIFICATIONS, false)) this.replyNotifier.clear();
            else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(ReplyNotifier.PERMISSION)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{ReplyNotifier.PERMISSION}, REPLY_PERMISSION_REQUEST);
        }
        applyPageSettings();
        if (this.webView != null && this.browserVisible) {
            applyFrameRateLimit(effectiveFrameRate());
            applyIdleMode(idleMode());
            injectScripts(this.webView);
            if (this.prefs.getBoolean(PREF_PERF_MONITOR, false)) startPerfMonitor();
            else PerfMonitor.stop();
        } else {
            PerfMonitor.stop();
            applyKeepScreenOn(false);
            resetWindowRefreshRate();
        }
        PerfLog.i("LocalSettings", key + " consumed; browser=" + (this.webView != null));
    }

    private void clearConnection(boolean delete, Runnable completed) {
        if (this.webView != null) {
            closeBrowser();
            showHome();
        }
        CookieManager.getInstance().removeAllCookies(removed -> {
            String url = delete ? "" : this.prefs.getString(PREF_SERVER_URL, "");
            if (!ConnectionSettings.save(this.prefs, url, "", "", this::clearHttpAuthentication))
                clearHttpAuthentication();
            CookieManager.getInstance().flush();
            reloadPrefs();
            this.loginModeNative = false;
            this.loginModeProbed = false;
            PerfLog.i("Home", delete ? "local connection deleted" : "login cleared; connection retained");
            completed.run();
        });
    }

    private void openSystemPermission(String target) {
        if (target.equals("battery")) { openBatteryOptimizationSettings(); return; }
        if (target.equals("notifications")) {
            try { startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                    .putExtra("android.provider.extra.APP_PACKAGE", getPackageName())); }
            catch (Exception error) { Toast.makeText(this, "请在系统应用设置中允许千机伞通知。", Toast.LENGTH_LONG).show(); }
        }
    }

    private void stopPageService() {
        if (!this.keepAliveStarted) return;
        Intent stop = new Intent(this, KeepAliveService.class);
        stop.setAction(KeepAliveService.ACTION_STOP);
        startService(stop);
        this.keepAliveStarted = false;
    }

    private void chooseLocalImage(String target) {
        if (!target.equals("ball") && !target.equals("shortcut") && !target.equals("loading")) return;
        this.imageTarget = target;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(target.equals("loading") ? "image/gif" : "image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(pick, IMAGE_PICK_REQUEST); }
        catch (Exception e) { Toast.makeText(this, "无法打开图片选择器，请检查系统文件应用。", Toast.LENGTH_LONG).show(); }
    }

    /**
     * 电池优化白名单：把本应用排除出 Doze/后台限制，否则息屏后 WebView 的定时器会被冻结。
     * 只自动跳一次，跳转失败（部分 ROM 没有该页面）退回应用详情页。
     */
    private void maybePromptBatteryOptimization() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager == null || powerManager.isIgnoringBatteryOptimizations(getPackageName())) {
            return;
        }
        if (this.prefs.getBoolean(PREF_BATTERY_PROMPTED, false)) {
            return;
        }
        this.prefs.edit().putBoolean(PREF_BATTERY_PROMPTED, true).apply();
        this.handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    openBatteryOptimizationSettings();
                }
            }
        }, 1500L);
    }

    /** 打开系统的电池优化设置；失败时退回本应用详情页。 */
    private void openBatteryOptimizationSettings() {
        try {
            Intent intent = new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS");
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                fallback.setData(Uri.parse("package:" + getPackageName()));
                startActivity(fallback);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 创建（或重建）WebView 并加载服务器地址。
     * 由首页进入按钮调用；保留上游渲染进程回收后的现有重建入口。
     */
    private void createWebView() {
        long t0 = System.nanoTime();
        this.pendingWebViewRecovery = false;
        ensureIdleController();
        removeBrowserContainer();
        this.webViewPaused = false;
        this.webViewTimersPaused = false;
        this.wineThemeTint = EMPTY;
        this.wineThemeText = EMPTY;
        WebView webView = new KeepAliveWebView(this);
        this.webView = webView;
        ((KeepAliveWebView) webView).setKeepAliveEnabled(!safeMode && !this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false));
        webView.setBackgroundColor(Color.parseColor("#18191c"));
        // 用 FrameLayout 承载 WebView：挂机黑屏遮罩要盖在它上面。
        // 旧容器由 close/recovery 显式移除，本地首页与远端容器共用持久 Activity 根。
        FrameLayout container = new FrameLayout(this);
        this.browserContainer = container;
        this.browserVisible = true;
        container.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildIdleOverlay(container);
        showContent(container);
        applySystemBars();

        WebSettings settings = this.webView.getSettings();
        this.webView.resumeTimers();
        settings.setJavaScriptEnabled(true);
        settings.setSupportMultipleWindows(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // 配合 addJavascriptInterface 的防御：页面 JS 能拿到原生接口，
        // 就不能再让它顺手读到本地文件系统。默认值在新 WebView 上已关，这里显式钉死。
        try {
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setAllowFileAccessFromFileURLs(false);
            settings.setAllowUniversalAccessFromFileURLs(false);
        } catch (Exception ignored) {
        }
        try {
            settings.setGeolocationEnabled(false);
        } catch (Exception ignored) {
        }
        // UA 只取一次存字段：后台网络线程不允许再碰 WebView
        // 版本号取自 BuildConfig，与 build.gradle 单一来源，避免写死漂移
        this.userAgent = settings.getUserAgentString()
                + " Tavernium/" + BuildConfig.VERSION_NAME;
        settings.setUserAgentString(this.userAgent);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(this.webView, true);
        this.webView.addJavascriptInterface(new WebAppInterface(this), "TavernKeep");
        this.webView.setWebViewClient(new TavernWebViewClient());
        this.webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean userGesture,
                                          android.os.Message result) {
                if (view != MainActivity.this.webView || !userGesture || !browserVisible
                        || !sameServerOrigin(view.getUrl()) || externalPage != null
                        || !(result.obj instanceof WebView.WebViewTransport)) return false;
                openExternalPage(true).attach(result);
                return true;
            }
            @Override
            public boolean onShowFileChooser(WebView webView2, ValueCallback<Uri[]> valueCallback,
                                             WebChromeClient.FileChooserParams fileChooserParams) {
                if (webView2 != MainActivity.this.webView || !browserVisible || !sameServerOrigin(webView2.getUrl())) return false;
                if (MainActivity.this.filePathCallback != null) {
                    MainActivity.this.filePathCallback.onReceiveValue(null);
                }
                MainActivity.this.filePathCallback = valueCallback;
                Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
                intent.addCategory("android.intent.category.OPENABLE");
                intent.setType("*/*");
                try {
                    if (fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN) {
                        intent.putExtra("android.intent.extra.ALLOW_MULTIPLE", true);
                    }
                } catch (Exception unused) {
                }
                try {
                    MainActivity.this.startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                    return true;
                } catch (Exception unused2) {
                    MainActivity.this.filePathCallback = null;
                    return false;
                }
            }

            @Override
            public void onShowCustomView(View view, WebChromeClient.CustomViewCallback callback) {
                MainActivity.this.showCustomView(view, callback);
            }

            @Override
            public void onHideCustomView() {
                MainActivity.this.hideCustomView();
            }

            /**
             * 页面脚本报错一律记录：SillyTavern 的"卡片空白""图标变方框"通常只在这里留下痕迹，
             * 之前挂在性能监控开关后面，等于默认把最关键的线索丢了。
             *
             * <p>噪音控制交给两处：warn 级仅在性能监控开启时记，error 级无条件记；
             * 数量上限由 {@link PerfLog} 的有界队列兜底，日志风暴不会拖垮进程。</p>
             */
            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                if (message == null) {
                    return false;
                }
                ConsoleMessage.MessageLevel level = message.messageLevel();
                if (level == ConsoleMessage.MessageLevel.ERROR) {
                    PerfLog.w("WebConsole", "page script error path="
                            + TextKit.shortUrl(message.sourceId()) + ":" + message.lineNumber()
                            + " cause=" + TextKit.consoleError(message.message(), authUser, authPass));
                } else if (level == ConsoleMessage.MessageLevel.WARNING
                        && MainActivity.this.prefs.getBoolean(PREF_PERF_MONITOR, false)) {
                    PerfLog.d("WebConsole", "page script warning path="
                            + Uri.parse(message.sourceId()).getPath() + ":" + message.lineNumber());
                }
                return false;
            }
        });
        this.webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent2, String contentDisposition,
                                        String mimeType, long contentLength) {
                if (webView == MainActivity.this.webView && sameServerOrigin(webView.getUrl())) {
                    MainActivity.this.downloadToLocal(url, contentDisposition, mimeType);
                }
            }
        });

        // 重建后常亮标志要重新贴到新 WebView 上（窗口级标志跨重建仍然有效）
        applyKeepScreenOn(this.prefs.getBoolean(PREF_KEEP_SCREEN_ON, true));
        // 帧率上限：窗口首选刷新率 + 页面侧 rAF 节流（挂机模式会进一步压低）
        applyFrameRateLimit(effectiveFrameRate());
        // 挂机黑屏属于内容视图级状态，重建 WebView 后要重新贴一遍
        applyIdleMode(idleMode());
        // 内核信息（包名 + 版本）写进报告，便于判断 WebView 是否过旧
        String engine = describeWebViewEngine();
        PerfMonitor.setWebViewInfo(engine);
        PerfLog.i("RemoteWindow", "engine=" + engine);

        if (this.serverUrl.isEmpty()) {
            this.webView.loadUrl("about:blank");
            this.handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    MainActivity.this.showOnboardingDialog();
                }
            }, 400L);
        } else {
            // 使用当前保存的入口账号；Cookie 登录继续由 WebView 管理。
            preSeedHttpAuth();
            loadServerPage(this.webView, this.serverUrl);
        }
        long cost = System.nanoTime() - t0;
        PerfMonitor.mark("createWebView", cost);
        if (this.prefs.getBoolean(PREF_PERF_MONITOR, false)) startPerfMonitor();
        applyPageSettings();
        PerfLog.i(TAG, "createWebView done in " + (cost / 1_000_000L) + "ms url="
                + TextKit.shortUrl(this.serverUrl));
    }

    /** 将当前入口账号预置到 WebView；认证挑战仍读取本轮保存后的字段。 */
    private void preSeedHttpAuth() {
        String user = this.authUser;
        String pass = this.authPass;
        if (this.webView == null || user == null || user.isEmpty()
                || !networkSettings.allows(this.serverUrl)) {
            return;
        }
        try {
            String host = UrlKit.hostOf(this.serverUrl);
            if (host.isEmpty()) {
                return;
            }
            this.webView.setHttpAuthUsernamePassword(host, null, user, pass == null ? "" : pass);
            // 只记 host，绝不记录凭据
            PerfLog.i(TAG, "preseed http auth for " + host);
            PerfMonitor.count("auth.preseed");
        } catch (Exception e) {
            PerfLog.w(TAG, "preseed http auth failed: " + e);
        }
    }

    /** 当前页面 rAF hook 与帧率间隔。 */
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private boolean sameServerOrigin(String url) { return UrlKit.isSameOrigin(url, this.serverUrl); }

    private String frameRateJs() {
        int intervalMs = frameIntervalMs(effectiveFrameRate());
        if (intervalMs <= 0) {
            return "window.__tkMinFrameInterval=0;";
        }
        return FRAME_RATE_HOOK_JS + "window.__tkMinFrameInterval=" + intervalMs + ";";
    }

    /** The token stays in the top document's closure, including DownloadListener fallbacks. */
    private StringBuilder pageScript() {
        return new StringBuilder("(function(raw,token){if(window.top!==window||location.origin!==")
                .append(TextKit.jsQuote(UrlKit.originOf(this.serverUrl))).append(")return;")
                .append("var bridge={noteNetActivity:function(){raw.noteNetActivity(token);},")
                .append("netIdle:function(){raw.netIdle(token);},")
                .append("saveBlob:function(n,m,b){raw.saveBlob(token,n,m,b);},")
                .append("replyReady:function(e){raw.replyReady(token,e);}};")
                .append(this.saveFileScript);
    }

    private void injectScripts(WebView target) {
        if (target == null || target != this.webView) {
            return;
        }
        long t0 = System.nanoTime();
        try {
            String token = this.bridgeSession.tokenFor(target.getUrl(), this.serverUrl);
            if (token.isEmpty()) {
                return;
            }
            StringBuilder js = pageScript();
            if (!safeMode && !this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)) {
                js.append(this.keepAliveScript);
            }
            if (!this.saveFileScript.isEmpty()) js.append(this.downloadScript);
            js.append(JS_ERROR_HOOK);
            if (!this.hostLoaderScript.isEmpty()) {
                String gifUrl = UrlKit.originOf(this.serverUrl) + LOADING_GIF_PATH
                        + "?v=" + this.appearance.loadingAnimationVersion();
                js.append(this.hostLoaderScript).append('(')
                        .append(org.json.JSONObject.quote(gifUrl)).append(");");
            }
            if (this.prefs.getBoolean(PREF_REPLY_NOTIFICATIONS, false)) {
                js.append(this.replyScript);
            }
            // 始终装 hook（幂等）：前台变量为 0 时使用原生 rAF。这样改帧率只需改变量，
            // 对页面已缓存的 rAF 引用同样生效。
            js.append(FRAME_RATE_HOOK_JS)
                    .append("window.__tkMinFrameInterval=")
                    .append(frameIntervalMs(effectiveFrameRate())).append(';')
                    .append(backgroundFrameStateJs());
            // 性能监控开启时把 JS 探针种子拼进同一次 IPC，不额外增加跨进程调用
            if (this.prefs.getBoolean(PREF_PERF_MONITOR, false)) {
                js.append(PERF_PROBE_SEED);
            }
            js.append("})(window.TavernKeep,'").append(token).append("');");
            target.evaluateJavascript(js.toString(), null);
        } catch (Exception e) {
            Log.w(TAG, "inject failed", e);
        }
        PerfMonitor.mark("injectScripts", System.nanoTime() - t0);
    }

    /** Install only after the new document commits; onPageStarted can still refer to old DOM. */
    private void injectThemeBars(WebView target) {
        if (target == null || target != this.webView || this.hostThemeBarsScript.isEmpty()) return;
        String token = this.bridgeSession.tokenFor(target.getUrl(), this.serverUrl);
        if (token.isEmpty()) return;
        String origin = org.json.JSONObject.quote(UrlKit.originOf(this.serverUrl));
        target.evaluateJavascript("(function(raw,token){if(window.top!==window||location.origin!==" + origin
                + ")return;" + this.hostThemeBarsScript
                + "(function(tint,text){raw.themeColor(token,tint,text);},token);})(window.TavernKeep,'" + token + "');", null);
    }

    private void injectThemeLinkage(WebView target, boolean entering) {
        if (target == null || target != this.webView || this.hostThemeLinkageScript.isEmpty()) return;
        String token = this.bridgeSession.tokenFor(target.getUrl(), this.serverUrl);
        // A new navigation token exists before WebView replaces the old DOM.
        if (token.isEmpty() || !token.equals(this.committedDocumentToken)) return;
        org.json.JSONObject policy = new org.json.JSONObject();
        try {
            policy.put("enabled", this.prefs.getBoolean("theme_linkage", false));
            policy.put("dark", (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
            policy.put("lightTheme", this.prefs.getString("theme_light", ""));
            policy.put("darkTheme", this.prefs.getString("theme_dark", ""));
        } catch (org.json.JSONException ignored) { return; }
        String origin = org.json.JSONObject.quote(UrlKit.originOf(this.serverUrl));
        target.evaluateJavascript("(function(raw,token){if(window.top!==window||location.origin!==" + origin
                + ")return;" + this.hostThemeLinkageScript
                + "(function(){raw.themesReady(token);},token," + policy + "," + entering + ");})(window.TavernKeep,'" + token + "');", null);
    }

    private org.json.JSONObject unavailableThemes(boolean open) {
        org.json.JSONObject value = new org.json.JSONObject();
        try { value.put("open", open); value.put("ready", false); value.put("options", new org.json.JSONArray()); }
        catch (org.json.JSONException ignored) { }
        return value;
    }

    private void readThemes(java.util.function.BiConsumer<org.json.JSONObject,String> completed) {
        final WebView target = this.webView;
        final String token = target == null ? "" : this.bridgeSession.tokenFor(target.getUrl(), this.serverUrl);
        if (token.isEmpty() || !token.equals(this.committedDocumentToken)) { completed.accept(unavailableThemes(target != null), null); return; }
        target.evaluateJavascript("window.__qjsThemeLinkage ? window.__qjsThemeLinkage.read() : ({ready:false,options:[]})", result -> {
            if (target != this.webView || !isTrustedPage(token)) {
                completed.accept(unavailableThemes(this.webView != null), null); return;
            }
            try {
                Object value = new org.json.JSONTokener(result).nextValue();
                if (value instanceof org.json.JSONObject) {
                    ((org.json.JSONObject) value).put("open", true);
                    completed.accept((org.json.JSONObject) value, null);
                } else completed.accept(unavailableThemes(true), null);
            } catch (org.json.JSONException error) { completed.accept(null, "读取主题失败，请返回酒馆完成加载。"); }
        });
    }

    private void resetAuthenticationRetryWindow() {
        this.authRetryCount = 0;
        this.authRetryWindowStart = 0L;
    }

    private void clearHttpAuthentication() {
        resetAuthenticationRetryWindow();
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword();
    }

    private void reloadPrefs() {
        if (this.prefs == null) {
            return;
        }
        ConnectionSettings.Saved connection = ConnectionSettings.read(this.prefs);
        this.authUser = connection.username;
        this.authPass = connection.password;
        this.serverUrl = connection.url;
        if (this.cacheManager != null) {
            this.cacheManager.setCredentialOrigin(networkSettings.allows(this.serverUrl) ? this.serverUrl : "");
        }
    }

    /** 同时检查持久化的旧地址和新输入，避免只有设置界面做了限制。 */
    private void loadServerPage(WebView target, String url) {
        if (target == null) return;
        if (networkSettings.allows(url)) {
            target.loadUrl(UrlKit.normalizeResourceUrl(url));
            return;
        }
        target.loadUrl("about:blank");
        Toast.makeText(this, SERVER_URL_HELP, Toast.LENGTH_LONG).show();
        if (this.handler != null) {
            this.handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && !isDestroyed()) showServerDialog();
                }
            }, 400L);
        }
    }

    /**
     * 屏幕常亮开关。旧代码只在 WebView 上生效，窗口的 FLAG_KEEP_SCREEN_ON 从未被清除，
     * 导致菜单里关掉"屏幕常亮"后屏幕依然不灭 —— 这是最直接的一处电量/CPU 浪费。
     */
    private void applyKeepScreenOn(boolean keepOn) {
        WebView wv = this.webView;
        if (wv != null) {
            wv.setKeepScreenOn(keepOn);
        }
        Window window = getWindow();
        if (window == null) {
            return;
        }
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /** 当前 WebView 内核的包名与版本（API 26+ 提供查询）。 */
    private String describeWebViewEngine() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                android.content.pm.PackageInfo pi = WebView.getCurrentWebViewPackage();
                if (pi != null) {
                    return pi.packageName + " " + pi.versionName;
                }
            }
        } catch (Exception ignored) {
        }
        return "unknown";
    }

    /** 帧率上限 -> rAF 最小帧间隔（毫秒）；0 表示不限制。 */
    private static int frameIntervalMs(int fps) {
        return fps > 0 ? 1000 / fps : 0;
    }

    /**
     * 当前屏幕刷新率（Hz）。取不到时按 60 兜底。
     *
     * <p>用于给帧率档位做"是否超过屏幕"的标注：60Hz 屏选 120fps 是无效设置，
     * 系统会把实际帧率钳回 60，但旧 UI 不提示，容易让人以为设了没用或设错了。</p>
     */
    private float refreshRateHz() {
        try {
            android.view.Display display = getWindowManager().getDefaultDisplay();
            float hz = display == null ? 0f : display.getRefreshRate();
            return hz > 1f ? hz : 60f;
        } catch (Exception e) {
            return 60f;
        }
    }

    /**
     * 生成档位标签：给超过屏幕刷新率的档位追加"不会生效"提示。
     * 保留该档位（不隐藏），否则跨设备迁移过来的旧设置会找不到当前值。
     */
    static String[] frameRateLabelsFor(float screenHz) {
        String[] out = new String[FRAME_RATE_LABELS.length];
        int screen = Math.round(screenHz > 1f ? screenHz : 60f);
        for (int i = 0; i < FRAME_RATE_LABELS.length; i++) {
            int fps = FRAME_RATE_OPTIONS[i];
            // 留 1Hz 容差：59.94Hz 之类的实测值不应把 60fps 档判成超屏
            if (fps > 0 && fps > screen + 1) {
                out[i] = FRAME_RATE_LABELS[i] + " · 屏幕仅 " + screen + "Hz";
            } else {
                out[i] = FRAME_RATE_LABELS[i];
            }
        }
        return out;
    }

    private static String frameRateLabel(int fps) {
        for (int i = 0; i < FRAME_RATE_OPTIONS.length; i++) {
            if (FRAME_RATE_OPTIONS[i] == fps) {
                return FRAME_RATE_LABELS[i];
            }
        }
        return fps <= 0 ? FRAME_RATE_LABELS[0] : fps + " fps（自定义）";
    }

    /**
     * 应用帧率上限，两边一起做：
     * <ol>
     *   <li>窗口首选刷新率（API 23+）：让系统挑匹配的显示模式，在 90/120Hz 屏上降低显示与合成功耗。
     *       注意系统帧率 API（Surface.setFrameRate / View.setRequestedFrameRate）只是"意向提示"，
     *       官方明确说明<b>不会产生帧率节流、不影响渲染管线</b>，因此不能指望它省 CPU；
     *       且它们分别是 API 30+/35+ 且需要 Surface，这里不用。</li>
     *   <li>页面侧 rAF 节流：真正减少每帧的 JS 回调、布局与绘制——这才是 CPU 大头，全版本生效。</li>
     * </ol>
     * 0 表示恢复系统默认（不节流）。改设置即时生效，无需重载页面。
     */
    private void applyFrameRateLimit(int fps) {
        PerfMonitor.setFrameRateLimit(fps);
        Window window = getWindow();
        if (window != null) {
            try {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.preferredRefreshRate = fps > 0 ? fps : 0.0f;
                window.setAttributes(lp);
            } catch (Exception ignored) {
            }
        }
        WebView wv = this.webView;
        if (wv == null) {
            return;
        }
        int intervalMs = frameIntervalMs(fps);
        try {
            if (intervalMs > 0) {
                // hook 是幂等的，已装过则只更新间隔变量，当场生效
                wv.evaluateJavascript(FRAME_RATE_HOOK_JS
                        + "window.__tkMinFrameInterval=" + intervalMs + ";", null);
            } else {
                wv.evaluateJavascript("window.__tkMinFrameInterval=0;", null);
            }
        } catch (Exception ignored) {
        }
    }

    /** Home uses the system refresh mode while the retained wine page keeps its own JS throttle. */
    private void resetWindowRefreshRate() {
        Window window = getWindow();
        if (window == null) return;
        try {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.preferredRefreshRate = 0.0f;
            window.setAttributes(lp);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 挂机模式（黑屏遮罩） ----------------

    /** 当前挂机模式：IDLE_OFF / IDLE_NORMAL / IDLE_BURNIN。 */
    private int idleMode() {
        return IdleController.readMode(this.prefs);
    }

    private boolean isIdleMode() {
        return idleMode() != IDLE_OFF;
    }

    /** 只有"防烧屏挂机"才用黑屏遮罩；普通挂机保持画面可见，仅锁帧。 */
    private boolean isBurnInIdle() {
        return idleMode() == IDLE_BURNIN;
    }

    /** 切换到指定挂机模式并立即生效。 */
    private void setIdleMode(int mode) {
        if (this.prefs != null) {
            this.prefs.edit().putInt(PREF_IDLE_MODE, mode).apply();
        }
        applyIdleMode(mode);
    }

    /** 实际生效的帧率上限：挂机时压到 {@link #IDLE_FPS}，但不会抬高用户原本更低的设置。 */
    int effectiveFrameRate() {
        return effectiveFrameRate(this.prefs == null ? 0 : this.prefs.getInt(PREF_FRAME_RATE, 0),
                isIdleMode());
    }

    /** 纯函数版本（便于单测）：base=用户设置，idle=挂机模式是否开启。 */
    static int effectiveFrameRate(int base, boolean idle) {
        if (!idle) {
            return base;
        }
        return base <= 0 ? IDLE_FPS : Math.min(base, IDLE_FPS);
    }

    /**
     * 构建黑屏遮罩，覆盖在 WebView 之上。
     *
     * <p>为什么用"黑屏"而不是降亮度/微移：OLED 屏上纯黑像素不发光，等于物理断电——
     * 省电与防烧屏一次到位，且不依赖系统亮度权限。挂机时同时把 WebView 设为
     * INVISIBLE，渲染进程不再合成帧（画面没人看），CPU/GPU 才真正降下来。</p>
     *
     * <p>提示计时和上滑手势由 IdleController 处理，Activity 负责生命周期转发。</p>
     */
    /**
     * 构建黑屏遮罩（挂在 WebView 之上）。
     *
     * <p>进入后<b>立即全黑、零像素发光</b>：OLED 上黑像素不发光，等于物理断电，
     * 既省电又彻底不烧屏。提示文字只在触摸时亮起，5 秒后自动熄灭——
     * 长期挂机时屏幕上没有任何一帧画面，也不会有固定位置长期点亮。</p>
     *
     * <p>解锁参考 iQOO 游戏空间：按住屏幕<b>向上滑</b>过阈值即解除，无需先点击。
     * 阈值取屏高 22%（不低于 200dp），单点或小幅滑动不会误触。</p>
     */
    private void buildIdleOverlay(FrameLayout container) {
        if (this.idleController != null) this.idleController.buildIdleOverlay(container);
    }

    private void recalcIdleUnlockDistance() {
        if (this.idleController != null) this.idleController.recalcIdleUnlockDistance();
    }

    private void applyIdleMode(int mode) {
        if (this.idleController != null) this.idleController.applyIdleMode(mode, this.webView);
    }

    private void showSlowHostDialog() {
        CacheManager cm = this.cacheManager;
        String[] hosts = cm == null ? new String[0] : cm.slowHostList();
        StringBuilder msg = new StringBuilder();
        if (hosts.length == 0) {
            msg.append("当前没有记录。\n\n规则：某个域名预取时超时/连不上，")
                    .append("或者「文件很小却耗时超过 4 秒」，就会被记入名单；")
                    .append("此后 ").append(CacheManager.slowHostTimeoutMinutes())
                    .append(" 分钟内对它的请求直接快速失败，不再让页面干等 TCP 超时。");
        } else {
            msg.append("以下域名被判定为不可达，其子资源请求会被立刻置空：\n\n");
            for (String h : hosts) {
                msg.append("  • ").append(h).append('\n');
            }
            msg.append("\n换了网络环境（切换 Wi-Fi / 开关代理）后建议清空。");
        }
        new AlertDialog.Builder(this)
                .setTitle("不可达域名（" + hosts.length + "）")
                .setMessage(msg.toString())
                .setPositiveButton(hosts.length > 0 ? "清空名单" : "知道了",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (MainActivity.this.cacheManager != null) {
                                    MainActivity.this.cacheManager.clearSlowHosts();
                                }
                                Toast.makeText(MainActivity.this, "已清空不可达域名名单",
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showFrameRateDialog() {
        final int current = this.prefs.getInt(PREF_FRAME_RATE, 0);
        final String customTag = "自定义…";
        final float screenHz = refreshRateHz();
        int screen = Math.round(screenHz);
        // 动态标签：超过屏幕刷新率的档位标注"屏幕仅 xxHz"，避免误以为设置无效
        String[] base = frameRateLabelsFor(screenHz);
        String[] labels = new String[base.length + 1];
        for (int i = 0; i < base.length; i++) {
            labels[i] = base[i] + (FRAME_RATE_OPTIONS[i] == current ? "  ✓当前" : "");
        }
        // 当前值若高于屏幕刷新率，额外提示一次：实际被系统钳到屏幕上限
        boolean overScreen = current > screen + 1;
        boolean customActive = isCustomFrameRate(current);
        labels[labels.length - 1] = customActive
                ? customTag + "（当前 " + current + " fps）" : customTag;

        // 修复：setMessage 太长会把 setItems 的列表区域挤没，只剩"取消"按钮。
        // 改用自定义 View：标题 + 说明 + 选项列表放在一个垂直 LinearLayout 里，
        // 选项用 ListView 承载，确保所有档位都可见可点。
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, 0, pad, 0);

        TextView desc = new TextView(this);
        String descText = "降低帧率可减少每帧的 JS/布局/绘制开销，是最直接的省电手段。"
                + "20-30 fps 适合挂机，60 fps 以上适合阅读动画较多的场景。";
        if (overScreen) {
            descText += "\n\n注意：当前设置 " + current + " fps 高于本机屏幕 " + screen
                    + "Hz，实际会被系统钳制到 " + screen + " fps。";
        }
        desc.setText(descText);
        desc.setTextSize(14);
        desc.setLineSpacing(4 * density, 1.0f);
        root.addView(desc);

        final ListView listView = new ListView(this);
        listView.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1, labels));
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int which, long id) {
                if (which == labels.length - 1) {
                    showFrameRateCustomDialog(current);
                    return;
                }
                applyFrameRateChoice(FRAME_RATE_OPTIONS[which]);
            }
        });
        // 限制 ListView 高度，避免撑爆对话框；8 个选项 × 48dp ≈ 384dp
        int maxListHeight = (int) (380 * density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.min(maxListHeight, (int) (380 * density)));
        listView.setLayoutParams(lp);
        root.addView(listView);

        new AlertDialog.Builder(this)
                .setTitle("渲染帧率上限")
                .setView(root)
                .setNegativeButton("取消", null)
                .show();
    }

    /** 当前值是否落在预设档位之外（即自定义）。 */
    private static boolean isCustomFrameRate(int fps) {
        if (fps <= 0) {
            return false;
        }
        for (int option : FRAME_RATE_OPTIONS) {
            if (option == fps) {
                return false;
            }
        }
        return true;
    }

    private void showFrameRateCustomDialog(int current) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (getResources().getDisplayMetrics().density * 20.0f);
        layout.setPadding(pad, pad / 2, pad, 0);

        final EditText input = new EditText(this);
        input.setHint(FRAME_RATE_MIN + " - " + FRAME_RATE_MAX);
        input.setSingleLine(true);
        input.setInputType(2); // TYPE_CLASS_NUMBER
        if (current > 0) {
            input.setText(String.valueOf(current));
        }
        layout.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("自定义帧率上限")
                .setMessage("输入 " + FRAME_RATE_MIN + " - " + FRAME_RATE_MAX
                        + " 之间的数值（fps）。数值越低越省电。")
                .setView(layout)
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int fps;
                        try {
                            fps = Integer.parseInt(input.getText().toString().trim());
                        } catch (NumberFormatException e) {
                            fps = -1;
                        }
                        if (fps < FRAME_RATE_MIN || fps > FRAME_RATE_MAX) {
                            Toast.makeText(MainActivity.this,
                                    "请输入 " + FRAME_RATE_MIN + " - " + FRAME_RATE_MAX
                                            + " 之间的数值", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        applyFrameRateChoice(fps);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 保存并即时应用帧率上限（0 = 系统默认）。挂机模式下实际值会被再压一档。 */
    private void applyFrameRateChoice(int fps) {
        this.prefs.edit().putInt(PREF_FRAME_RATE, fps).apply();
        int effective = effectiveFrameRate();
        applyFrameRateLimit(effective);
        String extra = effective != fps ? "（挂机模式限制中）" : "";
        if (this.webView == null) extra += "；下次进入酒馆时应用";
        Toast.makeText(this, "渲染帧率：" + frameRateLabel(effective) + extra,
                Toast.LENGTH_LONG).show();
    }

    private boolean isDisallowedHttp(String url) {
        return url != null && url.regionMatches(true, 0, "http:", 0, 5) && !networkSettings.allows(url);
    }

    private NavigationPolicy.Route tavernRoute(String url) {
        NavigationPolicy.Route route = networkSettings.route(url, this.serverUrl);
        if (route == NavigationPolicy.Route.TAVERN && !networkSettings.allows(url)) return NavigationPolicy.Route.DENY;
        return route;
    }

    private boolean routeTavernNavigation(Uri url) {
        if (url == null) return true;
        switch (tavernRoute(url.toString())) {
            case TAVERN:
                return false;
            case ISOLATED:
                if (browserVisible && externalPage == null) {
                    PerfLog.i(TAG, "open in app: " + UrlKit.originOf(url.toString()));
                    openExternalPage(false).load(url);
                }
                return true;
            case SYSTEM:
                if (browserVisible) openSystemLink(url);
                return true;
            default:
                return true;
        }
    }

    private void openSystemLink(Uri uri) {
        PerfLog.i(TAG, "open externally: " + UrlKit.originOf(uri.toString()));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (Exception error) {
            Toast.makeText(this, "没有可以打开该链接的应用", Toast.LENGTH_SHORT).show();
        }
    }

    private ExternalWebPage openExternalPage(boolean popup) {
        ExternalWebPage page = new ExternalWebPage(this, new ExternalWebPage.Host() {
            public NavigationPolicy.Route route(String url) { return tavernRoute(url); }
            public boolean allows(String url) { return networkSettings.allows(url); }
            public void openSystem(Uri uri) { openSystemLink(uri); }
            public void loginPageFinished(WebView page, String url) {
                passkeyHint.onPageFinished(page, url, networkSettings);
            }
            public void returnToTavern(String url) {
                if (webView != null && sameServerOrigin(url)) loadServerPage(webView, url);
            }
            public void refreshTavern() {
                if (webView != null && browserVisible) {
                    loadServerPage(webView, sameServerOrigin(webView.getUrl()) ? webView.getUrl() : serverUrl);
                }
            }
            public void closed(ExternalWebPage closed) {
                if (externalPage == closed) externalPage = null;
            }
        }, popup);
        this.externalPage = page;
        return page;
    }

    private void closeExternalPage() {
        if (this.externalPage != null) this.externalPage.close();
    }

    private void showLoadFailure() {
        if (browserContainer == null || loadFailure != null) return;
        LinearLayout banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackgroundColor(SystemBars.localColor((getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES));
        TextView info = new TextView(this);
        info.setText("连不上酒馆");
        info.setGravity(android.view.Gravity.CENTER);
        banner.addView(info);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(android.view.Gravity.CENTER);
        android.widget.Button edit = new android.widget.Button(this);
        edit.setText("修改连接");
        edit.setOnClickListener(button -> showConnectionEditor(true));
        actions.addView(edit);
        android.widget.Button retry = new android.widget.Button(this);
        retry.setText("重试");
        retry.setOnClickListener(button -> {
            hideLoadFailure();
            loadServerPage(webView, serverUrl);
        });
        actions.addView(retry);
        banner.addView(actions);
        browserContainer.addView(banner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP));
        loadFailure = banner;
    }

    private void hideLoadFailure() {
        if (loadFailure != null) {
            if (loadFailure.getParent() instanceof ViewGroup) {
                ((ViewGroup) loadFailure.getParent()).removeView(loadFailure);
            }
            loadFailure = null;
        }
    }

    private class TavernWebViewClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView webView, WebResourceRequest request) {
            return request != null && request.isForMainFrame()
                    && routeTavernNavigation(request.getUrl());
        }

        @Override
        public void onPageStarted(WebView webView, String str, Bitmap bitmap) {
            if (webView != MainActivity.this.webView) return;
            resetAuthenticationRetryWindow();
            MainActivity.this.wineThemeTint = EMPTY;
            MainActivity.this.wineThemeText = EMPTY;
            MainActivity.this.applySystemBars();
            MainActivity.this.bridgeSession.beginDocument(str, MainActivity.this.serverUrl);
            MainActivity.this.committedDocumentToken = EMPTY;
            MainActivity.this.pendingHeartbeatAt = 0;
            releaseNetWakeLock();
            hideLoadFailure();
            if (!"about:blank".equals(str) && !sameServerOrigin(str)) {
                webView.stopLoading();
                routeTavernNavigation(Uri.parse(str));
                return;
            }
            if (MainActivity.this.replyNotifier != null) {
                MainActivity.this.replyNotifier.resetDocument();
            }
            // 导航开始与完成都复用幂等脚本，页面请求始终留给 WebView 网络栈。
            if (Build.VERSION.SDK_INT < 33) {
                try {
                    webView.evaluateJavascript(MainActivity.this.frameRateJs(), null);
                } catch (Exception ignored) {
                }
            }
            MainActivity.this.pageStartMs = SystemClock.elapsedRealtime();
            MainActivity.this.pageUrl = str == null ? EMPTY : str;
            MainActivity.this.lastMainUrl = MainActivity.this.pageUrl;
            MainActivity.this.pageStarts++;
            // 60 秒窗口内统计加载次数：正常使用是 1，循环重载会持续增长
            long now = MainActivity.this.pageStartMs;
            if (MainActivity.this.reloadWindowStart == 0L
                    || now - MainActivity.this.reloadWindowStart > 60000L) {
                MainActivity.this.reloadWindowStart = now;
                MainActivity.this.reloadsInWindow = 1;
            } else {
                MainActivity.this.reloadsInWindow++;
                int n = MainActivity.this.reloadsInWindow;
                if (n == 3 || n == 5 || n % 10 == 0) {
                    PerfLog.w(TAG, "page reload storm: " + n + " loads in "
                            + ((now - MainActivity.this.reloadWindowStart) / 1000L)
                            + "s (process up "
                            + ((MainActivity.this.processStartMs > 0L
                                    ? now - MainActivity.this.processStartMs : 0L) / 1000L)
                            + "s), url=" + TextKit.shortUrl(str));
                }
            }
            PerfMonitor.setPageCounts(MainActivity.this.pageStarts, MainActivity.this.pageFinishes);
            PerfLog.d(TAG, "page start: " + TextKit.shortUrl(str));
            injectScripts(webView);
        }

        /** 首次可见文档已提交时就装样式，不等远端子资源全部加载完。 */
        @Override
        public void onPageCommitVisible(WebView webView, String url) {
            if (webView == MainActivity.this.webView) {
                MainActivity.this.committedDocumentToken = MainActivity.this.bridgeSession.tokenFor(webView.getUrl(), MainActivity.this.serverUrl);
                injectScripts(webView);
                injectThemeBars(webView);
                injectThemeLinkage(webView, false);
            }
        }

        @Override
        public void onPageFinished(WebView webView, String str) {
            if (webView != MainActivity.this.webView
                    || !sameServerOrigin(webView.getUrl())) return;
            // 重定向后 onPageStarted 的地址可能已过期，用"页面实际停在哪"覆盖一次
            try {
                String actual = webView.getUrl();
                MainActivity.this.lastMainUrl = actual == null ? EMPTY : actual;
            } catch (Exception ignored) {
            }
            // 确认 hook 真的进了页面：读一次标志位，结果进性能报告
            try {
                webView.evaluateJavascript(
                        "(function(){try{return !!window.__tkRafHooked;}catch(e){return false;}})()",
                        new ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                boolean on = "true".equals(value);
                                MainActivity.this.rafHookInstalled = on;
                                PerfMonitor.setRafHook(on);
                            }
                        });
            } catch (Exception ignored) {
            }
            // 顺带判断站点用的是哪种登录：只影响菜单文案，不参与认证决策
            try {
                webView.evaluateJavascript(
                        "(function(){try{return !!(document.querySelector('input[type=password]')"
                                + "||document.querySelector('#login_button,#login_form')"
                                + "||/\\/login\\b/.test(location.pathname));}catch(e){return false;}})()",
                        new ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                boolean native_ = "true".equals(value);
                                MainActivity.this.loginModeNative = native_;
                                if (!MainActivity.this.loginModeProbed) {
                                    MainActivity.this.loginModeProbed = true;
                                    PerfLog.i(TAG, "login mode detected: "
                                            + (native_ ? "sillytavern-account" : "basic-or-none"));
                                }
                            }
                        });
            } catch (Exception ignored) {
            }
            long start = MainActivity.this.pageStartMs;
            long cost = start > 0L ? SystemClock.elapsedRealtime() - start : -1L;
            MainActivity.this.pageStartMs = 0L;
            MainActivity.this.pageFinishes++;
            long ps = MainActivity.this.processStartMs;
            long upMs = ps > 0L ? SystemClock.elapsedRealtime() - ps : -1L;
            if (!MainActivity.this.firstFinishLogged) {
                // 真正的冷启动：只有本进程第一次加载完成才算
                MainActivity.this.firstFinishLogged = true;
                PerfLog.i(TAG, "page finish: " + TextKit.shortUrl(str) + " in " + cost + "ms");
                if (upMs > 0L) {
                    PerfLog.i(TAG, "cold start: " + upMs
                            + "ms (process start -> first page finish)");
                }
            } else {
                // 之后的每次完成都是重载：报单次耗时 + 本次是第几次 + 进程已运行多久，
                // 不再打印单调上涨的"cold start"，那会让人误判成反复冷启动。
                PerfLog.i(TAG, "page finish #" + MainActivity.this.pageFinishes
                        + " in " + cost + "ms (reload, process up " + upMs + "ms)");
            }
            PerfMonitor.setPageCounts(MainActivity.this.pageStarts, MainActivity.this.pageFinishes);
            MainActivity.this.committedDocumentToken = MainActivity.this.bridgeSession.tokenFor(webView.getUrl(), MainActivity.this.serverUrl);
            injectScripts(webView);
            injectThemeBars(webView);
            injectThemeLinkage(webView, false);
            passkeyHint.onPageFinished(webView, str, networkSettings);
        }

        @Override
        public void onReceivedError(WebView webView, WebResourceRequest request,
                                    WebResourceError error) {
            boolean main = request != null && request.isForMainFrame();
            String desc = error == null ? "?" : (error.getErrorCode() + " " + error.getDescription());
            String url = request == null ? "?" : String.valueOf(request.getUrl());
            if (main) {
                PerfLog.w(TAG, "page error: " + desc + " url=" + TextKit.shortUrl(url));
                // Chromium uses -3 for aborted navigations. Switching pages is not a failed connection.
                if (webView == MainActivity.this.webView && error != null && error.getErrorCode() != -3
                        && sameServerOrigin(url)) showLoadFailure();
            } else {
                PerfLog.d(TAG, "resource error: " + desc + " url=" + TextKit.shortUrl(url));
            }
        }

        @Override
        public void onReceivedHttpError(WebView webView, WebResourceRequest request,
                                        WebResourceResponse errorResponse) {
            int code = errorResponse == null ? -1 : errorResponse.getStatusCode();
            String url = request == null ? "?" : String.valueOf(request.getUrl());
            if (code >= 400) {
                if (code >= 500 && webView == MainActivity.this.webView && request != null
                        && request.isForMainFrame() && sameServerOrigin(url)) showLoadFailure();
                PerfLog.d(TAG, "http " + code + " " + TextKit.shortUrl(url));
            }
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView webView, HttpAuthHandler httpAuthHandler,
                                              String host, String realm) {
            String expectedHost = UrlKit.hostOf(MainActivity.this.serverUrl);
            String challengedHost = host == null ? EMPTY : host;
            if (expectedHost.startsWith("[") && expectedHost.endsWith("]")) {
                expectedHost = expectedHost.substring(1, expectedHost.length() - 1);
            }
            if (challengedHost.startsWith("[") && challengedHost.endsWith("]")) {
                challengedHost = challengedHost.substring(1, challengedHost.length() - 1);
            }
            String currentPage = webView == null ? null : webView.getUrl();
            if (webView == null || webView != MainActivity.this.webView
                    || !networkSettings.allows(MainActivity.this.serverUrl)
                    || expectedHost.isEmpty() || !expectedHost.equalsIgnoreCase(challengedHost)
                    || (currentPage != null && !currentPage.isEmpty()
                    && !"about:blank".equals(currentPage)
                    && !UrlKit.isTrustedMainUrl(currentPage, MainActivity.this.serverUrl))) {
                httpAuthHandler.cancel();
                PerfLog.w(TAG, "http auth rejected outside configured server");
                return;
            }
            String user = MainActivity.this.authUser;
            long now = SystemClock.elapsedRealtime();
            if (MainActivity.this.authRetryCount == 0
                    || now - MainActivity.this.authRetryWindowStart >= AUTH_RETRY_WINDOW_MS) {
                MainActivity.this.authRetryWindowStart = now;
                MainActivity.this.authRetryCount = 0;
            }
            // 并发的首次挑战各有一次机会，已被拒绝的凭据交给登录弹窗处理。
            if (!user.isEmpty() && httpAuthHandler.useHttpAuthUsernamePassword()
                    && MainActivity.this.authRetryCount < AUTH_RETRY_LIMIT) {
                MainActivity.this.authRetryCount++;
                // 只记 host/realm，绝不记录凭据
                PerfLog.i(TAG, "http auth: retry with saved user for " + host + " realm=" + realm);
                httpAuthHandler.proceed(user, MainActivity.this.authPass);
            } else {
                PerfLog.w(TAG, "http auth: failed for " + host + " realm=" + realm
                        + " (hasSaved=" + !user.isEmpty() + ")");
                httpAuthHandler.cancel();
                MainActivity.this.showAuthDialog(!user.isEmpty());
            }
        }

        /** 明文准入和本机 GIF 在此处理；站内资源仍由 WebView 自行缓存。 */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView webView, WebResourceRequest request) {
            if (request != null && isDisallowedHttp(request.getUrl().toString())) return ExternalWebPage.blockedHttp();
            if (request != null && LOADING_GIF_PATH.equals(request.getUrl().getPath())
                    && "GET".equals(request.getMethod())
                    && UrlKit.isSameOrigin(request.getUrl().toString(), MainActivity.this.serverUrl)) {
                try {
                    WebResourceResponse response = new WebResourceResponse("image/gif", null,
                            MainActivity.this.appearance.openLoadingAnimation());
                    response.setResponseHeaders(java.util.Collections.singletonMap("Cache-Control", "no-store"));
                    return response;
                } catch (IOException error) {
                    PerfLog.w(TAG, "cannot open selected loading GIF");
                    return new WebResourceResponse("image/gif", null, 404, "Not Found", null,
                            new ByteArrayInputStream(new byte[0]));
                }
            }
            return null;
        }

        /**
         * 渲染进程被系统回收（低内存）或崩溃。按官方规范：
         * 返回 false 应用会被系统杀掉；死掉的渲染进程对应的 WebView 实例不能复用，
         * 必须销毁后新建。这里前台当场重建（用户几乎无感），后台则置位等 onStart 再建。
         */
        @Override
        public boolean onRenderProcessGone(WebView webView, RenderProcessGoneDetail detail) {
            boolean current = MainActivity.this.webView == webView;
            if (current) {
                closeExternalPage();
                hideLoadFailure();
                MainActivity.this.bridgeSession.clear();
                MainActivity.this.pendingHeartbeatAt = 0;
                MainActivity.this.checkDeliveryOnReturn = false;
                releaseNetWakeLock();
                resetAuthenticationRetryWindow();
            }
            boolean crashed = Build.VERSION.SDK_INT >= 26 && detail != null && detail.didCrash();
            Log.w(TAG, "render process gone, didCrash=" + crashed);
            PerfLog.w(TAG, "render process gone, didCrash=" + crashed
                    + ", priority=" + (Build.VERSION.SDK_INT >= 26 && detail != null ? detail.rendererPriorityAtExit() : -1)
                    + ", foreground=" + MainActivity.this.activityResumed);
            if (current) {
                MainActivity.this.webView = null;
                MainActivity.this.wineThemeTint = EMPTY;
                MainActivity.this.wineThemeText = EMPTY;
                if (MainActivity.this.webViewTimersPaused) {
                    webView.resumeTimers();
                }
                MainActivity.this.webViewPaused = false;
                MainActivity.this.webViewTimersPaused = false;
            }
            if (webView instanceof KeepAliveWebView) ((KeepAliveWebView) webView).setKeepAliveEnabled(false);
            try {
                webView.setDownloadListener(null);
            } catch (Exception ignored) {
            }
            try {
                webView.removeJavascriptInterface("TavernKeep");
            } catch (Exception ignored) {
            }
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            if (current) {
                MainActivity.this.removeBrowserContainer();
            }
            try {
                webView.destroy();
            } catch (Exception ignored) {
            }
            if (!current) return true;
            if (MainActivity.this.activityResumed && MainActivity.this.browserVisible) {
                MainActivity.this.createWebView();
            } else {
                MainActivity.this.pendingWebViewRecovery = true;
            }
            return true;
        }
    }

    private String getServerUrl() {
        String url = this.serverUrl;
        if (url.isEmpty()) {
            return DEFAULT_SERVER_URL;
        }
        return url.endsWith("/") ? url : url + "/";
    }

    private String getAuthUser() {
        return this.authUser;
    }

    private String getAuthPass() {
        return this.authPass;
    }

    private void showAuthDialog(boolean wrongCredential) {
        if (isFinishing() || isDestroyed() || this.authDialogShowing) {
            return;
        }
        this.authDialogShowing = true;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (getResources().getDisplayMetrics().density * 20.0f);
        layout.setPadding(pad, pad / 2, pad, 0);

        final EditText userInput = new EditText(this);
        userInput.setHint("用户名");
        userInput.setSingleLine(true);
        userInput.setText(this.authUser);
        layout.addView(userInput);

        final EditText passInput = new EditText(this);
        passInput.setHint("密码");
        passInput.setSingleLine(true);
        passInput.setInputType(129);
        passInput.setText(this.authPass);
        layout.addView(passInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(wrongCredential ? "账号或密码错误，请重新输入" : "登录 SillyTavern")
                .setMessage("请输入服务器 basicAuth 的账号和密码")
                .setView(layout)
                .setCancelable(false)
                .setPositiveButton("登录", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i) {
                        String user = userInput.getText().toString();
                        ConnectionSettings.save(MainActivity.this.prefs, MainActivity.this.serverUrl,
                                user, passInput.getText().toString(), MainActivity.this::clearHttpAuthentication);
                        MainActivity.this.reloadPrefs();
                        resetAuthenticationRetryWindow();
                        MainActivity.this.preSeedHttpAuth();
                        WebView wv = MainActivity.this.webView;
                        if (wv != null) {
                            String url = MainActivity.this.getServerUrl();
                            if (!url.isEmpty()) {
                                loadServerPage(wv, url);
                            } else {
                                wv.reload();
                            }
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialogInterface) {
                MainActivity.this.authDialogShowing = false;
            }
        });
        dialog.show();
    }

    /**
     * 首次启动引导：一页填完服务器地址与可选凭据。
     *
     * <p>原来是一串裸对话框（先问地址、失败再问账号密码），新用户第一眼看到
     * 一个空输入框，不知道这是什么应用、也不知道要填什么。这里把"这是什么东西、
     * 你需要准备什么、哪些可以不填"一次讲完，减少第一屏的困惑。</p>
     */
    private void showOnboardingDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        TextView intro = new TextView(this);
        intro.setText("这是千机伞 —— SillyTavern 的 Android 客户端。\n\n"
                + "它本身不含任何内容，只是把你已经搭好的 SillyTavern "
                + "在手机上跑得更顺：缓存加速、弱网跳过不可达域名、帧率控制、挂机黑屏。\n\n"
                + "所以第一步，需要一个能访问的服务器地址。");
        intro.setTextSize(13);
        intro.setLineSpacing(3 * density, 1.0f);
        root.addView(intro);

        TextView labelServer = new TextView(this);
        labelServer.setText("服务器地址（必填）");
        labelServer.setTextSize(13);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (12 * density);
        labelServer.setLayoutParams(lp);
        root.addView(labelServer);

        final EditText inputServer = new EditText(this);
        inputServer.setHint("https://your-server.com/");
        inputServer.setText(this.serverUrl);
        inputServer.setSingleLine(true);
        root.addView(inputServer);

        TextView labelUser = new TextView(this);
        labelUser.setText("用户名（可选）");
        labelUser.setTextSize(13);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = (int) (10 * density);
        labelUser.setLayoutParams(lp2);
        root.addView(labelUser);

        final EditText inputUser = new EditText(this);
        inputUser.setHint("打开网址时浏览器先弹系统认证框，才需要填");
        inputUser.setText(this.authUser);
        inputUser.setSingleLine(true);
        root.addView(inputUser);

        TextView labelPass = new TextView(this);
        labelPass.setText("密码（可选）");
        labelPass.setTextSize(13);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp3.topMargin = (int) (10 * density);
        labelPass.setLayoutParams(lp3);
        root.addView(labelPass);

        final EditText inputPass = new EditText(this);
        inputPass.setHint("与上面的用户名配对");
        inputPass.setText(this.authPass);
        inputPass.setSingleLine(true);
        inputPass.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(inputPass);

        TextView note = new TextView(this);
        note.setText("账号密码会保存在本机，只用于访问你自己的服务器。\n\n"
                + "如果进页面后看到的是 SillyTavern 自己的登录界面，上面两栏留空即可——"
                + "直接在里面登录，App 会自动记住。\n\n"
                + SERVER_URL_HELP + "\n\n"
                + "填错或以后要改，可在菜单里「重新输入账号密码」或「退出登录」。");
        note.setTextSize(12);
        note.setLineSpacing(2 * density, 1.0f);
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp4.topMargin = (int) (12 * density);
        note.setLayoutParams(lp4);
        root.addView(note);

        new AlertDialog.Builder(this)
                .setTitle("开始使用")
                .setView(root)
                .setCancelable(false)
                .setPositiveButton("开始使用", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String url = inputServer.getText().toString().trim();
                        if (!url.startsWith("http://") && !url.startsWith("https://")) {
                            Toast.makeText(MainActivity.this,
                                    "地址要以 http:// 或 https:// 开头",
                                    Toast.LENGTH_LONG).show();
                            showOnboardingDialog();
                            return;
                        }
                        if (!UrlKit.isAllowedServerUrl(url)) {
                            Toast.makeText(MainActivity.this, SERVER_URL_HELP, Toast.LENGTH_LONG).show();
                            showOnboardingDialog();
                            return;
                        }
                        if (!url.endsWith("/")) {
                            url = url + "/";
                        }
                        MainActivity.this.prefs.edit()
                                .putString(PREF_SERVER_URL, url)
                                .putString(PREF_USER, inputUser.getText().toString().trim())
                                .putString(PREF_PASS, inputPass.getText().toString())
                                .apply();
                        MainActivity.this.reloadPrefs();
                        WebView wv = MainActivity.this.webView;
                        if (wv != null) {
                            loadServerPage(wv, url);
                        }
                        // 配置完成后再提白名单：首次安装时打断引导没有意义
                        MainActivity.this.maybePromptBatteryOptimization();
                    }
                })
                .show();
    }

    private void showServerDialog() {
        showConnectionEditor(this.browserVisible);
    }

    private void showConnectionEditor(boolean enterAfterSave) {
        if (isFinishing() || isDestroyed()) return;
        ConnectionSettings.Saved current = ConnectionSettings.read(prefs);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (getResources().getDisplayMetrics().density * 20);
        form.setPadding(padding, 0, padding, 0);
        EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("酒馆地址");
        url.setText(current.url);
        form.addView(url);
        EditText user = new EditText(this);
        user.setSingleLine(true);
        user.setHint("入口用户名");
        user.setText(current.username);
        form.addView(user);
        EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setHint("入口密码");
        password.setText(current.password);
        form.addView(password);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("酒馆连接")
                .setMessage(SERVER_URL_HELP).setView(form)
                .setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String address = url.getText().toString().trim();
            Runnable save = () -> {
                boolean changed = ConnectionSettings.save(prefs, address, user.getText().toString().trim(),
                        password.getText().toString(), this::clearHttpAuthentication);
                if (changed) {
                    closeBrowser();
                    homeController.invalidateSession();
                    reloadPrefs();
                }
                dialog.dismiss();
                if (enterAfterSave && (changed || webView == null)) enterBrowser();
                else if (enterAfterSave) loadServerPage(webView, serverUrl);
                else homeController.stateChanged();
            };
            if (networkSettings.allows(address)) {
                save.run();
            } else {
                String origin = NavigationPolicy.trustableOrigin(address);
                if (origin.isEmpty()) {
                    url.setError("请输入有效的酒馆地址");
                    return;
                }
                new AlertDialog.Builder(this).setTitle("允许明文 HTTP？")
                        .setMessage(origin + "\n\n此地址的登录信息与聊天内容将通过明文连接传输。")
                        .setNegativeButton("取消", null).setPositiveButton("允许并保存", (confirm, which) -> {
                            networkSettings.changeEntry(false, origin, false);
                            save.run();
                        }).show();
            }
        }));
        dialog.show();
    }

    /**
     * 退出登录：清 Cookie + 清 Basic 凭据 + 重载。
     *
     * <p>两种认证的"登出"动作不同——原生账号清 Cookie，Basic Auth 清凭据。
     * 用户不该被迫先判断自己是哪种，所以一个动作把两样都清掉，覆盖所有情况。</p>
     */
    private void doLogout() {
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception e) {
            PerfLog.w(TAG, "clear cookies failed: " + e);
        }
        clearHttpAuthentication();
        this.prefs.edit().remove(PREF_USER).remove(PREF_PASS).apply();
        this.authUser = "";
        this.authPass = "";
        WebView wv = this.webView;
        if (wv != null) {
            String url = this.serverUrl;
            if (url != null && !url.isEmpty()) {
                loadServerPage(wv, url);
            }
        }
        this.loginModeNative = false;
        this.loginModeProbed = false;
        if (this.homeController != null) this.homeController.stateChanged();
        PerfLog.i(TAG, "logout: cookies + basic credentials cleared");
    }

    private void confirmLogout() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("会清除网页 Cookie 与本机保存的账号密码，然后重新加载页面。"
                        + "\n\n下次进入需要重新登录。")
                .setPositiveButton("退出", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        doLogout();
                        Toast.makeText(MainActivity.this, "已退出登录", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showMenuDialog() {
        String[] items = {"退出酒馆登录", "清空网页缓存", "渲染帧率", "挂机模式", "回复完成通知", "调试与诊断", "关于千机伞"};
        new AlertDialog.Builder(this).setTitle("千机伞 · 更多设置").setItems(items, (dialog, which) -> {
            switch (which) {
                case 0: confirmLogout(); break;
                case 1:
                    if (this.cacheManager != null) this.cacheManager.clearCache();
                    WebView current = this.webView;
                    if (current != null) current.clearCache(true);
                    else { WebView temporary = new WebView(this); temporary.clearCache(true); temporary.destroy(); }
                    Toast.makeText(this, "网页缓存已清空", Toast.LENGTH_SHORT).show(); break;
                case 2: showFrameRateDialog(); break;
                case 3: showIdleModeDialog(); break;
                case 4: showReplyNotificationDialog(); break;
                case 5: showDebugMenu(); break;
                case 6:
                    try (InputStream input = getAssets().open("bainiao/LICENSE.txt")) {
                        ByteArrayOutputStream output = new ByteArrayOutputStream();
                        copy(input, output);
                        TextView license = new TextView(this);
                        license.setText("千机伞 " + BuildConfig.VERSION_NAME
                                + "\n基于 flashsky1024/tavernium\nhttps://github.com/flashsky1024/tavernium\n基线 86b63647e6f6b6bb0c8fb156c11df9ebb4dd2f91\n\n"
                                + output.toString("UTF-8"));
                        license.setPadding(dp(18), dp(12), dp(18), dp(12));
                        ScrollView scroll = new ScrollView(this); scroll.addView(license);
                        new AlertDialog.Builder(this).setTitle("来源与许可").setView(scroll).setPositiveButton("关闭", null).show();
                    } catch (Exception error) { Toast.makeText(this, "来源与许可请查看随包源码说明。", Toast.LENGTH_LONG).show(); }
                    break;
            }
        }).setNegativeButton("关闭", null).show();
    }

    private String replyNotificationLabel() {
        if (!this.prefs.getBoolean(PREF_REPLY_NOTIFICATIONS, false)) {
            return "关";
        }
        return this.replyNotifier != null && this.replyNotifier.permitted() ? "开" : "系统未允许";
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleReplyIntent(intent);
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !this.browserVisible) {
            reloadPrefs();
            if (!this.serverUrl.isEmpty()) enterBrowser();
        }
    }

    private void handleReplyIntent(Intent intent) {
        if (intent != null && ReplyNotifier.ACTION_OPEN_REPLY.equals(intent.getAction())) {
            if (!this.browserVisible && this.webView != null) enterBrowser();
            setIdleMode(IDLE_OFF);
            if (this.replyNotifier != null) this.replyNotifier.clear();
        }
    }

    private void showReplyNotificationDialog() {
        final boolean enabled = this.prefs.getBoolean(PREF_REPLY_NOTIFICATIONS, false);
        new AlertDialog.Builder(this)
                .setTitle("回复完成通知")
                .setMessage("在后台、锁屏或防烧屏挂机时，收到角色回复后提醒您。\n\n"
                        + "通知只显示回复完成提示，不显示角色名和聊天内容。\n\n"
                        + "如果开启了「后台暂停网页」，生成和提醒也可能延后。"
                        + "通知需要酒馆页面仍在运行，并允许系统通知权限。")
                .setPositiveButton(enabled ? "关闭" : "开启", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        boolean turnOn = !enabled;
                        prefs.edit().putBoolean(PREF_REPLY_NOTIFICATIONS, turnOn).apply();
                        if (!turnOn) {
                            replyNotifier.clear();
                        } else {
                            injectScripts(webView);
                            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(ReplyNotifier.PERMISSION)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                requestPermissions(new String[]{ReplyNotifier.PERMISSION}, REPLY_PERMISSION_REQUEST);
                            } else if (!replyNotifier.permitted()) {
                                Toast.makeText(MainActivity.this, "请在系统设置中允许回复通知", Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                })
                .setNeutralButton("系统通知设置", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                                    .putExtra("android.provider.extra.APP_PACKAGE", getPackageName()));
                        } catch (RuntimeException e) {
                            Toast.makeText(MainActivity.this, "请在系统设置中管理千机伞通知", Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REPLY_PERMISSION_REQUEST) {
            boolean granted = results.length > 0
                    && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, granted ? "回复通知已开启"
                    : "系统未允许通知，您可以稍后在系统设置中开启", Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- jsDelivr 加速 ----------------

    private String jsdAccelLabel() {
        if (this.prefs == null || !this.prefs.getBoolean(PREF_JSD_ACCEL, false)) {
            return "关";
        }
        return jsdActiveLine;
    }

    /** 首次启用要给风险确认；已启用则提供"重新探测/关闭"。 */
    private void showJsdAccelDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        boolean enabled = this.prefs.getBoolean(PREF_JSD_ACCEL, false);
        if (!enabled) {
            new AlertDialog.Builder(this)
                    .setTitle("启用 jsDelivr 加速？")
                    .setMessage("启用后，第三方扩展从 cdn.jsdelivr.net 拉取的 JS/CSS/字体等静态资源，"
                            + "会优先改从公益镜像 jsd.onmicrosoft.cn 获取。\n\n"
                            + "可能的风险：\n"
                            + "• 该镜像由第三方维护，可能随时关停、变慢或返回错误内容；\n"
                            + "• 无法保证每个文件与官方完全一致，理论上存在被篡改的风险；\n"
                            + "• 镜像方可以看到你请求了哪些前端资源（聊天内容不经过它）。\n\n"
                            + "已做的缓解：\n"
                            + "• 只对静态资源生效，API 与聊天数据不走镜像；\n"
                            + "• 镜像失败或变慢时自动回退官方；\n"
                            + "• 缓存仍按原始地址索引，切换线路不会污染缓存。\n\n"
                            + "以上风险由你自行承担。是否启用？")
                    .setPositiveButton("同意并启用", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            MainActivity.this.prefs.edit()
                                    .putBoolean(PREF_JSD_ACCEL, true).apply();
                            MainActivity.this.jsdActiveLine = "探测中";
                            probeJsdAccel();
                            Toast.makeText(MainActivity.this, "正在探测线路…", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        String detail = "官方 cdn.jsdelivr.net：" + (jsdOfficialMs > 0 ? jsdOfficialMs + " ms" : "未测通")
                + "\n镜像 jsd.onmicrosoft.cn：" + (jsdMirrorMs > 0 ? jsdMirrorMs + " ms" : "未测通")
                + "\n当前线路：" + jsdActiveLine;
        new AlertDialog.Builder(this)
                .setTitle("jsDelivr 加速")
                .setMessage(detail + "\n\n镜像只快 30% 以上时才会启用，否则走官方。")
                .setPositiveButton("重新探测", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MainActivity.this.jsdActiveLine = "探测中";
                        probeJsdAccel();
                    }
                })
                .setNeutralButton("关闭加速", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MainActivity.this.prefs.edit()
                                .putBoolean(PREF_JSD_ACCEL, false).apply();
                        if (MainActivity.this.cacheManager != null) {
                            MainActivity.this.cacheManager.setMirrorBase(null);
                        }
                        MainActivity.this.jsdActiveLine = "关";
                        Toast.makeText(MainActivity.this, "已关闭 jsDelivr 加速",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("返回", null)
                .show();
    }

    /**
     * 启动时探测两条线路（各一次 GET），镜像快 30% 以上才启用。
     * 探测在后台线程，未完成前 mirrorBase 为 null —— 请求照常走官方，不会卡首屏。
     */
    private void probeJsdAccel() {
        final CacheManager cm = this.cacheManager;
        if (cm == null) {
            return;
        }
        if (this.prefs == null || !this.prefs.getBoolean(PREF_JSD_ACCEL, false)) {
            cm.setMirrorBase(null);
            this.jsdActiveLine = "关";
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                long official = probeTtfb("https://" + CacheManager.JSD_HOST + JSD_PROBE_PATH);
                long mirror = probeTtfb(JSD_MIRROR_BASE + JSD_PROBE_PATH);
                jsdOfficialMs = official;
                jsdMirrorMs = mirror;
                boolean useMirror = mirror > 0
                        && (official <= 0 || mirror * 10L < official * 7L);
                cm.setMirrorBase(useMirror ? JSD_MIRROR_BASE : null);
                jsdActiveLine = useMirror ? "镜像" : (official > 0 ? "官方" : "关闭");
                PerfLog.i(TAG, "jsd probe: official=" + official + "ms mirror=" + mirror
                        + "ms -> " + jsdActiveLine);
            }
        }, "tk-jsd-probe").start();
    }

    /** 测一次 TTFB（毫秒）；非 200 或异常返回 -1。 */
    private static long probeTtfb(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestProperty("User-Agent", "TavernKeep-probe");
            long t0 = System.nanoTime();
            int code = conn.getResponseCode();
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            return code == 200 ? ms : -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 普通挂机的烧屏风险提示。
     *
     * <p>1fps 意味着画面每秒只刷新一次——远看像静止，而**静止画面恰恰是 OLED
     * 最容易留下残影的状态**（状态栏、固定悬浮球、聊天区边界都会累积）。用户
     * 很容易以为"降帧=省电=安全"，所以第一次选择时必须说清楚。</p>
     */
    private void showNormalIdleWarning() {
        new AlertDialog.Builder(this)
                .setTitle("普通挂机不防烧屏")
                .setMessage("普通挂机只是把帧率降到 1fps，画面仍然显示。\n\n"
                        + "画面长时间静止，恰恰是 OLED 最容易留下残影的状态"
                        + "（状态栏、固定按钮、聊天区边界都会累积）。\n\n"
                        + "短时间离开没问题；要长时间挂机，建议用「防烧屏挂机」——"
                        + "它会把屏幕变成纯黑，像素不发光，既省电也不烧屏。")
                .setPositiveButton("仍用普通挂机", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MainActivity.this.prefs.edit()
                                .putBoolean(PREF_NORMAL_IDLE_WARNED, true).apply();
                        setIdleMode(IDLE_NORMAL);
                        Toast.makeText(MainActivity.this, idleModeLabel(),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("改用防烧屏", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MainActivity.this.prefs.edit()
                                .putBoolean(PREF_NORMAL_IDLE_WARNED, true).apply();
                        setIdleMode(IDLE_BURNIN);
                        Toast.makeText(MainActivity.this, idleModeLabel(),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton("取消", null)
                .show();
    }

    private String idleModeLabel() {
        switch (idleMode()) {
            case IDLE_NORMAL:
                return "普通（1fps）";
            case IDLE_BURNIN:
                return "防烧屏（黑屏 1fps）";
            default:
                return "关";
        }
    }

    /**
     * 选择挂机模式。普通模式保持画面可见只锁 1fps；防烧屏模式额外套黑屏遮罩，
     * 需要上滑解除。两者帧率都是 1fps——页面每秒只重绘一帧，聊天生成仍正常进行。
     */
    private void showIdleModeDialog() {
        final int current = idleMode();
        String[] items = new String[]{
                (current == IDLE_OFF ? "✓ " : "") + "关闭（正常使用）",
                (current == IDLE_NORMAL ? "✓ " : "") + "普通挂机：画面保留，锁 1fps（不防烧屏）",
                (current == IDLE_BURNIN ? "✓ " : "") + "防烧屏挂机：黑屏零发光，锁 1fps"
        };
        new AlertDialog.Builder(this)
                .setTitle("挂机模式")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 1 && !MainActivity.this.prefs
                                .getBoolean(PREF_NORMAL_IDLE_WARNED, false)) {
                            // 第一次选普通挂机：讲清"静止画面反而更容易烧屏"
                            showNormalIdleWarning();
                            return;
                        }
                        int mode = which == 0 ? IDLE_OFF
                                : (which == 1 ? IDLE_NORMAL : IDLE_BURNIN);
                        setIdleMode(mode);
                        Toast.makeText(MainActivity.this, idleModeLabel(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 二级菜单：诊断、日志、网络排查。日常使用不需要进来。 */
    private void showDebugMenu() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        boolean monitorOn = this.prefs.getBoolean(PREF_PERF_MONITOR, false);
        boolean verbose = this.prefs.getBoolean(PREF_VERBOSE_LOG, false);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batteryWhitelisted = pm != null
                && pm.isIgnoringBatteryOptimizations(getPackageName());
        String[] items = new String[]{
                monitorOn ? "性能监控：开（点击关闭）" : "性能监控：关（点击开启）",
                verbose ? "详细日志：开（点击关闭）" : "详细日志：关（点击开启）",
                "查看性能报告",
                "导出性能日志",
                "查看运行日志",
                batteryWhitelisted ? "电池优化：已加入白名单（点击查看）"
                        : "电池优化：受限（点击加入白名单）"
        };
        new AlertDialog.Builder(this)
                .setTitle("调试与诊断")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i) {
                        onDebugMenuItemSelected(i);
                    }
                })
                .setNegativeButton("返回", null)
                .show();
    }

    private void onDebugMenuItemSelected(int i) {
        switch (i) {
            case 0:
                boolean nowMon = !this.prefs.getBoolean(PREF_PERF_MONITOR, false);
                this.prefs.edit().putBoolean(PREF_PERF_MONITOR, nowMon).apply();
                if (nowMon) {
                    startPerfMonitor();
                    injectScripts(this.webView);
                    Toast.makeText(this, "性能监控已开启，日志写入 Android/data/.../files/perf",
                            Toast.LENGTH_LONG).show();
                } else {
                    PerfMonitor.stop();
                    Toast.makeText(this, "性能监控已关闭", Toast.LENGTH_SHORT).show();
                }
                return;
            case 1:
                boolean nowVerbose = !this.prefs.getBoolean(PREF_VERBOSE_LOG, false);
                this.prefs.edit().putBoolean(PREF_VERBOSE_LOG, nowVerbose).apply();
                PerfLog.setVerbose(nowVerbose);
                PerfLog.i(TAG, "verbose log toggled: " + nowVerbose);
                Toast.makeText(this, nowVerbose
                                ? "详细日志已开启（记录生命周期/页面加载/逐请求事件）"
                                : "详细日志已关闭",
                        Toast.LENGTH_SHORT).show();
                return;
            case 2:
                showPerfReport();
                return;
            case 3:
                exportPerfLog();
                return;
            case 4:
                showLogViewer();
                return;
            case 5:
                openBatteryOptimizationSettings();
                return;
            default:
        }
    }

    // ---------------- APK 更新 ----------------

    private void startStartupUpdateCheck() {
        if(startupUpdateChecked)return;
        startupUpdateChecked=true;
        checkUpdates(null);
    }

    private void showStartupUpdateNotice() {
        if(!startupUpdateNoticePending||!activityResumed||isFinishing()||isDestroyed())return;
        startupUpdateNoticePending=false;
        if(homeController!=null)homeController.showUpdate(true,browserVisible);
    }

    /** A manual check joins the startup request, receiving its actual result. */
    private void checkUpdates(java.util.function.BiConsumer<String,String> completed) {
        if (updateDownloadCancel != null) {
            if (completed != null) {
                completed.accept(null, "正在下载更新，请稍候。");
            }
            return;
        }
        if (updateCheckWaiters == null) {
            updateCheckWaiters = new java.util.ArrayList<>();
        }
        if (completed != null) {
            updateCheckWaiters.add(completed);
        }
        if(updateChecking)return;
        updateChecking=true;
        if(homeController!=null)homeController.updateCheckChanged("checking");
        new Thread(() -> {
            UpdateManager.Release candidate=null;
            String failure=null;
            try { candidate=GitHubUpdateSource.check(BuildConfig.VERSION_CODE); }
            catch(Exception error) {
                PerfLog.w("AppUpdate","check failed type="+error.getClass().getSimpleName());
                failure=updateFailure(error);
            }
            final UpdateManager.Release release=candidate;
            final String error=failure;
            runOnUiThread(() -> {
                updateChecking=false;
                java.util.List<java.util.function.BiConsumer<String,String>> waiters=updateCheckWaiters;
                updateCheckWaiters=new java.util.ArrayList<>();
                if(updateUiDestroyed||isFinishing()||isDestroyed())return;
                if(homeController!=null)homeController.updateCheckChanged(error!=null?"unknown":release==null?"current":"available");
                if(release!=null){
                    offeredUpdate=release;pendingUpdate=null;pendingUpdateApk=null;
                    updateState("available","",0,0);
                    if(waiters.isEmpty()){startupUpdateNoticePending=true;showStartupUpdateNotice();}
                    else {startupUpdateNoticePending=false;if(homeController!=null)homeController.showUpdate(false,browserVisible);}
                }
                for(java.util.function.BiConsumer<String,String> waiter:waiters)
                    waiter.accept(error==null?(release==null?"当前没有可用的新版本。":"发现新版本 "+release.versionName):null,error);
            });
        },"qianjisan-update-check").start();
    }

    private String updateFailure(Exception error) {
        if(error instanceof org.json.JSONException)return "无法读取更新信息，请稍后重新检查。";
        if(error instanceof java.net.SocketTimeoutException)return "连接更新服务超时，请检查网络后重试。";
        if(error instanceof SecurityException)return "安装包或更新信息校验未通过，请重新检查更新。";
        String message=error.getMessage()==null?"":error.getMessage();
        if(message.startsWith("校验失败"))return "安装包下载校验失败，请重新下载。";
        if(message.startsWith("下载不完整"))return "安装包未下载完整，请检查网络后重试。";
        if(message.contains("更新目录")||message.contains("保存安装包"))return "无法保存安装包，请检查手机存储空间后重试。";
        if(error instanceof IllegalStateException && message.length()<100 && !message.contains("/"))return message;
        return "更新未完成，请检查网络和手机存储空间后重试。";
    }

    private void confirmUpdate(UpdateManager.Release release) {
        if(release.versionCode<=BuildConfig.VERSION_CODE)return;
        offeredUpdate=release;
        pendingUpdate=null;pendingUpdateApk=null;
        updateState("available","",0,0);
        if(homeController!=null)homeController.showUpdate(false,browserVisible);
    }

    private void updateState(String phase,String message,int percent,long downloaded) {
        if(homeController==null||updateUiDestroyed||isFinishing()||isDestroyed())return;
        try {
            JSONObject value=new JSONObject().put("phase",phase).put("message",message)
                    .put("percent",percent).put("downloaded",UpdateManager.formatSize(downloaded));
            if(offeredUpdate!=null)value.put("version",offeredUpdate.versionName)
                    .put("size",UpdateManager.formatSize(offeredUpdate.size)).put("notes",offeredUpdate.notes);
            homeController.updateChanged(value);
        }catch(org.json.JSONException ignored){}
    }

    private void appUpdateAction(String operation) {
        switch(operation) {
            case "dismiss":
                if(updateDownloadCancel!=null){updateDownloadCancel.set(true);updateState("cancelling","正在取消下载…",0,0);}
                if(homeController!=null)homeController.dismissUpdate();
                return;
            case "download":
                if(offeredUpdate==null)throw new IllegalStateException("请先检查更新。");
                if(updateDownloadCancel==null)startUpdateDownload(offeredUpdate);
                return;
            case "cancel":
                if(updateDownloadCancel!=null){updateDownloadCancel.set(true);updateState("cancelling","正在取消下载…",0,0);}
                return;
            case "install":
                if(pendingUpdate==null||pendingUpdateApk==null)throw new IllegalStateException("请先下载安装包。");
                requestUpdateInstall(pendingUpdate,pendingUpdateApk);return;
            case "permission":
                if(pendingUpdate==null||pendingUpdateApk==null)throw new IllegalStateException("请先下载安装包。");
                if(Build.VERSION.SDK_INT<26||UpdateManager.canInstall(this)){requestUpdateInstall(pendingUpdate,pendingUpdateApk);return;}
                if(updatePermissionOpening)return;
                try {
                    updatePermissionOpening=true;
                    Intent intent=new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:"+getPackageName()));
                    startActivityForResult(intent,UPDATE_INSTALL_REQUEST);
                } catch(Exception error) {
                    updatePermissionOpening=false;
                    updateState("permission","无法打开安装权限设置，请在系统应用设置中允许千机伞安装应用。",0,0);
                }
                return;
            default:throw new IllegalArgumentException("请选择更新操作。");
        }
    }

    private void startUpdateDownload(UpdateManager.Release release) {
        if(release.versionCode<=BuildConfig.VERSION_CODE||updateDownloadCancel!=null)return;
        java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean();
        updateDownloadCancel=cancel;
        updateState("downloading","",0,0);
        new Thread(()->{
            try {
                File apk=UpdateManager.download(this,release,(percent,done,total)->runOnUiThread(()->{
                    if(updateDownloadCancel==cancel&&!cancel.get())updateState("downloading","",percent,done);
                }),cancel);
                runOnUiThread(()->{
                    if(updateDownloadCancel!=cancel)return;
                    updateDownloadCancel=null;
                    if(cancel.get()){updateState("cancelled","下载已取消。",0,0);return;}
                    if(!updateUiDestroyed&&!isFinishing()&&!isDestroyed()){
                        pendingUpdate=release;pendingUpdateApk=apk;
                        requestUpdateInstall(release,apk);
                    }
                });
            } catch(Exception error) {
                PerfLog.i("AppUpdate",cancel.get()?"download cancelled":"download failed type="+error.getClass().getSimpleName());
                runOnUiThread(()->{
                    if(updateDownloadCancel!=cancel)return;
                    updateDownloadCancel=null;
                    updateState(cancel.get()?"cancelled":"error",cancel.get()?"下载已取消。":updateFailure(error),0,0);
                });
            }
        },"qianjisan-update-download").start();
    }

    private void requestUpdateInstall(UpdateManager.Release release,File apk) {
        if(Build.VERSION.SDK_INT<26 || UpdateManager.canInstall(this)){installApk(apk);return;}
        updateState("permission","请允许千机伞安装应用。返回后继续安装，已下载的安装包会保留。",0,0);
    }

    private void installApk(File apk) {
        updateState("ready","安装包已下载，按系统提示完成更新。",100,offeredUpdate==null?0:offeredUpdate.size);
        if(!UpdateManager.install(this,apk))updateState("ready","无法打开安装器，请检查手机的应用安装权限后重试。",100,0);
    }

    /** 下载走独立线程，边下边写盘，不再把整个文件读进内存（聊天记录导出可能几十 MB）。 */
    private void downloadToLocal(final String url, final String contentDisposition,
                                 final String mimeType) {
        if (url == null) return;
        if (url.regionMatches(true, 0, "blob:", 0, 5) || url.regionMatches(true, 0, "data:", 0, 5)) {
            savePageDownload(url, mimeType);
            return;
        }
        final String requestUrl = UrlKit.normalizeResourceUrl(url);
        if (isDisallowedHttp(requestUrl)) {
            Toast.makeText(this, SERVER_URL_HELP, Toast.LENGTH_LONG).show();
            return;
        }
        final String cookie = sameServerOrigin(requestUrl)
                ? CookieManager.getInstance().getCookie(requestUrl) : null;
        new Thread(new Runnable() {
            @Override
            public void run() {
                InputStream in = null;
                try {
                    PerfLog.i(TAG, "download start: " + TextKit.shortUrl(url));
                    if (isDisallowedHttp(requestUrl)) throw new IOException(SERVER_URL_HELP);
                    in = MainActivity.this.cacheManager.fetchDownload(requestUrl, MainActivity.this.userAgent,
                            MainActivity.this.authUser, MainActivity.this.authPass, cookie, networkSettings::allows);
                    final String name = TextKit.guessFileName(url, contentDisposition, mimeType);
                    saveStreamToDownloads(name, mimeType, in);
                    PerfLog.i(TAG, "download done: " + name);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MainActivity.this, "已保存到下载/SillyTavern：" + name,
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    PerfLog.w(TAG, "download failed: " + e.getMessage() + " url=" + TextKit.shortUrl(url));
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MainActivity.this, "下载失败：" + e.getMessage(),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } finally {
                    closeQuietly(in);
                }
            }
        }).start();
    }

    private void savePageDownload(String url, String mimeType) {
        WebView page = this.webView;
        if (page == null) return;
        String token = bridgeSession.tokenFor(page.getUrl(), this.serverUrl);
        if (!isTrustedPage(token) || !token.equals(this.committedDocumentToken)) {
            Toast.makeText(this, "当前页面无法保存文件", Toast.LENGTH_SHORT).show();
            return;
        }
        if (url.regionMatches(true, 0, "data:", 0, 5)) {
            new Thread(() -> {
                try {
                    int comma = url.indexOf(',');
                    if (comma < 0) throw new IOException("data URL 缺少内容");
                    if (url.length() - comma - 1 > MAX_BLOB_BASE64_CHARS) {
                        throw new IOException("文件过大");
                    }
                    String meta = url.substring(5, comma);
                    String mime = meta.split(";", 2)[0].trim();
                    if (mime.isEmpty()) mime = mimeType == null ? "application/octet-stream" : mimeType;
                    boolean encoded = meta.toLowerCase(Locale.ROOT).endsWith(";base64");
                    byte[] bytes = android.webkit.URLUtil.decode(url.substring(comma + 1).getBytes(StandardCharsets.UTF_8));
                    if (encoded) bytes = Base64.decode(bytes, Base64.DEFAULT);
                    saveExport(TextKit.exportName("", mime), mime, bytes);
                } catch (Exception error) {
                    exportMessage("保存失败：" + error.getMessage());
                }
            }, "qianjisan-data-download").start();
            return;
        }
        if (saveFileScript.isEmpty()) {
            exportMessage("保存失败：无法读取页面文件");
            return;
        }
        StringBuilder js = pageScript().append("savePageFile(").append(TextKit.jsQuote(url))
                .append(",'',").append(TextKit.jsQuote(mimeType))
                .append(");})(window.TavernKeep,'").append(token).append("');");
        page.evaluateJavascript(js.toString(), null);
    }

    private void exportMessage(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    private void saveExport(String name, String mime, byte[] data) throws IOException {
        if (data.length > MAX_BLOB_BASE64_CHARS / 4 * 3) throw new IOException("文件超过 48 MB 上限");
        saveStreamToDownloads(name, mime, new ByteArrayInputStream(data));
        exportMessage("已保存到下载/SillyTavern：" + name);
    }

    void saveBlobToLocal(final String name, final String mimeType, final String base64) {
        if (base64 == null || base64.isEmpty()) {
            exportMessage(base64 == null ? "保存失败：无法读取页面文件" : "保存失败：文件内容为空");
            return;
        }
        if (base64.length() > MAX_BLOB_BASE64_CHARS) {
            exportMessage("保存失败：文件超过 48 MB 上限");
            return;
        }
        new Thread(() -> {
            try {
                saveExport(TextKit.exportName(name, mimeType), mimeType, Base64.decode(base64, Base64.DEFAULT));
            } catch (Exception error) {
                exportMessage("保存失败：" + error.getMessage());
            }
        }, "qianjisan-blob-download").start();
    }

    /** 流式写入下载目录，常量级内存占用。 */
    private void saveStreamToDownloads(String name, String mime, InputStream in)
            throws IOException {
        // 入口统一消毒：name 既可能来自 JS 的 a.download（saveBlobToLocal），
        // 也可能来自服务器的 Content-Disposition（downloadToLocal → guessFileName），
        // 后者是攻击者可控的。两个写入分支（MediaStore / 公开目录）都必须用消毒后的名字，
        // 否则 _display_name 会被塞进原始恶意串（路径穿越、超长、非法字符）。
        name = TextKit.sanitizeFileName(name);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put("_display_name", name);
            values.put("mime_type", mime == null ? "application/octet-stream" : mime);
            values.put("relative_path", Environment.DIRECTORY_DOWNLOADS + "/SillyTavern");
            values.put("is_pending", Integer.valueOf(1));
            Uri uri = getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("无法创建下载文件");
            }
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) {
                throw new IOException("无法打开输出流");
            }
            try {
                copy(in, os);
                os.flush();
            } finally {
                closeQuietly(os);
            }
            values.clear();
            values.put("is_pending", Integer.valueOf(0));
            getContentResolver().update(uri, values, null, null);
            return;
        }
        // 低版本走公开下载目录；name 已在入口消毒过，拼出来的路径一定在 dir 之内
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "SillyTavern");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建目录");
        }
        FileOutputStream fos = new FileOutputStream(new File(dir, name));
        try {
            copy(in, fos);
            fos.flush();
        } finally {
            closeQuietly(fos);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
    }

    private static void closeQuietly(Closeable c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (IOException ignored) {
        }
    }


    /**
     * 启动时异步预解析服务器域名：与 WebView 初始化并行。
     * 首个请求不必再等 DNS（国内递归解析偶尔要几百毫秒到数秒），
     * 同时把解析耗时写进日志——启动慢时能直接看出是不是 DNS 的锅。
     */
    private void warmUpDns(final String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String host = new java.net.URL(url).getHost();
                    long t0 = System.nanoTime();
                    java.net.InetAddress[] addrs = java.net.InetAddress.getAllByName(host);
                    long ms = (System.nanoTime() - t0) / 1_000_000L;
                    PerfLog.i(TAG, "dns warmup " + host + " -> "
                            + (addrs == null ? 0 : addrs.length) + " addrs in " + ms + "ms");
                } catch (Exception e) {
                    PerfLog.w(TAG, "dns warmup failed: " + e.getMessage());
                }
            }
        }, "tk-dns").start();
    }



    public static class WebAppInterface {
        private final MainActivity activity;

        WebAppInterface(MainActivity mainActivity) {
            this.activity = mainActivity;
        }

        @JavascriptInterface
        public void saveBlob(String token, String name, String mime, String base64) {
            MainActivity mainActivity = this.activity;
            if (mainActivity == null) {
                return;
            }
            if (!mainActivity.isTrustedPage(token)) {
                PerfLog.w("TavernKeep", "saveBlob rejected: untrusted page "
                        + TextKit.shortUrl(mainActivity.lastMainUrl));
                return;
            }
            mainActivity.saveBlobToLocal(name, mime, base64);
        }

        @JavascriptInterface
        public void noteNetActivity(String token) {
            if (activity != null) activity.acquireNetWakeLock(token);
        }

        @JavascriptInterface
        public void netIdle(String token) {
            if (activity != null && activity.isTrustedPage(token)) activity.releaseNetWakeLock();
        }

        @JavascriptInterface
        public void replyReady(final String token, final String event) {
            final MainActivity current = this.activity;
            if (current == null || !current.isTrustedPage(token)) {
                return;
            }
            current.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    // 跨线程投递后再次检查；导航、退出或修改服务器会使旧凭证失效。
                    if (!current.isDestroyed() && current.isTrustedPage(token)
                            && current.replyNotifier != null) {
                        current.replyNotifier.replyReady(event,
                                current.prefs.getBoolean(PREF_REPLY_NOTIFICATIONS, false),
                                current.activityResumed, current.isBurnInIdle());
                    }
                }
            });
        }

        @JavascriptInterface
        public void themeColor(final String token, final String tint, final String text) {
            final MainActivity current = this.activity;
            if (current == null || !current.isTrustedPage(token) || tint == null || text == null
                    || (!tint.isEmpty() && SystemBars.parseColor(tint) == null)
                    || (!text.isEmpty() && SystemBars.parseColor(text) == null)) return;
            final WebView source = current.webView;
            current.runOnUiThread(() -> {
                if (source == null || source != current.webView || current.updateUiDestroyed
                        || current.isDestroyed() || !current.isTrustedPage(token)) return;
                current.wineThemeTint = tint;
                current.wineThemeText = text;
                current.applySystemBars();
            });
        }

        @JavascriptInterface
        public void themesReady(final String token) {
            final MainActivity current = this.activity;
            if (current == null || !current.isTrustedPage(token)) return;
            final WebView source = current.webView;
            current.runOnUiThread(() -> {
                if (source == null || source != current.webView || current.updateUiDestroyed
                        || current.isDestroyed() || !current.isTrustedPage(token)) return;
                if (current.homeController != null) current.homeController.themesReady();
            });
        }
    }

    /**
     * JS 接口校验：主文档必须与服务器同源，并持有本次导航生成的凭证。
     *
     * <p>普通网页导航已经由 {@code shouldOverrideUrlLoading} 挡在系统浏览器里，
     * 跨域 iframe 即使拿到原生对象，也无法取得主文档闭包中的凭证。</p>
     */
    private boolean isTrustedPage(String token) {
        return networkSettings.allows(this.serverUrl)
                && this.bridgeSession.accepts(token, this.lastMainUrl, this.serverUrl);
    }

    /* 按需唤醒：有网络请求时短暂持有 CPU 唤醒锁，空闲即放，让系统深度休眠省电。
       锁的剩余时间还很长时不再反复 release/acquire，减少系统调用抖动。 */
    private synchronized void acquireNetWakeLock(String token) {
        if (safeMode || this.webView == null || !isTrustedPage(token)
                || this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)) return;
        try {
            if (this.netWakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm == null) {
                    return;
                }
                this.netWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "tavernkeep:net_wake");
                this.netWakeLock.setReferenceCounted(false);
            }
            long now = SystemClock.elapsedRealtime();
            if (this.netWakeLock.isHeld() && this.netWakeLockExpiry - now > NET_WAKELOCK_RENEW_MS) {
                return;
            }
            if (this.netWakeLock.isHeld()) {
                this.netWakeLock.release();
            }
            this.netWakeLock.acquire(NET_WAKELOCK_MS);
            this.netWakeLockExpiry = now + NET_WAKELOCK_MS;
            PerfLog.d(TAG, "net wake lock acquired/renewed 300s");
        } catch (Exception unused) {
        }
    }

    private void releaseNetWakeLock() {
        synchronized (this) {
            if (this.netWakeLock != null && this.netWakeLock.isHeld()) {
                try {
                    this.netWakeLock.release();
                    PerfLog.d(TAG, "net wake lock released");
                } catch (Exception ignored) {
                }
            }
            this.netWakeLockExpiry = 0L;
        }
    }

    @Override
    protected void onActivityResult(int i, int i2, Intent intent) {
        if(i==UPDATE_INSTALL_REQUEST) {
            updatePermissionOpening=false;
            if(updateUiDestroyed||isFinishing()||isDestroyed())return;
            UpdateManager.Release release=pendingUpdate;File apk=pendingUpdateApk;
            if(release!=null && apk!=null) {
                if(UpdateManager.canInstall(this))installApk(apk);
                else updateState("permission","安装权限未开启。允许后可继续安装，安装包已保留。",0,0);
            }
            return;
        }
        if (i == LOG_EXPORT_REQUEST || i == TEXT_LOG_EXPORT_REQUEST) {
            if (i2 == RESULT_OK && intent != null && intent.getData() != null) {
                saveDiagnosticFile(intent.getData(), i == LOG_EXPORT_REQUEST);
            }
            return;
        }
        if (i == IMAGE_PICK_REQUEST) {
            if (i2 == RESULT_OK && intent != null && intent.getData() != null) {
                Uri uri = intent.getData(); String target = this.imageTarget;
                new Thread(() -> {
                    try {
                        this.appearance.saveImage(uri, target);
                        runOnUiThread(() -> {
                            try {
                                if (target.equals("shortcut")) this.appearance.pinShortcut();
                                this.homeController.stateChanged(); applyPageSettings();
                            } catch (Exception error) { Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show(); }
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> Toast.makeText(this, target.equals("loading") ? "GIF 保存失败，请检查文件和手机存储空间后重试。" : "图片保存失败，请重新选择图片。", Toast.LENGTH_LONG).show());
                    }
                }, "bainiao-image").start();
            }
            return;
        }
        if (i == FILE_CHOOSER_REQUEST) {
            if (this.filePathCallback == null) {
                return;
            }
            Uri[] uriArr = null;
            if (i2 == RESULT_OK && intent != null) {
                if (intent.getClipData() != null) {
                    int itemCount = intent.getClipData().getItemCount();
                    uriArr = new Uri[itemCount];
                    for (int i3 = 0; i3 < itemCount; i3++) {
                        uriArr[i3] = intent.getClipData().getItemAt(i3).getUri();
                    }
                } else if (intent.getData() != null) {
                    uriArr = new Uri[]{intent.getData()};
                }
            }
            this.filePathCallback.onReceiveValue(uriArr);
            this.filePathCallback = null;
            return;
        }
        super.onActivityResult(i, i2, intent);
    }

    private void showCustomView(View view, WebChromeClient.CustomViewCallback callback) {
        if (this.customView != null) {
            callback.onCustomViewHidden();
            return;
        }
        this.customView = view;
        this.customViewCallback = callback;
        Window window = getWindow();
        applySystemBars();
        window.addContentView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void hideCustomView() {
        View view = this.customView;
        if (view == null) {
            return;
        }
        ViewGroup parent = (ViewGroup) view.getParent();
        if (parent != null) {
            parent.removeView(view);
        }
        this.customView = null;
        WebChromeClient.CustomViewCallback callback = this.customViewCallback;
        this.customViewCallback = null;
        if (callback != null) {
            callback.onCustomViewHidden();
        }
        applySystemBars();
    }

    private void startKeepAliveService() {
        if (safeMode) return;
        if (this.keepAliveStarted || this.webView == null || this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false)) return;
        this.keepAliveStarted = true;
        Intent intent = new Intent(this, KeepAliveService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    /** 开启性能监控：启动采样 + 注册 JS 探针 + 立即播种一次探针脚本。 */
    private void startPerfMonitor() {
        if (safeMode) return;
        PerfMonitor.setJsProbe(makeJsProbe());
        PerfMonitor.start(this);
        WebView wv = this.webView;
        if (wv != null) {
            wv.evaluateJavascript(PERF_PROBE_SEED, null);
        }
    }

    /**
     * JS 探针：由 PerfMonitor 的采样线程调用。
     * evaluateJavascript 必须经 UI 线程发起（回值回调也在 UI 线程），
     * 因此这里 post 到主线程执行、由采样线程用 latch 等待，避免死锁；400ms 超时兜底。
     */
    private PerfMonitor.JsProbe makeJsProbe() {
        return new PerfMonitor.JsProbe() {
            @Override
            public String probe() {
                WebView wv = MainActivity.this.webView;
                Handler h = MainActivity.this.handler;
                if (wv == null || h == null) {
                    return null;
                }
                final CountDownLatch latch = new CountDownLatch(1);
                final String[] out = new String[1];
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            wv.evaluateJavascript(PERF_PROBE_JS,
                                    new ValueCallback<String>() {
                                        @Override
                                        public void onReceiveValue(String value) {
                                            out[0] = value;
                                            latch.countDown();
                                        }
                                    });
                        } catch (Exception e) {
                            latch.countDown();
                        }
                    }
                });
                try {
                    if (!latch.await(400L, TimeUnit.MILLISECONDS)) {
                        return null;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
                return out[0];
            }
        };
    }

    private void showPerfReport() {
        final String report = PerfMonitor.report();
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setText(report);
        tv.setTextSize(12f);
        int pad = (int) (getResources().getDisplayMetrics().density * 12f);
        tv.setPadding(pad, pad, pad, pad);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("性能报告")
                .setView(sv)
                .setPositiveButton("导出日志", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        exportPerfLog();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    /** 应用内查看日志尾部（最近 32KB），不必导出到文件再找工具看。 */
    private void showLogViewer() {
        String text = PerfLog.tail(32 * 1024);
        if (text.isEmpty()) {
            Toast.makeText(this, "暂无日志", Toast.LENGTH_SHORT).show();
            return;
        }
        final ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(10f);
        int pad = (int) (getResources().getDisplayMetrics().density * 8f);
        tv.setPadding(pad, pad, pad, pad);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("运行日志（尾部 " + (text.length() / 1024) + " KB）")
                .setView(sv)
                .setPositiveButton("导出", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        exportPerfLog();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
        // 打开就停在最新的一条
        sv.post(new Runnable() {
            @Override
            public void run() {
                sv.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /** Save through the system picker on every supported Android version. */
    private void exportPerfLog() { launchDiagnosticPicker(true); }

    private void launchDiagnosticPicker(boolean zip) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date());
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(zip ? "application/zip" : "text/plain")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE, "qianjisan-logs-" + stamp + (zip ? ".zip" : ".txt"));
        try {
            startActivityForResult(save, zip ? LOG_EXPORT_REQUEST : TEXT_LOG_EXPORT_REQUEST);
        } catch (Exception error) {
            Toast.makeText(this, "无法打开系统文件选择器", Toast.LENGTH_LONG).show();
        }
    }

    private void saveDiagnosticFile(Uri target, boolean zip) {
        new Thread(() -> {
            File archive = null;
            try {
                PerfLog.flushAndWait();
                java.util.List<File> sources = PerfLog.logFiles();
                sources.addAll(CrashReporter.recentCrashFiles(this, 5));
                if (sources.isEmpty()) throw new IOException("暂无可导出的诊断");
                if (zip) {
                    try {
                        archive = LogBundle.build(getCacheDir(), sources, CrashReporter.metadata());
                    } catch (IOException error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            new AlertDialog.Builder(this).setTitle("ZIP 打包失败")
                                    .setMessage("可以改为导出一份包含可读日志的文本文件。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton("选位置", (dialog, which) -> launchDiagnosticPicker(false)).show();
                        });
                        return;
                    }
                }
                try (OutputStream output = getContentResolver().openOutputStream(target)) {
                    if (output == null) throw new IOException("无法打开保存位置");
                    if (archive != null) {
                        try (InputStream input = new FileInputStream(archive)) { copy(input, output); }
                    } else {
                        writeDiagnosticText(sources, output);
                    }
                }
                runOnUiThread(() -> Toast.makeText(this, "诊断已保存", Toast.LENGTH_LONG).show());
            } catch (IOException | InterruptedException error) {
                runOnUiThread(() -> Toast.makeText(this, "诊断保存失败：" + error.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                if (archive != null) archive.delete();
            }
        }, "qianjisan-log-export").start();
    }

    private void writeDiagnosticText(java.util.List<File> sources, OutputStream output) throws IOException {
        output.write(CrashReporter.metadata().getBytes(StandardCharsets.UTF_8));
        int copied = 0;
        long remaining = 32L * 1024 * 1024;
        byte[] buffer = new byte[16 * 1024];
        for (File file : sources) {
            try (InputStream input = new FileInputStream(file)) {
                output.write(("\n--- " + file.getName() + " ---\n").getBytes(StandardCharsets.UTF_8));
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    remaining -= read;
                    if (remaining < 0) throw new IOException("日志总量超过 32 MB");
                    output.write(buffer, 0, read);
                }
                copied++;
            } catch (java.io.FileNotFoundException rotated) {
                // The runtime logger may rotate a file while the archive is being saved.
            }
        }
        if (copied == 0) throw new IOException("暂无可导出的诊断");
    }

    @Override
    public void onBackPressed() {
        handleBackKey();
    }

    /** 系统处理输入法后，退出全屏视频或返回本地首页；本地子页先回首页。 */
    private void handleBackKey() {
        if (this.externalPage != null) {
            closeExternalPage();
            return;
        }
        if (this.customView != null) {
            hideCustomView();
            return;
        }
        if(this.homeController!=null&&this.homeController.updateOverlayOpen()){this.homeController.back(()->appUpdateAction("dismiss"));return;}
        WebView wv = this.webView;
        if (wv != null && this.browserVisible) showHome();
        else if (this.homeController != null) this.homeController.back(this::finish);
    }

    /**
     * 屏幕配置变化（旋转、折叠屏展开、深色模式、字体缩放）的兜底。
     *
     * <p>manifest 里把这些变化声明成自己处理（configChanges），Activity 不重建、
     * WebView 不重载，正在聊的页面状态得以保留。这里只做必要的刷新：
     * 重算上滑解锁阈值（随屏高变化）、重新应用帧率（旋转后刷新率可能变）。
     * 开启主题联动时传递原生日夜模式，由宿主主题入口应用已选主题。</p>
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        getTheme().applyStyle(R.style.Theme_Bainiao, true);
        applySystemBars();
        if (this.homeController != null) this.homeController.stateChanged();
        PerfLog.d(TAG, "onConfigurationChanged: orientation=" + newConfig.orientation
                + ", uiMode=" + Integer.toHexString(newConfig.uiMode));
        injectThemeLinkage(this.webView, false);
        recalcIdleUnlockDistance();
        try {
            if (this.webView != null && this.browserVisible) applyFrameRateLimit(effectiveFrameRate());
            else if (!this.browserVisible) resetWindowRefreshRate();
        } catch (Exception e) {
            PerfLog.w(TAG, "applyFrameRateLimit on config change failed: " + e);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        this.activityStopped = false;
        PerfLog.i("RemoteWindow", "onStart pendingRecovery=" + this.pendingWebViewRecovery);
        // 后台期间渲染进程被系统回收/崩溃：旧实例已在 onRenderProcessGone 里销毁，
        // 这里回前台后重建 WebView 并重新加载服务器地址。
        if (this.pendingWebViewRecovery && this.browserVisible) {
            this.pendingWebViewRecovery = false;
            WebView dead = this.webView;
            if (dead != null) {
                ViewGroup parent = (ViewGroup) dead.getParent();
                if (parent != null) {
                    parent.removeView(dead);
                }
            }
            createWebView();
            return;
        }
        WebView wv = this.webView;
        if (wv == null) {
            return;
        }
        // 回到前台：恢复绘制
        wv.setVisibility(this.browserVisible && !isBurnInIdle() ? View.VISIBLE : View.INVISIBLE);
        applyBackgroundExecutionPolicy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        PerfLog.i("RemoteWindow", "onPause");
        if (this.customView != null) {
            hideCustomView();
        }
        // 此处仅同步执行策略，不重复注入下载、加载动画等完整页面脚本。
        this.activityResumed = false;
        if(this.homeController!=null)this.homeController.visibilityChanged(false);
        applyBackgroundExecutionPolicy();
        if (this.idleController != null) this.idleController.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PerfLog.i("RemoteWindow", "onResume");
        this.activityResumed = true;
        this.activityStopped = false;
        applySystemBars();
        if (this.homeController != null) {this.homeController.visibilityChanged(!this.browserVisible);this.homeController.stateChanged();}
        showStartupUpdateNotice();
        if(this.homeController!=null)this.homeController.resumeUpdatePresentation();
        if (this.replyNotifier != null && !isBurnInIdle() && this.replyNotifier.screenAvailable()) {
            this.replyNotifier.clear();
        }
        WebView wv = this.webView;
        if (wv != null) {
            // 挂机中回前台：WebView 保持不可见，只显示黑屏遮罩
            wv.setVisibility(this.browserVisible && isBurnInIdle() ? View.INVISIBLE
                    : this.browserVisible ? View.VISIBLE : View.INVISIBLE);
            applyBackgroundExecutionPolicy();
            if (this.browserVisible) {
                injectScripts(wv);
                applyIdleMode(idleMode());
            }
        }
    }

    /** 系统隐藏 Activity 窗口时，保活中的酒馆不再额外切换网页的可见性。
     * 本地首页和防烧屏遮罩仍由各自的页面逻辑隐藏酒馆。 */
    @Override
    protected void onStop() {
        super.onStop();
        this.activityStopped = true;
        WebView wv = this.webView;
        if (wv != null && (safeMode || this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false))) {
            wv.setVisibility(View.INVISIBLE);
        }
        applyBackgroundExecutionPolicy();
        PerfLog.i("RemoteWindow", "onStop pauseBg=" + this.prefs.getBoolean(PREF_PAUSE_IN_BACKGROUND, false));
    }

    /** 系统内存压力分级回调：配合 jsHeap 一起看，能提前发现被 LMK 杀的征兆。 */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        PerfLog.w(TAG, "onTrimMemory level=" + level
                + ", javaHeap=" + (Runtime.getRuntime().totalMemory()
                - Runtime.getRuntime().freeMemory()) / 1048576L + "MB");
    }

    /** The remote page owns heartbeat, overlays, downloads, wake lock and its keepalive service. */
    private void closeBrowser() {
        closeExternalPage();
        hideLoadFailure();
        this.pendingWebViewRecovery = false;
        this.checkDeliveryOnReturn = false;
        this.pendingHeartbeatAt = this.lastHeartbeatAt = 0;
        resetAuthenticationRetryWindow();
        this.bridgeSession.clear();
        if (this.customView != null) hideCustomView();
        if (this.appearance != null) this.appearance.hideOverlay();
        if (this.idleController != null) { this.idleController.dispose(); this.idleController = null; }
        PerfMonitor.stop();
        if (this.handler != null) this.handler.removeCallbacks(this.heartbeatRunnable);
        releaseNetWakeLock();
        stopPageService();
        if (this.filePathCallback != null) { this.filePathCallback.onReceiveValue(null); this.filePathCallback = null; }
        WebView current = this.webView;
        this.webView = null;
        this.browserVisible = false;
        this.wineThemeTint = EMPTY;
        this.wineThemeText = EMPTY;
        if (current != null) {
            if (current instanceof KeepAliveWebView) ((KeepAliveWebView) current).setKeepAliveEnabled(false);
            current.resumeTimers();
            current.setDownloadListener(null);
            current.removeJavascriptInterface("TavernKeep");
            current.stopLoading();
            if (current.getParent() instanceof ViewGroup) ((ViewGroup) current.getParent()).removeView(current);
            current.destroy();
            CookieManager.getInstance().flush();
            PerfLog.i("Browser", "closed; heartbeat/service/wakelock released; Cookie and HTTP cache retained");
        }
        removeBrowserContainer();
        this.webViewPaused = false;
        this.webViewTimersPaused = false;
        applyKeepScreenOn(false);
        applyFrameRateLimit(0);
        applySystemBars();
    }

    @Override
    protected void onDestroy() {
        updateUiDestroyed=true;
        startupUpdateNoticePending=false;
        if(updateDownloadCancel!=null)updateDownloadCancel.set(true);
        if(homeController!=null)homeController.dismissUpdate();
        closeBrowser();
        if (this.homeController != null) this.homeController.dispose();
        if (this.idleController != null) { this.idleController.dispose(); this.idleController = null; }
        if (this.cacheManager != null) { this.cacheManager.shutdown(); this.cacheManager = null; }
        this.handler = null;
        PerfLog.i(TAG, "onDestroy");
        super.onDestroy();
    }
}

package app.pu94x.ksuwebuipin;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Hosts a single KernelSU module's webroot with the standard ksu JS bridge. */
public final class WebUIActivity extends Activity {

    static final String EXTRA_MODULE_ID = "id";
    static final String EXTRA_MODULE_NAME = "name";
    private static final String ORIGIN_HOST = "mui.kernelsu.org";
    private static final int MAX_STDERR_CHARS = 64 * 1024;
    private static final int EXIT_DISABLED = 64;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Set<Process> processes = ConcurrentHashMap.newKeySet();
    private volatile WebView webView;
    private String moduleId;
    private String moduleDir;
    private String webRoot;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        moduleId = getIntent().getStringExtra(EXTRA_MODULE_ID);
        if (moduleId == null || moduleId.isEmpty() || moduleId.contains("/") || moduleId.equals(".") || moduleId.contains("..")) {
            finish();
            return;
        }
        String moduleName = getIntent().getStringExtra(EXTRA_MODULE_NAME);
        if (moduleName == null || moduleName.isEmpty()) {
            moduleName = moduleId;
        }
        setTaskDescription(new ActivityManager.TaskDescription.Builder().setLabel(moduleName).build());

        moduleDir = "/data/adb/modules/" + moduleId;
        webRoot = moduleDir + "/webroot";

        ThemeTokens t = ThemeTokens.of(this);
        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(t.surface);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var sys = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return WindowInsets.CONSUMED;
        });

        webView = new WebView(this);
        webView.setBackgroundColor(t.surface);
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        webView.addJavascriptInterface(new KsuBridge(), "ksu");
        Shapes.Loader loader = new Shapes.Loader(this, t);
        root.addView(loader, new FrameLayout.LayoutParams(
                ThemeTokens.dp(this, 64), ThemeTokens.dp(this, 64), android.view.Gravity.CENTER));
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!request.isForMainFrame()
                        || ("https".equals(uri.getScheme()) && ORIGIN_HOST.equals(uri.getHost()))) {
                    return false;
                }
                // Remote pages must never get the root bridge; hand tapped links to the browser.
                if (request.hasGesture()) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri)
                                .addCategory(Intent.CATEGORY_BROWSABLE));
                    } catch (Exception e) {
                        Toast.makeText(WebUIActivity.this, "No app can open this link",
                                Toast.LENGTH_SHORT).show();
                    }
                }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!ORIGIN_HOST.equals(uri.getHost())) {
                    return null;
                }
                return serveWebrootFile(uri.getPath());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                loader.animate().alpha(0f).setDuration(200)
                        .withEndAction(() -> loader.setVisibility(android.view.View.GONE))
                        .start();
                syncSystemBarsWithWebUI(root, view);
                root.postDelayed(() -> syncSystemBarsWithWebUI(root, view), 200);
                root.postDelayed(() -> syncSystemBarsWithWebUI(root, view), 700);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (!isFinishing()) {
                    Toast.makeText(WebUIActivity.this, "WebView renderer stopped", Toast.LENGTH_SHORT).show();
                    finish();
                }
                return true;
            }
        });

        setContentView(root);
        applySystemBarAppearance(t.isDark);
        root.requestApplyInsets();
        webView.loadUrl("https://" + ORIGIN_HOST + "/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Shortcuts pinned by older versions share one task, so switch modules in place.
        String id = intent.getStringExtra(EXTRA_MODULE_ID);
        if (id != null && !id.equals(moduleId)) {
            setIntent(intent);
            recreate();
        }
    }

    /** Launch intent with a per-module data URI, giving every module its own task. */
    static Intent launchIntent(android.content.Context ctx, String id, String name) {
        return new Intent(ctx, WebUIActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.fromParts("ksuwebui", id, null))
                .putExtra(EXTRA_MODULE_ID, id)
                .putExtra(EXTRA_MODULE_NAME, name);
    }

    private void syncSystemBarsWithWebUI(FrameLayout root, WebView view) {
        if (isFinishing() || isDestroyed() || webView == null) {
            return;
        }
        String js = "(function(){"
                + "function parse(c){"
                + "if(!c)return null;"
                + "var m=c.match(/rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)(?:\\s*,\\s*([\\d.]+))?\\s*\\)/i);"
                + "if(m){var a=m[4]!==undefined?parseFloat(m[4]):1;if(a<0.1)return null;return [parseInt(m[1]),parseInt(m[2]),parseInt(m[3])];}"
                + "var h=c.trim().match(/^#([0-9a-f]{3}|[0-9a-f]{6})$/i);"
                + "if(h){var s=h[1];if(s.length===3)s=s[0]+s[0]+s[1]+s[1]+s[2]+s[2];"
                + "return [parseInt(s.slice(0,2),16),parseInt(s.slice(2,4),16),parseInt(s.slice(4,6),16)];}"
                + "return null;"
                + "}"
                + "var meta=document.querySelector('meta[name=\"theme-color\"]');"
                + "var c=meta?parse(meta.getAttribute('content')):null;"
                + "if(!c&&document.body)c=parse(getComputedStyle(document.body).backgroundColor);"
                + "if(!c&&document.documentElement)c=parse(getComputedStyle(document.documentElement).backgroundColor);"
                + "if(!c){var els=document.querySelectorAll('body > *');for(var i=0;i<els.length;i++){c=parse(getComputedStyle(els[i]).backgroundColor);if(c)break;}}"
                + "return c?c.join(','):'';"
                + "})();";
        view.evaluateJavascript(js, value -> {
            if (isFinishing() || isDestroyed() || value == null) {
                return;
            }
            String clean = value.replace("\"", "").trim();
            if (clean.isEmpty()) {
                return;
            }
            String[] parts = clean.split(",");
            if (parts.length != 3) {
                return;
            }
            try {
                int r = Integer.parseInt(parts[0]);
                int g = Integer.parseInt(parts[1]);
                int b = Integer.parseInt(parts[2]);
                int bgColor = Color.rgb(r, g, b);
                root.setBackgroundColor(bgColor);
                view.setBackgroundColor(bgColor);
                double lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
                applySystemBarAppearance(lum <= 0.5);
            } catch (NumberFormatException ignored) {
            }
        });
    }

    private void applySystemBarAppearance(boolean darkBg) {
        WindowInsetsController ctrl = getWindow().getInsetsController();
        if (ctrl != null) {
            int lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ctrl.setSystemBarsAppearance(darkBg ? 0 : lightFlags, lightFlags);
        }
    }

    @Override
    public void onBackPressed() {
        WebView wv = webView;
        if (wv != null && wv.canGoBack()) {
            wv.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        for (Process p : processes) {
            p.destroy();
        }
        WebView wv = webView;
        webView = null;
        if (wv != null) {
            wv.removeJavascriptInterface("ksu");
            wv.destroy();
        }
        super.onDestroy();
    }

    private WebResourceResponse serveWebrootFile(String rawPath) {
        String rel = rawPath == null || rawPath.isEmpty() ? "/" : rawPath;
        if (!rel.startsWith("/")) rel = "/" + rel;
        if (rel.endsWith("/")) rel += "index.html";
        for (String segment : rel.split("/")) {
            if ("..".equals(segment)) {
                return textResponse(403, "Forbidden");
            }
        }
        String command = "cat " + SuShell.quote(webRoot + rel);
        if (rel.endsWith(".html")) {
            // A shortcut can outlive the module's enabled state, so check before any page loads.
            command = "if [ -f " + SuShell.quote(moduleDir + "/disable")
                    + " ] || [ -f " + SuShell.quote(moduleDir + "/remove")
                    + " ]; then exit " + EXIT_DISABLED + "; fi; " + command;
        }
        SuShell.Result res = SuShell.run(command);
        if (res.exitCode == EXIT_DISABLED && rel.endsWith(".html")) {
            return messagePage("Module disabled",
                    "Enable this module in your root manager and reboot, then reopen.", "");
        }
        if (res.exitCode != 0) {
            if ("/index.html".equals(rel)) {
                return messagePage("WebUI unavailable",
                        "Check that root access is granted to <b>app.pu94x.ksuwebuipin</b> "
                                + "and the module is still installed, then reopen.",
                        res.stderrText());
            }
            return textResponse(404, "Not found");
        }
        WebResourceResponse response = new WebResourceResponse(
                mimeType(rel), "utf-8", new ByteArrayInputStream(res.stdout));
        // Always re-read from disk so module updates show up immediately.
        response.setResponseHeaders(Map.of("Cache-Control", "no-store"));
        return response;
    }

    private WebResourceResponse messagePage(String title, String html, String detail) {
        ThemeTokens t = ThemeTokens.of(this);
        String page = "<!doctype html><html><head><meta name='viewport' "
                + "content='width=device-width,initial-scale=1'></head><body style='margin:0;"
                + "background:" + hex(t.surface) + ";color:" + hex(t.onSurface)
                + ";font-family:sans-serif;padding:24px'><div style='background:"
                + hex(t.surfaceContainerHigh) + ";border-radius:28px;padding:24px'>"
                + "<h2 style='margin:0'>" + title + "</h2><p>" + html + "</p>"
                + "<pre style='color:" + hex(t.onSurfaceVariant) + ";white-space:pre-wrap'>"
                + escapeHtml(detail) + "</pre></div></body></html>";
        return new WebResourceResponse("text/html", "utf-8",
                new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
    }

    private static WebResourceResponse textResponse(int code, String message) {
        return new WebResourceResponse(
                "text/plain", "utf-8", code, message, null,
                new ByteArrayInputStream(message.getBytes(StandardCharsets.UTF_8)));
    }

    private static String hex(int color) {
        return String.format("#%06x", color & 0xFFFFFF);
    }

    private static String mimeType(String path) {
        path = path.toLowerCase(java.util.Locale.ROOT);
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js") || path.endsWith(".mjs")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".webp")) return "image/webp";
        if (path.endsWith(".gif")) return "image/gif";
        if (path.endsWith(".ico")) return "image/x-icon";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".woff")) return "font/woff";
        if (path.endsWith(".ttf")) return "font/ttf";
        if (path.endsWith(".otf")) return "font/otf";
        if (path.endsWith(".wasm")) return "application/wasm";
        if (path.endsWith(".txt")) return "text/plain";
        return "application/octet-stream";
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String buildCommand(String command, String optionsJson) {
        StringBuilder script = new StringBuilder();
        // Prepend to the root shell's own PATH rather than replacing it.
        script.append("export PATH=")
                .append(SuShell.quote(moduleDir + "/bin:/data/adb/ksu/bin:/data/adb/ap/bin"))
                .append(":\"$PATH\";");
        if (optionsJson != null && !optionsJson.isEmpty()) {
            try {
                JSONObject opts = new JSONObject(optionsJson);
                String cwd = opts.optString("cwd", "");
                if (!cwd.isEmpty()) {
                    script.append("cd ").append(SuShell.quote(cwd)).append(';');
                }
                JSONObject env = opts.optJSONObject("env");
                if (env != null) {
                    Iterator<String> keys = env.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (k.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                            script.append("export ").append(k).append('=')
                                    .append(SuShell.quote(env.optString(k, ""))).append(';');
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        script.append(command != null ? command : "");
        return script.toString();
    }

    private void evalJs(String js) {
        WebView wv = webView;
        if (wv != null && !isFinishing() && !isDestroyed()) {
            wv.post(() -> {
                if (webView != null && !isFinishing() && !isDestroyed()) {
                    wv.evaluateJavascript(js, null);
                }
            });
        }
    }

    /** KernelSU WebUI JS bridge matching KsuWebUIStandalone's WebViewInterface. */
    public final class KsuBridge {

        @JavascriptInterface
        public String exec(String command) {
            return SuShell.run(buildCommand(command, null), 30L, processes).stdoutText().trim();
        }

        @JavascriptInterface
        public void exec(String command, String callback) {
            exec(command, null, callback);
        }

        @JavascriptInterface
        public void exec(String command, String optionsJson, String callback) {
            if (callback == null || callback.isEmpty()) return;
            executor.execute(() -> {
                // No timeout: module actions can be long, and onDestroy cleans up.
                SuShell.Result res = SuShell.run(buildCommand(command, optionsJson), 0L, processes);
                String js = "(function(){try{" + callback + "("
                        + res.exitCode + ","
                        + JSONObject.quote(res.stdoutText()) + ","
                        + JSONObject.quote(res.stderrText())
                        + ");}catch(e){console.error(e);}})();";
                evalJs(js);
            });
        }

        @JavascriptInterface
        public void spawn(String command, String argsJson, String optionsJson, String callback) {
            if (callback == null || callback.isEmpty()) return;
            executor.execute(() -> {
                StringBuilder fullCmd = new StringBuilder(command != null ? command : "");
                if (argsJson != null && !argsJson.isEmpty()) {
                    try {
                        JSONArray arr = new JSONArray(argsJson);
                        for (int i = 0; i < arr.length(); i++) {
                            fullCmd.append(' ').append(SuShell.quote(arr.getString(i)));
                        }
                    } catch (Exception ignored) {
                    }
                }
                String script = buildCommand(fullCmd.toString(), optionsJson);
                Process proc = null;
                try {
                    proc = SuShell.start(script);
                    processes.add(proc);
                    final Process p = proc;
                    StringBuffer errBuf = new StringBuffer();
                    Thread errThread = new Thread(() -> {
                        try (BufferedReader r = new BufferedReader(
                                new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = r.readLine()) != null) {
                                if (errBuf.length() < MAX_STDERR_CHARS) {
                                    errBuf.append(line).append('\n');
                                }
                                evalJs("(function(){try{" + callback + ".stderr.emit('data',"
                                        + JSONObject.quote(line) + ");}catch(e){}})();");
                            }
                        } catch (Exception ignored) {
                        }
                    });
                    errThread.start();
                    try (BufferedReader r = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            evalJs("(function(){try{" + callback + ".stdout.emit('data',"
                                    + JSONObject.quote(line) + ");}catch(e){}})();");
                        }
                    }
                    errThread.join(2000L);
                    int code = p.waitFor();
                    evalJs("(function(){try{" + callback + ".emit('exit'," + code + ");}catch(e){}})();");
                    if (code != 0) {
                        evalJs("(function(){try{var e=new Error();e.exitCode=" + code
                                + ";e.message=" + JSONObject.quote(errBuf.toString()) + ";"
                                + callback + ".emit('error',e);}catch(x){}})();");
                    }
                } catch (Exception e) {
                    String msg = e.getMessage() != null ? e.getMessage() : e.toString();
                    evalJs("(function(){try{var e=new Error();e.exitCode=1;e.message="
                            + JSONObject.quote(msg) + ";"
                            + callback + ".emit('error',e);}catch(x){}})();");
                } finally {
                    if (proc != null) {
                        processes.remove(proc);
                        proc.destroy();
                    }
                }
            });
        }

        @JavascriptInterface
        public void toast(String msg) {
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(WebUIActivity.this, msg != null ? msg : "", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void fullScreen(boolean enable) {
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                WindowInsetsController ctrl = getWindow().getInsetsController();
                if (ctrl == null) return;
                if (enable) {
                    ctrl.hide(WindowInsets.Type.systemBars());
                    ctrl.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    ctrl.show(WindowInsets.Type.systemBars());
                }
            });
        }

        @JavascriptInterface
        public String moduleInfo() {
            try {
                return new JSONObject()
                        .put("moduleDir", moduleDir)
                        .put("id", moduleId)
                        .toString();
            } catch (Exception e) {
                return "{}";
            }
        }
    }
}

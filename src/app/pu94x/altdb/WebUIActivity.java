package app.pu94x.altdb;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Hosts a single KernelSU module's webroot with the standard ksu JS bridge. */
public final class WebUIActivity extends Activity {

    static final String EXTRA_MODULE_ID = "id";
    static final String EXTRA_MODULE_NAME = "name";
    private static final String ORIGIN_HOST = "mui.kernelsu.org";

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private WebView webView;
    private String moduleId;
    private String moduleDir;
    private String webRoot;
    private String modulePath;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        moduleId = getIntent().getStringExtra(EXTRA_MODULE_ID);
        if (moduleId == null || moduleId.isEmpty() || moduleId.contains("/") || moduleId.contains("..")) {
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
        modulePath = moduleDir + "/bin:/data/adb/ksu/bin:/sbin:/system/bin:/vendor/bin";

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0D1311"));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var sys = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return WindowInsets.CONSUMED;
        });

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0D1311"));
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
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!ORIGIN_HOST.equals(uri.getHost())) {
                    return null;
                }
                return serveWebrootFile(uri.getPath());
            }
        });

        setContentView(root);
        root.requestApplyInsets();
        webView.loadUrl("https://" + ORIGIN_HOST + "/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        if (webView != null) {
            webView.removeJavascriptInterface("ksu");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private WebResourceResponse serveWebrootFile(String rawPath) {
        String rel = (rawPath == null || rawPath.isEmpty() || "/".equals(rawPath))
                ? "/index.html"
                : rawPath;
        if (rel.contains("..")) {
            return textResponse(403, "Forbidden");
        }
        String fullPath = webRoot + (rel.startsWith("/") ? rel : "/" + rel);
        SuShell.Result res = SuShell.run("cat " + SuShell.quote(fullPath));
        if (res.exitCode != 0 || res.stdout.length == 0) {
            if ("/index.html".equals(rel)) {
                String msg = "<!doctype html><html><body style='background:#0d1311;color:#e5e7eb;"
                        + "font-family:sans-serif;padding:24px'><h3>WebUI unavailable</h3>"
                        + "<p>Grant root access to <b>app.pu94x.altdb</b> in SukiSU, "
                        + "then reopen.</p><pre style='color:#9ca3af;white-space:pre-wrap'>"
                        + escapeHtml(res.stderrText())
                        + "</pre></body></html>";
                return new WebResourceResponse(
                        "text/html", "utf-8",
                        new ByteArrayInputStream(msg.getBytes(StandardCharsets.UTF_8)));
            }
            return textResponse(404, "Not found");
        }
        return new WebResourceResponse(
                mimeType(fullPath), "utf-8", new ByteArrayInputStream(res.stdout));
    }

    private static WebResourceResponse textResponse(int code, String message) {
        return new WebResourceResponse(
                "text/plain", "utf-8", code, message, null,
                new ByteArrayInputStream(message.getBytes(StandardCharsets.UTF_8)));
    }

    private static String mimeType(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js") || path.endsWith(".mjs")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String buildCommand(String command, String optionsJson) {
        StringBuilder script = new StringBuilder();
        script.append("export PATH=").append(SuShell.quote(modulePath)).append(';');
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
        if (wv != null) {
            wv.post(() -> wv.evaluateJavascript(js, null));
        }
    }

    /** KernelSU WebUI JS bridge matching KsuWebUIStandalone's WebViewInterface. */
    public final class KsuBridge {

        @JavascriptInterface
        public String exec(String command) {
            return SuShell.run(buildCommand(command, null)).stdoutText().trim();
        }

        @JavascriptInterface
        public void exec(String command, String callback) {
            exec(command, null, callback);
        }

        @JavascriptInterface
        public void exec(String command, String optionsJson, String callback) {
            executor.execute(() -> {
                SuShell.Result res = SuShell.run(buildCommand(command, optionsJson));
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
                    proc = new ProcessBuilder("su", "-c", script).start();
                    final Process p = proc;
                    StringBuilder errBuf = new StringBuilder();
                    Thread errThread = new Thread(() -> {
                        try (BufferedReader r = new BufferedReader(
                                new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = r.readLine()) != null) {
                                errBuf.append(line).append('\n');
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
                    errThread.join();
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
                        proc.destroy();
                    }
                }
            });
        }

        @JavascriptInterface
        public void toast(String msg) {
            runOnUiThread(() -> Toast.makeText(WebUIActivity.this, msg, Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void fullScreen(boolean enable) {
            runOnUiThread(() -> {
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

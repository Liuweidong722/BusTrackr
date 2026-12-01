package com.bustrackr.app;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** 追客 BusTrackr：WebView 壳 + 本地 API 桥（车来了实时数据）。 */
public class MainActivity extends Activity {

    private WebView web;

    private static final Map<String, String> MIME = new HashMap<>();

    static {
        MIME.put("html", "text/html; charset=utf-8");
        MIME.put("js", "text/javascript; charset=utf-8");
        MIME.put("css", "text/css; charset=utf-8");
        MIME.put("json", "application/json; charset=utf-8");
        MIME.put("png", "image/png");
        MIME.put("jpg", "image/jpeg");
        MIME.put("jpeg", "image/jpeg");
        MIME.put("webp", "image/webp");
        MIME.put("gif", "image/gif");
        MIME.put("svg", "image/svg+xml");
        MIME.put("ico", "image/x-icon");
        MIME.put("woff2", "font/woff2");
        MIME.put("woff", "font/woff");
        MIME.put("ttf", "font/ttf");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);

        web.setBackgroundColor(0xFF0B1220);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return intercept(request.getUrl());
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return intercept(Uri.parse(url));
            }
        });

        web.loadUrl("https://app.bustrackr/index.html");
    }

    /** 拦截 app.bustrackr 域：/api/* 走数据桥，其余从 assets 读取。外部域（地图瓦片）放行。 */
    private WebResourceResponse intercept(Uri uri) {
        String host = uri.getHost();
        if (host == null || !host.equals("app.bustrackr")) return null;
        String path = uri.getPath();
        if (path == null || path.isEmpty() || path.equals("/")) path = "/index.html";
        try {
            if (path.startsWith("/api/")) {
                String json = ApiBridge.dispatch(path, uri.getQuery());
                return new WebResourceResponse("application/json; charset=utf-8", "utf-8",
                        new java.io.ByteArrayInputStream(json.getBytes("UTF-8")));
            }
            String asset = path.substring(1);
            InputStream in = getAssets().open(asset);
            String mime = "application/octet-stream";
            int dot = asset.lastIndexOf('.');
            if (dot >= 0) {
                String ext = asset.substring(dot + 1).toLowerCase();
                String m = MIME.get(ext);
                if (m != null) mime = m;
            }
            return new WebResourceResponse(mime, "utf-8", in);
        } catch (Exception e) {
            try {
                String msg = "not found: " + path;
                return new WebResourceResponse("text/plain; charset=utf-8", "utf-8",
                        new java.io.ByteArrayInputStream(msg.getBytes("UTF-8")));
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}

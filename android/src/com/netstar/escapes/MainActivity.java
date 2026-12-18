package com.netstar.escapes;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

/** NetStar Escapes: the wallpaper library and the window that applies one to the phone. */
public class MainActivity extends Activity {

    private static final String LAUNCHER_SETTINGS = "content://com.netstar.launcher.settings";
    private static final String METHOD_GET_PALETTE = "get_palette";
    private static final String RESULT_PALETTE = "palette";

    private WebView webView;
    private LibraryStore store;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setFormat(PixelFormat.OPAQUE);
        store = new LibraryStore(this);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);

        webView.addJavascriptInterface(new Bridge(), "Escapes");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webView.resumeTimers();
        }
        evaluate("window.escapesApp && window.escapesApp.onResume()");
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.removeJavascriptInterface("Escapes");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    /** Reads the theme colour selected in NetStar Launcher. */
    private String launcherPalette() {
        try {
            Bundle result = getContentResolver().call(
                    Uri.parse(LAUNCHER_SETTINGS), METHOD_GET_PALETTE, null, null);
            if (result != null) {
                String hex = result.getString(RESULT_PALETTE, "");
                if (hex != null && hex.matches("^#[0-9a-fA-F]{6}$")) {
                    return hex.toLowerCase();
                }
            }
        } catch (Exception ignored) {
            // Launcher is not installed or is an older version.
        }
        return "";
    }

    private void evaluate(final String script) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView != null) {
                    webView.evaluateJavascript(script, null);
                }
            }
        });
    }

    private void toastNow(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Methods the local page calls through {@code window.Escapes}. */
    final class Bridge {

        @JavascriptInterface
        public String getPalette() {
            return launcherPalette();
        }

        @JavascriptInterface
        public String getCachedCatalog() {
            return store.cachedCatalog();
        }

        @JavascriptInterface
        public String getState() {
            return store.stateJson();
        }

        @JavascriptInterface
        public void refreshCatalog() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String catalog;
                    String error = "";
                    try {
                        catalog = store.fetchCatalog();
                    } catch (Exception failure) {
                        catalog = store.cachedCatalog();
                        error = failure.getMessage() == null ? "Could not load the library." : failure.getMessage();
                    }
                    final String payload = catalog == null ? "" : catalog;
                    evaluate("window.escapesApp && window.escapesApp.onCatalog(" +
                            JSONObject.quote(payload) + "," + JSONObject.quote(error) + ")");
                }
            }).start();
        }

        @JavascriptInterface
        public void download(final String id, final String kind, final String url) {
            if (!LibraryStore.validId(id)) {
                notifyDownload(id, false, "Unknown wallpaper.");
                return;
            }
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        store.download(id, kind, url);
                        notifyDownload(id, true, "");
                    } catch (Exception failure) {
                        String message = failure.getMessage() == null ? "Download failed." : failure.getMessage();
                        notifyDownload(id, false, message);
                    }
                }
            }).start();
        }

        private void notifyDownload(String id, boolean ok, String message) {
            evaluate("window.escapesApp && window.escapesApp.onDownload(" +
                    JSONObject.quote(id == null ? "" : id) + "," + ok + "," +
                    JSONObject.quote(message == null ? "" : message) + ")");
        }

        @JavascriptInterface
        public boolean deleteDownload(String id) {
            return store.deleteDownload(id);
        }

        @JavascriptInterface
        public boolean applyWallpaper(String id) {
            if (!LibraryStore.validId(id) || store.findFileForId(id) == null) {
                toastNow("Download the wallpaper first.");
                return false;
            }
            store.setSelected(id);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                        intent.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                                new ComponentName(MainActivity.this, EscapesWallpaperService.class));
                        startActivity(intent);
                    } catch (Exception error) {
                        try {
                            startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
                        } catch (Exception ignored) {
                            Toast.makeText(MainActivity.this,
                                    "Could not open the live wallpaper screen.", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });
            return true;
        }

        @JavascriptInterface
        public void toast(String message) {
            toastNow(message == null ? "" : message);
        }
    }
}

package com.netshell.escapes;

import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.util.DisplayMetrics;
import android.view.SurfaceHolder;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

/**
 * The live wallpaper. A video wallpaper plays on the surface with MediaPlayer; an HTML wallpaper
 * is drawn by a WebView into the surface frame by frame, with requestAnimationFrame mapped to a
 * timer so the scene keeps moving in a wallpaper service.
 */
public class EscapesWallpaperService extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new EscapesEngine();
    }

    private static String readText(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    private static String prepareHtml(String html) {
        String shim = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\">"
                + "<script>(function(){"
                + "window.requestAnimationFrame=function(cb){return setTimeout(function(){cb(performance.now());},33);};"
                + "window.cancelAnimationFrame=function(id){clearTimeout(id);};"
                + "})();</script>";
        int index = html.toLowerCase(Locale.US).indexOf("<head>");
        if (index >= 0) {
            return html.substring(0, index + 6) + shim + html.substring(index + 6);
        }
        return shim + html;
    }

    private final class EscapesEngine extends Engine {

        private final Handler handler = new Handler(Looper.getMainLooper());
        private LibraryStore store;
        private MediaPlayer player;
        private boolean playerPrepared = false;
        private WebView webView;
        private boolean visible = false;
        private boolean drawingHtml = false;
        private String activeId = "";
        private int screenWidth = 1080;
        private int screenHeight = 1920;

        private final Runnable htmlFrame = new Runnable() {
            @Override
            public void run() {
                if (!drawingHtml || !visible || webView == null) {
                    return;
                }
                drawWebView();
                handler.postDelayed(this, 33);
            }
        };

        private final Runnable checkSelected = new Runnable() {
            @Override
            public void run() {
                if (!visible) {
                    return;
                }
                if (!store.selectedId().equals(activeId)) {
                    startSelected();
                }
                handler.postDelayed(this, 1000);
            }
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            store = new LibraryStore(EscapesWallpaperService.this);
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            screenWidth = Math.max(1, metrics.widthPixels);
            screenHeight = Math.max(1, metrics.heightPixels);
            setOffsetNotificationsEnabled(false);
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder surfaceHolder) {
            super.onSurfaceCreated(surfaceHolder);
            startSelected();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder surfaceHolder, int format, int width, int height) {
            super.onSurfaceChanged(surfaceHolder, format, width, height);
            if (width > 0 && height > 0 && (width != screenWidth || height != screenHeight)) {
                screenWidth = width;
                screenHeight = height;
                if (visible) {
                    startSelected();
                }
            }
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            visible = isVisible;
            if (visible) {
                if (webView != null) {
                    webView.onResume();
                    webView.resumeTimers();
                }
                if (player != null) {
                    try {
                        if (playerPrepared && !player.isPlaying()) {
                            player.start();
                        }
                    } catch (Exception ignored) {
                        startSelected();
                    }
                }
                if (webView != null) {
                    startHtmlLoop();
                } else if (player == null && activeId.isEmpty()) {
                    startSelected();
                }
                handler.removeCallbacks(checkSelected);
                handler.postDelayed(checkSelected, 1000);
            } else {
                stopHtmlLoop();
                handler.removeCallbacks(checkSelected);
                if (webView != null) {
                    webView.onPause();
                    webView.pauseTimers();
                }
                if (player != null) {
                    try {
                        if (player.isPlaying()) {
                            player.pause();
                        }
                    } catch (Exception ignored) {
                        // Already stopped.
                    }
                }
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder surfaceHolder) {
            super.onSurfaceDestroyed(surfaceHolder);
            visible = false;
            stopHtmlLoop();
            handler.removeCallbacks(checkSelected);
            releasePlayer();
            releaseWebView();
        }

        @Override
        public void onDestroy() {
            visible = false;
            stopHtmlLoop();
            handler.removeCallbacks(checkSelected);
            releasePlayer();
            releaseWebView();
            super.onDestroy();
        }

        private void startSelected() {
            String id = store.selectedId();
            activeId = id;
            stopHtmlLoop();
            releasePlayer();
            releaseWebView();
            if (id.isEmpty()) {
                drawBlack();
                return;
            }
            File file = store.findFileForId(id);
            if (file == null) {
                drawBlack();
                return;
            }
            if (file.getName().endsWith(".mp4")) {
                startVideo(file);
            } else {
                startHtml(file);
            }
        }

        private void startVideo(File file) {
            try {
                MediaPlayer next = new MediaPlayer();
                next.setDataSource(file.getAbsolutePath());
                next.setLooping(true);
                next.setVolume(0f, 0f);
                next.setSurface(getSurfaceHolder().getSurface());
                next.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                next.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    @Override
                    public void onPrepared(MediaPlayer mp) {
                        if (mp == player) {
                            playerPrepared = true;
                            if (visible) {
                                try {
                                    mp.start();
                                } catch (Exception ignored) {
                                    // Surface went away.
                                }
                            }
                        }
                    }
                });
                next.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                    @Override
                    public boolean onError(MediaPlayer mp, int what, int extra) {
                        releasePlayer();
                        drawBlack();
                        return true;
                    }
                });
                next.prepareAsync();
                player = next;
            } catch (Exception error) {
                releasePlayer();
                drawBlack();
            }
        }

        private void startHtml(File file) {
            try {
                String raw = readText(file);
                String html = prepareHtml(raw);
                WebView view = new WebView(EscapesWallpaperService.this);
                view.setBackgroundColor(Color.BLACK);
                view.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                view.setVerticalScrollBarEnabled(false);
                view.setHorizontalScrollBarEnabled(false);
                WebSettings settings = view.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setAllowFileAccess(true);
                settings.setAllowContentAccess(false);
                settings.setSupportZoom(false);
                settings.setBuiltInZoomControls(false);
                settings.setDisplayZoomControls(false);
                settings.setMediaPlaybackRequiresUserGesture(false);
                int widthSpec = View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.EXACTLY);
                int heightSpec = View.MeasureSpec.makeMeasureSpec(screenHeight, View.MeasureSpec.EXACTLY);
                view.measure(widthSpec, heightSpec);
                view.layout(0, 0, screenWidth, screenHeight);
                view.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
                if (visible) {
                    view.onResume();
                    view.resumeTimers();
                }
                webView = view;
                startHtmlLoop();
            } catch (Exception error) {
                releaseWebView();
                drawBlack();
            }
        }

        private void startHtmlLoop() {
            if (drawingHtml || webView == null || !visible) {
                return;
            }
            drawingHtml = true;
            handler.post(htmlFrame);
        }

        private void stopHtmlLoop() {
            drawingHtml = false;
            handler.removeCallbacks(htmlFrame);
        }

        private void drawWebView() {
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas != null) {
                    canvas.drawColor(Color.BLACK);
                    webView.draw(canvas);
                }
            } catch (Exception ignored) {
                // The surface is gone or busy; the next frame tries again.
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (Exception ignored) {
                        // Surface went away.
                    }
                }
            }
        }

        private void drawBlack() {
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas != null) {
                    canvas.drawColor(Color.BLACK);
                }
            } catch (Exception ignored) {
                // Nothing to draw on yet.
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (Exception ignored) {
                        // Surface went away.
                    }
                }
            }
        }

        private void releasePlayer() {
            playerPrepared = false;
            if (player != null) {
                try {
                    player.stop();
                } catch (Exception ignored) {
                    // Not prepared yet.
                }
                try {
                    player.release();
                } catch (Exception ignored) {
                    // Already released.
                }
                player = null;
            }
        }

        private void releaseWebView() {
            if (webView != null) {
                try {
                    webView.stopLoading();
                    webView.onPause();
                    webView.destroy();
                } catch (Exception ignored) {
                    // Already gone.
                }
                webView = null;
            }
        }
    }
}

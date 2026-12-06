package com.kb.yttv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * youtube.com/tv in the system WebView, posing as a Samsung Tizen TV so YouTube serves its TV
 * interface instead of redirecting (same trick as the "YT-TV in Chrome" extension).
 */
public class TvActivity extends Activity {

    private static final String URL = "https://www.youtube.com/tv";
    private static final String TV_UA = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) SamsungBrowser/4.0 Chrome/120.0.0.0 TV Safari/537.36";

    /**
     * The chip has VP9/H.264 decoders but no working AV1 one, so AV1 would decode on the CPU.
     * Reporting AV1 as unsupported makes YouTube pick VP9, which the video hardware decodes.
     */
    private static final String NO_AV1 = "(function(){if(window.__noAv1)return;window.__noAv1=1;"
            + "var bad=/av01|av1/i;"
            + "var MS=window.MediaSource;if(MS&&MS.isTypeSupported){var o=MS.isTypeSupported.bind(MS);"
            + "MS.isTypeSupported=function(t){return bad.test(t)?false:o(t);};}"
            + "var p=HTMLMediaElement.prototype.canPlayType;"
            + "HTMLMediaElement.prototype.canPlayType=function(t){return bad.test(t)?'':p.call(this,t);};"
            + "var mc=navigator.mediaCapabilities;if(mc&&mc.decodingInfo){var d=mc.decodingInfo.bind(mc);"
            + "mc.decodingInfo=function(c){var t=c&&c.video&&c.video.contentType||'';"
            + "return bad.test(t)?Promise.resolve({supported:false,smooth:false,powerEfficient:false}):d(c);};}"
            + "})();";

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);

        WebSettings s = web.getSettings();
        s.setUserAgentString(TV_UA);
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true); // keeps sign-in and settings
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageCommitVisible(WebView view, String url) {
                view.evaluateJavascript(NO_AV1, null); // before the player picks a format
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(NO_AV1, null); // no-op if already applied
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // The engine is old (no Play Store updates), so it only ever visits YouTube/Google.
                return !allowed(request.getUrl());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); // no grey play icon
            }

            @Override
            public void onCloseWindow(WebView window) {
                finish(); // YouTube's own "Exit" in the TV UI
            }
        });

        setContentView(web);
        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) web.loadUrl(URL);
    }

    private static boolean allowed(Uri uri) {
        String host = uri.getHost();
        if (host == null) return false;
        return host.equals("youtube.com") || host.endsWith(".youtube.com")
                || host.equals("google.com") || host.endsWith(".google.com");
    }

    /** Back goes to YouTube as Escape, which is the TV UI's own back key. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            web.dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                    KeyEvent.KEYCODE_ESCAPE, event.getRepeatCount(), event.getMetaState()));
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        web.onResume();
        web.resumeTimers();
    }

    @Override
    protected void onPause() {
        // Nothing runs in the background: no audio, no timers, no CPU.
        web.onPause();
        web.pauseTimers();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}

package com.nexora.ai.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

public class MarkdownWebViewDialog {
    public static class NexoraJsBridge {
        private final Context ctx;
        public NexoraJsBridge(Context ctx) { this.ctx = ctx; }

        @JavascriptInterface
        public void copyText(String text) {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("NEXORA Code", text));
                Toast.makeText(ctx, "Kode disalin", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    public static void show(Context context, String markdownText) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
        WebView webView = new WebView(context);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);

        webView.addJavascriptInterface(new NexoraJsBridge(context), "NexoraBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                String quoted = JSONObject.quote(markdownText == null ? "" : markdownText);
                view.evaluateJavascript("window.renderNexoraContent(" + quoted + ");", null);
            }
        });
        webView.loadUrl("file:///android_asset/web/chat_renderer.html");
        dialog.setContentView(webView);
        dialog.setOnDismissListener(d -> webView.destroy());
        dialog.show();
    }
}

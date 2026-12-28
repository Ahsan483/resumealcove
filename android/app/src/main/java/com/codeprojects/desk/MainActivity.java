package com.codeprojects.desk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

/** Shows the app's files from the "www" assets, so it works offline. */
public class MainActivity extends Activity {
    private static final String WEBSITE = "https://www.codeprojectsofficial.com";
    private static final int CHOOSE = 1;
    private static final int KEEP = 30;
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html", "js", "text/javascript", "mjs", "text/javascript", "css", "text/css",
            "json", "application/json", "png", "image/png", "webp", "image/webp", "svg", "image/svg+xml", "woff2", "font/woff2");

    private WebView web;
    private String name;
    private String id;
    // Saved data belongs to this address. Changing it would make every user start empty.
    private String host;
    private ValueCallback<Uri[]> chosen;
    private volatile String saved = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        name = getString(R.string.app_name);
        id = name.toLowerCase(java.util.Locale.ROOT);
        host = id + ".example";

        web = new WebView(this);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(web);
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(frame);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(new Phone(), "cpAndroid");
        web.setWebViewClient(new Files());
        web.setWebChromeClient(new Chooser());
        web.loadUrl("https://" + host + "/apps/" + id);
        if (getIntent().getBooleanExtra("selftest", false) && Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1) test();
    }

    private String version() {
        try {
            String[] v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName.split("\\.");
            return v[0] + "." + v[1];
        } catch (Exception e) {
            return "0.0";
        }
    }

    private void outside(Uri url) {
        String scheme = String.valueOf(url.getScheme());
        if (!scheme.equals("https") && !scheme.equals("http") && !scheme.equals("mailto")) return;
        if (host.equals(url.getHost())) url = Uri.parse(WEBSITE + url.getPath());
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app on this phone can open the link.", Toast.LENGTH_LONG).show();
        }
    }

    private class Files extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (!host.equals(url.getHost())) return null;
            String path = String.valueOf(url.getPath());
            int dot = path.lastIndexOf('.');
            // Pages of the app have no extension: they all start from index.html.
            boolean page = dot <= path.lastIndexOf('/');
            if (page) path = "/index.html";
            try (InputStream in = getAssets().open("www" + path)) {
                byte[] bytes = read(in);
                if (page) {
                    String start = "<head><script>window.cpDesktop='" + version() + "';window.cpBackup=(j)=>cpAndroid.backup(j);"
                            + "window.cpSave=(n,t,b)=>cpAndroid.save(n,t,b);window.cpPrint=(n)=>cpAndroid.print(n);</script>";
                    bytes = new String(bytes, StandardCharsets.UTF_8).replace("<head>", start).getBytes(StandardCharsets.UTF_8);
                }
                String type = page ? "text/html" : TYPES.getOrDefault(path.substring(dot + 1), "application/octet-stream");
                String charset = type.startsWith("text/") || type.endsWith("json") ? "utf-8" : null;
                return new WebResourceResponse(type, charset, new ByteArrayInputStream(bytes));
            } catch (IOException e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (host.equals(url.getHost()) && String.valueOf(url.getPath()).startsWith("/apps/")) return false;
            outside(url);
            return true;
        }
    }

    private class Chooser extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (chosen != null) chosen.onReceiveValue(null);
            chosen = callback;
            // Phones do not know every file type, so all files are shown. The app checks what it gets.
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
            try {
                startActivityForResult(pick, CHOOSE);
                return true;
            } catch (ActivityNotFoundException e) {
                chosen = null;
                return false;
            }
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CHOOSE || chosen == null) return;
        Uri[] files = null;
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                files = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < files.length; i++) files[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) files = new Uri[] {data.getData()};
        }
        chosen.onReceiveValue(files);
        chosen = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) {
            web.goBack();
            return;
        }
        web.evaluateJavascript("!!window.cpUnsaved", (unsaved) -> {
            if (!"true".equals(unsaved)) {
                finish();
                return;
            }
            new AlertDialog.Builder(this).setMessage("You have pages that are not saved. Close anyway?")
                    .setPositiveButton("Close", (d, w) -> finish()).setNegativeButton("Cancel", null).show();
        });
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    /** What the app can ask the phone to do. Only our own pages are ever loaded in this window. */
    private class Phone {
        @JavascriptInterface
        public void save(String file, String type, String base64) {
            boolean ok = write(MediaStore.Downloads.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_DOWNLOADS, file, type, Base64.decode(base64, Base64.DEFAULT));
            if (ok) saved = file;
            runOnUiThread(() -> Toast.makeText(MainActivity.this, ok ? "Saved in Downloads: " + file : "The file could not be saved. Is the phone full?", Toast.LENGTH_LONG).show());
        }

        @JavascriptInterface
        public void print(String title) {
            runOnUiThread(() -> getSystemService(PrintManager.class).print(title, web.createPrintDocumentAdapter(title), new PrintAttributes.Builder().build()));
        }

        /** One file a day is kept, for the last 30 days of use. */
        @JavascriptInterface
        public synchronized void backup(String json) {
            Uri all = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            String folder = Environment.DIRECTORY_DOCUMENTS + "/" + name + "/Backups";
            String file = id + "-" + LocalDate.now() + ".json";
            String where = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            ContentResolver files = getContentResolver();
            boolean done = false;
            int count = 0;
            try (Cursor c = files.query(all, new String[] {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME}, where,
                    new String[] {folder + "/", id + "-%.json"}, MediaStore.MediaColumns.DISPLAY_NAME + " DESC")) {
                while (c != null && c.moveToNext()) {
                    Uri one = ContentUris.withAppendedId(all, c.getLong(0));
                    if (c.getString(1).equals(file)) {
                        try (OutputStream out = files.openOutputStream(one, "wt")) {
                            out.write(bytes);
                            done = true;
                        }
                    }
                    if (++count > KEEP) files.delete(one, null, null);
                }
            } catch (Exception e) {
                Log.w("Desk", "backup", e);
            }
            if (!done) write(all, folder, file, "application/json", bytes);
        }
    }

    private boolean write(Uri where, String folder, String file, String type, byte[] bytes) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, file);
        v.put(MediaStore.MediaColumns.MIME_TYPE, type);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder);
        Uri made = null;
        try {
            made = getContentResolver().insert(where, v);
            try (OutputStream out = getContentResolver().openOutputStream(made)) {
                out.write(bytes);
            }
            return true;
        } catch (Exception e) {
            Log.w("Desk", "save", e);
            if (made != null) getContentResolver().delete(made, null, null);
            return false;
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[65536];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        return out.toByteArray();
    }

    /** Used by smoke-test.sh, and only on phones with USB debugging on. It opens the sample data and saves a file. */
    private void test() {
        boolean pages = id.equals("pdfalcove"), colors = id.equals("coloralcove");
        String click = "(t)=>[...document.querySelectorAll('button')].find((b)=>b.textContent.includes(t))?.click()";
        web.postDelayed(() -> web.evaluateJavascript("(" + click + (colors ? ")('sample picture')" : ")('sample data')"), null), 8000);
        web.postDelayed(() -> web.evaluateJavascript(pages ? "(" + click + ")('Save PDF')" : colors ? "(" + click + ")('Save');setTimeout(()=>(" + click + ")('Save picture'),500)" : "cpSave('test.txt','text/plain',btoa('test'))", null), 13000);
        web.postDelayed(() -> web.evaluateJavascript("document.querySelector('.aw-main')?.innerText.slice(0,200)", (text) -> {
            int backups = 0;
            try (Cursor c = getContentResolver().query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), null,
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", new String[] {id + "-____-__-__.json"}, null)) {
                if (c != null) backups = c.getCount();
            }
            boolean ok = text.length() > 10 && !saved.isEmpty() && backups == (pages || colors ? 0 : 1);
            Log.i("CPSELFTEST", (ok ? "PASS" : "FAIL") + " saved=" + saved + " backups=" + backups + " text=" + text);
        }), 22000);
    }
}

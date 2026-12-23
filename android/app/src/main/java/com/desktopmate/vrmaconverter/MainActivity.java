package com.desktopmate.vrmaconverter;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_VIDEO = 1001;
    private static final int REQUEST_OUTPUT = 1002;
    private static final String ASSET_BASE_URL = "https://appassets.androidplatform.net/assets/viewer/index.html";
    private static final long STUCK_TIMEOUT_MS = 30_000;
    private static final long WATCHDOG_INTERVAL_MS = 5_000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Button selectButton;
    private Button saveButton;
    private Button shareButton;
    private ProgressBar progressBar;
    private TextView statusText;
    private Spinner angleSpinner;
    private WebView viewer;
    private WebViewAssetLoader assetLoader;
    private Uri selectedVideo;
    private volatile byte[] currentVrma;
    private volatile long lastProgressAt;
    private volatile boolean conversionRunning;

    private final Runnable stuckWatcher = new Runnable() {
        @Override
        public void run() {
            if (!conversionRunning) {
                return;
            }
            if (System.currentTimeMillis() - lastProgressAt >= STUCK_TIMEOUT_MS) {
                statusText.setText(R.string.status_stuck);
            }
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        selectButton = findViewById(R.id.selectButton);
        saveButton = findViewById(R.id.saveButton);
        shareButton = findViewById(R.id.shareButton);
        progressBar = findViewById(R.id.progressBar);
        statusText = findViewById(R.id.statusText);
        angleSpinner = findViewById(R.id.angleSpinner);
        viewer = findViewById(R.id.viewer);
        selectButton.setOnClickListener(view -> openVideo());
        saveButton.setOnClickListener(view -> openOutput());
        shareButton.setOnClickListener(view -> shareVrma());
        configureViewer();
    }

    private void configureViewer() {
        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        viewer.getSettings().setJavaScriptEnabled(true);
        viewer.getSettings().setDomStorageEnabled(true);
        viewer.getSettings().setAllowFileAccess(false);
        viewer.getSettings().setAllowContentAccess(false);
        viewer.addJavascriptInterface(new VrmaBridge(), "VrmaBridge");
        viewer.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
        });
    }

    private void openVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        startActivityForResult(intent, REQUEST_VIDEO);
    }

    private void openOutput() {
        if (currentVrma == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, "movimiento.vrma");
        startActivityForResult(intent, REQUEST_OUTPUT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (requestCode == REQUEST_VIDEO) {
            selectedVideo = data.getData();
            startConversion();
        } else if (requestCode == REQUEST_OUTPUT && currentVrma != null) {
            try {
                writeOutput(data.getData(), currentVrma);
                statusText.setText(R.string.status_saved);
            } catch (Exception exception) {
                showError(exception);
            }
        }
    }

    private void startConversion() {
        if (selectedVideo == null) {
            return;
        }
        ViewAngle angle = ViewAngle.fromIndex(angleSpinner.getSelectedItemPosition());
        currentVrma = null;
        viewer.setVisibility(View.GONE);
        saveButton.setVisibility(View.GONE);
        shareButton.setVisibility(View.GONE);
        setBusy(true);
        conversionRunning = true;
        lastProgressAt = System.currentTimeMillis();
        handler.postDelayed(stuckWatcher, WATCHDOG_INTERVAL_MS);
        statusText.setText(R.string.status_reading);
        executor.execute(() -> {
            try {
                PoseSequence sequence = new VideoPoseConverter().convert(
                        this, selectedVideo, this::onConversionProgress);
                currentVrma = new VrmAnimationWriter().write(sequence, angle);
                conversionRunning = false;
                handler.removeCallbacks(stuckWatcher);
                runOnUiThread(() -> {
                    setBusy(false);
                    showViewer();
                    statusText.setText(R.string.status_ready);
                });
            } catch (Exception exception) {
                conversionRunning = false;
                handler.removeCallbacks(stuckWatcher);
                runOnUiThread(() -> {
                    setBusy(false);
                    showError(exception);
                });
            }
        });
    }

    private void onConversionProgress(VideoPoseConverter.Stage stage, int current, int total) {
        lastProgressAt = System.currentTimeMillis();
        runOnUiThread(() -> {
            if (!conversionRunning) {
                return;
            }
            switch (stage) {
                case READING:
                    statusText.setText(R.string.status_reading);
                    break;
                case DETECTING:
                    statusText.setText(getString(R.string.status_detecting, current, total));
                    break;
                case GENERATING:
                    statusText.setText(R.string.status_generating);
                    break;
            }
        });
    }

    private void showViewer() {
        viewer.setVisibility(View.VISIBLE);
        saveButton.setVisibility(View.VISIBLE);
        shareButton.setVisibility(View.VISIBLE);
        viewer.loadUrl(ASSET_BASE_URL);
    }

    private void writeOutput(Uri uri, byte[] content) throws Exception {
        try (OutputStream output = getContentResolver().openOutputStream(uri, "w")) {
            if (output == null) {
                throw new IllegalStateException("No se puede abrir el archivo de destino");
            }
            output.write(content);
        }
    }

    private void shareVrma() {
        if (currentVrma == null) {
            return;
        }
        try {
            File directory = new File(getCacheDir(), "shared");
            if (!directory.exists() && !directory.mkdirs()) {
                throw new IllegalStateException("No se puede crear el directorio de compartidos");
            }
            File file = new File(directory, "movimiento.vrma");
            try (FileOutputStream output = new FileOutputStream(file)) {
                output.write(currentVrma);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_TITLE, "movimiento.vrma");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, getString(R.string.share_vrma)));
        } catch (Exception exception) {
            showError(exception);
        }
    }

    private void showError(Exception exception) {
        String message = exception.getMessage();
        statusText.setText(message == null || message.isEmpty()
                ? "No se pudo completar la operación"
                : message);
    }

    private void setBusy(boolean busy) {
        selectButton.setEnabled(!busy);
        saveButton.setEnabled(!busy);
        shareButton.setEnabled(!busy);
        angleSpinner.setEnabled(!busy);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        conversionRunning = false;
        handler.removeCallbacks(stuckWatcher);
        executor.shutdownNow();
        if (viewer != null) {
            viewer.destroy();
        }
        super.onDestroy();
    }

    private final class VrmaBridge {
        @JavascriptInterface
        public String getVrmaBase64() {
            byte[] content = currentVrma;
            return content == null ? "" : Base64.encodeToString(content, Base64.NO_WRAP);
        }
    }
}

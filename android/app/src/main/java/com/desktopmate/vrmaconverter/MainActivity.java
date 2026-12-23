package com.desktopmate.vrmaconverter;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_VIDEO = 1001;
    private static final int REQUEST_OUTPUT = 1002;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Button selectButton;
    private ProgressBar progressBar;
    private TextView statusText;
    private Uri selectedVideo;
    private Uri outputUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        selectButton = findViewById(R.id.selectButton);
        progressBar = findViewById(R.id.progressBar);
        statusText = findViewById(R.id.statusText);
        selectButton.setOnClickListener(view -> openVideo());
    }

    private void openVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        startActivityForResult(intent, REQUEST_VIDEO);
    }

    private void openOutput() {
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
            openOutput();
        } else if (requestCode == REQUEST_OUTPUT) {
            outputUri = data.getData();
            startConversion();
        }
    }

    private void startConversion() {
        if (selectedVideo == null || outputUri == null) {
            return;
        }
        setBusy(true);
        statusText.setText(R.string.status_converting);
        executor.execute(() -> {
            try {
                PoseSequence sequence = new VideoPoseConverter().convert(this, selectedVideo);
                byte[] content = new VrmAnimationWriter().write(sequence);
                writeOutput(content);
                runOnUiThread(() -> {
                    setBusy(false);
                    statusText.setText(R.string.status_saved);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    setBusy(false);
                    String message = exception.getMessage();
                    statusText.setText(message == null || message.isEmpty()
                            ? "No se pudo generar el archivo .vrma"
                            : message);
                });
            }
        });
    }

    private void writeOutput(byte[] content) throws Exception {
        try (OutputStream output = getContentResolver().openOutputStream(outputUri, "w")) {
            if (output == null) {
                throw new IllegalStateException("No se puede abrir el archivo de destino");
            }
            output.write(content);
        }
    }

    private void setBusy(boolean busy) {
        selectButton.setEnabled(!busy);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}

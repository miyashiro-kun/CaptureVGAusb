package com.example.vgacapture;

import android.Manifest;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.herohan.uvcapp.CameraHelper;
import com.herohan.uvcapp.ICameraHelper;
import com.serenegiant.usb.Size;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ICameraHelper helper;
    private SurfaceView preview;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();

        preview = findViewById(R.id.preview);
        status = findViewById(R.id.status);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        }

        preview.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) {
                if (helper != null) helper.addSurface(holder.getSurface(), false);
            }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) { }
            @Override public void surfaceDestroyed(SurfaceHolder holder) {
                if (helper != null) helper.removeSurface(holder.getSurface());
            }
        });
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        helper = new CameraHelper();
        helper.setStateCallback(stateCallback);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (helper != null) {
            helper.release();
            helper = null;
        }
    }

    /** Pilih resolusi: prioritas MJPEG 1280x720, jika tidak ada pakai ukuran pertama. */
    private Size pickSize(List<Size> list) {
        if (list == null || list.isEmpty()) return null;
        Size fallback = null;
        for (Size s : list) {
            if (s.width == 1280 && s.height == 720) {
                if (s.type == 7) return s;          // 7 = MJPEG
                if (fallback == null) fallback = s;
            }
        }
        return fallback != null ? fallback : list.get(0);
    }

    private final ICameraHelper.StateCallback stateCallback = new ICameraHelper.StateCallback() {
        @Override public void onAttach(UsbDevice device) {
            helper.selectDevice(device);
        }

        @Override public void onDeviceOpen(UsbDevice device, boolean isFirstOpen) {
            helper.openCamera();
        }

        @Override public void onCameraOpen(UsbDevice device) {
            try {
                Size size = pickSize(helper.getSupportedSizeList());
                if (size != null) helper.setPreviewSize(size);
            } catch (Exception ignored) { }
            helper.startPreview();
            helper.addSurface(preview.getHolder().getSurface(), false);
            runOnUiThread(() -> status.setVisibility(View.GONE));
        }

        @Override public void onCameraClose(UsbDevice device) {
            if (helper != null) helper.removeSurface(preview.getHolder().getSurface());
            runOnUiThread(() -> status.setVisibility(View.VISIBLE));
        }

        @Override public void onDeviceClose(UsbDevice device) { }
        @Override public void onDetach(UsbDevice device) { }
        @Override public void onCancel(UsbDevice device) { }
    };
}

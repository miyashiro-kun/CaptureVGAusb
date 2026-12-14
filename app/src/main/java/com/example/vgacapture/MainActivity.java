package com.example.vgacapture;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.hardware.usb.UsbDevice;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.herohan.uvcapp.CameraHelper;
import com.herohan.uvcapp.ICameraHelper;
import com.serenegiant.usb.Size;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ICameraHelper helper;
    private SurfaceView preview;
    private ImageView ambientBg;
    private TextView status;
    private int videoW = 16, videoH = 9;

    private AudioManager audioManager;
    private Thread audioThread;
    private volatile boolean audioRunning;
    private boolean started;

    private final Handler ambientHandler = new Handler(Looper.getMainLooper());
    private Bitmap ambientSmallBitmap;
    private Bitmap ambientSmoothedBitmap;

    private final Runnable ambientTask = new Runnable() {
        @Override
        public void run() {
            updateAmbientFromPreview();
            ambientHandler.postDelayed(this, 180);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Pakai juga area notch / punch-hole
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        hideSystemUi();

        ambientBg = findViewById(R.id.ambientBg);
        preview = findViewById(R.id.preview);
        status = findViewById(R.id.status);
        status.setText("Silakan hubungkan perangkat USB OTG / HDMI Capture");
        status.setVisibility(View.VISIBLE);
        audioManager = getSystemService(AudioManager.class);

        ((View) preview.getParent()).addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> v.post(this::fitPreview));

        preview.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                if (helper != null) helper.addSurface(holder.getSurface(), false);
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                if (helper != null) helper.removeSurface(holder.getSurface());
            }
        });

        if (!hasPermissions()) {
            requestPermissions(new String[]{
                    Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    private boolean hasPermissions() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void hideSystemUi() {
        WindowInsetsControllerCompat c =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi(); // bar muncul lagi setelah dialog, jadi sembunyikan ulang
    }

    /** Jaga rasio gambar asli supaya tidak gepeng. */
    private void fitPreview() {
        View parent = (View) preview.getParent();
        int w = parent.getWidth(), h = parent.getHeight();
        if (w == 0 || h == 0) return;
        if ((long) w * videoH > (long) h * videoW) w = h * videoW / videoH;
        else h = w * videoH / videoW;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) preview.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            preview.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        startCapture();
        startAmbientLoop();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (!hasPermissions()) {
            status.setText("Izinkan Kamera dan Mikrofon di Setelan > Aplikasi > VGA Capture");
            status.setVisibility(View.VISIBLE);
        } else if (started) {
            startCapture();
        }
    }

    private void startCapture() {
        if (helper != null || !hasPermissions()) return;
        helper = new CameraHelper();
        helper.setStateCallback(stateCallback);
        // Langsung terpanggil juga untuk perangkat yang sudah tercolok
        audioManager.registerAudioDeviceCallback(audioCallback, null);
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        stopAmbientLoop();
        audioManager.unregisterAudioDeviceCallback(audioCallback);
        stopAudio();
        if (helper != null) {
            helper.release();
            helper = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ambientSmallBitmap != null && !ambientSmallBitmap.isRecycled()) {
            ambientSmallBitmap.recycle();
            ambientSmallBitmap = null;
        }
        if (ambientSmoothedBitmap != null && !ambientSmoothedBitmap.isRecycled()) {
            ambientSmoothedBitmap.recycle();
            ambientSmoothedBitmap = null;
        }
    }

    // ---------- AMBIENT LIGHT ----------

    private void startAmbientLoop() {
        applyAmbientRenderEffect();
        ambientHandler.removeCallbacks(ambientTask);
        ambientHandler.postDelayed(ambientTask, 200);
    }

    private void stopAmbientLoop() {
        ambientHandler.removeCallbacks(ambientTask);
    }

    private void applyAmbientRenderEffect() {
        if (ambientBg == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ambientBg.setRenderEffect(
                    RenderEffect.createBlurEffect(45f, 45f, Shader.TileMode.CLAMP));
        }
    }

    private Bitmap smoothUpscale(Bitmap src, int targetW, int targetH) {
        Bitmap step1 = Bitmap.createScaledBitmap(src, targetW / 2, targetH / 2, true);
        Bitmap result = Bitmap.createScaledBitmap(step1, targetW, targetH, true);
        if (step1 != src && !step1.isRecycled()) {
            step1.recycle();
        }
        return result;
    }

    private void updateAmbientFromPreview() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        if (preview == null || ambientBg == null || !preview.getHolder().getSurface().isValid()) return;
        if (preview.getWidth() <= 0 || preview.getHeight() <= 0) return;

        final int capW = 160;
        final int capH = 90;
        if (ambientSmallBitmap == null
                || ambientSmallBitmap.getWidth() != capW
                || ambientSmallBitmap.getHeight() != capH) {
            if (ambientSmallBitmap != null && !ambientSmallBitmap.isRecycled()) {
                ambientSmallBitmap.recycle();
            }
            ambientSmallBitmap = Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888);
        }

        try {
            PixelCopy.request(preview, ambientSmallBitmap, copyResult -> {
                if (copyResult == PixelCopy.SUCCESS && ambientBg != null && ambientSmallBitmap != null) {
                    ambientBg.setColorFilter(Color.argb(75, 0, 0, 0), PorterDuff.Mode.DARKEN);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ambientBg.setImageBitmap(ambientSmallBitmap);
                    } else {
                        Bitmap nextSmoothed = smoothUpscale(ambientSmallBitmap, 320, 180);
                        Bitmap oldSmoothed = ambientSmoothedBitmap;
                        ambientSmoothedBitmap = nextSmoothed;
                        ambientBg.setImageBitmap(nextSmoothed);
                        if (oldSmoothed != null && oldSmoothed != nextSmoothed && !oldSmoothed.isRecycled()) {
                            oldSmoothed.recycle();
                        }
                    }
                }
            }, ambientHandler);
        } catch (IllegalArgumentException ignored) {
        }
    }

    // ---------- AUDIO ----------

    private static boolean isUsbInput(AudioDeviceInfo d) {
        return d.isSource() && (d.getType() == AudioDeviceInfo.TYPE_USB_DEVICE
                || d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET);
    }

    private final AudioDeviceCallback audioCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            for (AudioDeviceInfo d : added) {
                if (isUsbInput(d)) {
                    startAudio(d);
                    return;
                }
            }
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
            for (AudioDeviceInfo d : removed) {
                if (isUsbInput(d)) stopAudio();
            }
        }
    };

    private static boolean contains(int[] values, int x) {
        for (int v : values) if (v == x) return true;
        return false;
    }

    private void startAudio(AudioDeviceInfo device) {
        stopAudio();
        // Chip MS2109 mengaku 96kHz mono, padahal datanya 48kHz stereo
        boolean ms2109 = contains(device.getSampleRates(), 96000)
                && device.getChannelCounts().length == 1 && device.getChannelCounts()[0] == 1;
        audioRunning = true;
        audioThread = new Thread(() -> playAudio(device, ms2109));
        audioThread.start();
    }

    @SuppressWarnings("MissingPermission")
    private void playAudio(AudioDeviceInfo device, boolean ms2109) {
        AudioRecord record = null;
        AudioTrack track = null;
        try {
            int inRate = ms2109 ? 96000 : 48000;
            int inMask = ms2109 ? AudioFormat.CHANNEL_IN_MONO : AudioFormat.CHANNEL_IN_STEREO;
            int enc = AudioFormat.ENCODING_PCM_16BIT;
            int inBuf = AudioRecord.getMinBufferSize(inRate, inMask, enc) * 2;
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    inRate, inMask, enc, inBuf);
            record.setPreferredDevice(device);

            int outBuf = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, enc);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(48000)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(enc).build())
                    .setBufferSizeInBytes(outBuf)
                    .build();

            record.startRecording();
            track.play();
            byte[] data = new byte[1920]; // 10 ms
            while (audioRunning) {
                int n = record.read(data, 0, data.length);
                if (n < 0) break;
                track.write(data, 0, n);
            }
        } catch (Exception e) {
            runOnUiThread(() -> Toast.makeText(this,
                    "Audio gagal: " + e.getMessage(), Toast.LENGTH_LONG).show());
        } finally {
            if (record != null) record.release();
            if (track != null) track.release();
        }
    }

    private void stopAudio() {
        audioRunning = false;
        if (audioThread != null) {
            try {
                audioThread.join(500);
            } catch (InterruptedException ignored) {
            }
            audioThread = null;
        }
    }

    // ---------- VIDEO ----------

    private static int maxFps(Size s) {
        int best = 0;
        if (s.fpsList != null) {
            for (int f : s.fpsList) if (f <= 60 && f > best) best = f;
        }
        return best > 0 ? best : s.fps;
    }

    /** Urutan prioritas: MJPEG, fps tertinggi, 720p, lalu resolusi terbesar (maks 1080p). */
    private static long score(Size s) {
        if (s.width > 1920 || s.height > 1080) return 0;
        long mjpeg = s.type == 7 ? 1 : 0;
        long hd = (s.width == 1280 && s.height == 720) ? 1 : 0;
        return mjpeg * 1_000_000_000L + maxFps(s) * 10_000_000L
                + hd * 5_000_000L + (long) s.width * s.height;
    }

    private Size pickSize(List<Size> list) {
        if (list == null || list.isEmpty()) return null;
        Size best = list.get(0);
        for (Size s : list) if (score(s) > score(best)) best = s;
        // fps harus diisi eksplisit, kalau tidak dipakai fps bawaan (sering 30)
        return new Size(best.type, best.width, best.height, maxFps(best), best.fpsList);
    }

    private final ICameraHelper.StateCallback stateCallback = new ICameraHelper.StateCallback() {
        @Override
        public void onAttach(UsbDevice device) {
            helper.selectDevice(device);
        }

        @Override
        public void onDeviceOpen(UsbDevice device, boolean isFirstOpen) {
            helper.openCamera();
        }

        @Override
        public void onCameraOpen(UsbDevice device) {
            try {
                Size size = pickSize(helper.getSupportedSizeList());
                if (size != null) helper.setPreviewSize(size);
            } catch (Exception ignored) {
            }
            helper.startPreview();
            helper.addSurface(preview.getHolder().getSurface(), false);
            Size now = helper.getPreviewSize();
            runOnUiThread(() -> {
                status.setVisibility(View.GONE);
                if (now == null) return;
                videoW = now.width;
                videoH = now.height;
                fitPreview();
                Toast.makeText(MainActivity.this, now.width + "x" + now.height + " @ " + now.fps
                        + (now.type == 7 ? " MJPEG" : " YUY2"), Toast.LENGTH_LONG).show();
            });
        }

        @Override
        public void onCameraClose(UsbDevice device) {
            if (helper != null) helper.removeSurface(preview.getHolder().getSurface());
            runOnUiThread(() -> {
                status.setText("Silakan hubungkan perangkat USB OTG / HDMI Capture");
                status.setVisibility(View.VISIBLE);
            });
        }

        @Override
        public void onDeviceClose(UsbDevice device) {
            runOnUiThread(() -> {
                status.setText("Perangkat USB terputus. Silakan hubungkan kembali USB OTG / HDMI Capture");
                status.setVisibility(View.VISIBLE);
            });
        }

        @Override
        public void onDetach(UsbDevice device) {
            runOnUiThread(() -> {
                status.setText("Silakan hubungkan perangkat USB OTG / HDMI Capture");
                status.setVisibility(View.VISIBLE);
            });
        }

        @Override
        public void onCancel(UsbDevice device) {
        }
    };
}

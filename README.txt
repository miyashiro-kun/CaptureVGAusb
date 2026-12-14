# VGA Capture

Aplikasi Android berbasis Java menggunakan `UVCAndroid` (`com.herohan:UVCAndroid:1.0.5`) untuk menampilkan input video dan audio dari perangkat USB UVC / HDMI capture card dengan mode *full-screen* (termasuk area *cutout*/notch), penjagaan rasio aspek, *passthrough* audio USB, serta efek *ambient light* di belakang *preview*.

## Fitur Utama

* **UVC Video Preview:** Mendeteksi perangkat USB yang terhubung, memilih resolusi dan FPS terbaik (maksimal 1080p, memprioritaskan MJPEG dan FPS tertinggi), serta menampilkan *preview* pada `SurfaceView`.
* **Penjagaan Rasio Aspek (`fitPreview`):** Menyesuaikan ukuran `SurfaceView` agar menjaga rasio aspek sumber video tanpa distorsi gepeng.
* **Ambient Light Background:** Menyalin cuplikan *preview* melalui `PixelCopy` ke `ImageView` di latar belakang dengan peredupan warna dan efek *blur* (`RenderEffect` pada Android 12+ serta *upscale* bertahap pada versi sebelumnya).
* **USB Audio Passthrough:** Merekam audio dari perangkat input USB (`TYPE_USB_DEVICE` / `TYPE_USB_HEADSET`) dan memutarnya kembali ke output media, termasuk penanganan khusus *sample rate* / *channel* untuk chip MS2109.
* **Mode Layar Penuh Imersif:** Menyembunyikan *system bars*, menjaga layar tetap menyala (`FLAG_KEEP_SCREEN_ON`), dan memanfaatkan area *display cutout* pada Android 9+ (API 28+).

## Persyaratan & Konfigurasi Proyek

* **Namespace / Package:** `com.example.vgacapture` (`MainActivity.java`)
* **SDK:** `compileSdk 34`, `minSdk 23`, `targetSdk 34`
* **Java:** `JavaVersion.VERSION_1_8`
* **Izin Runtime (`AndroidManifest.xml`):**
  * `android.permission.CAMERA`
  * `android.permission.RECORD_AUDIO`

### Dependensi (`app/build.gradle`)

```groovy
dependencies {
    implementation 'androidx.appcompat:appcompat:1.6.1'
    implementation 'androidx.core:core:1.12.0'
    implementation 'com.herohan:UVCAndroid:1.0.5'

    constraints {
        implementation('org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.8.22') {
            because('kotlin-stdlib-jdk7 is now part of kotlin-stdlib')
        }
        implementation('org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.22') {
            because('kotlin-stdlib-jdk8 is now part of kotlin-stdlib')
        }
    }
}

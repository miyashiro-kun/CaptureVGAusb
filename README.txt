VGA Capture (UVC) - proyek Android Studio

1. Extract zip, lalu di Android Studio: File > Open > pilih folder VgaCapture.
2. Tunggu Gradle Sync selesai (perlu internet untuk unduh library).
   Jika diminta, izinkan Android Studio membuat Gradle wrapper / pakai Gradle 8.2.
3. Hubungkan HP via USB debugging, klik Run. Atau: Build > Build APK(s).
4. Colok capture card via OTG, izinkan akses USB dan kamera.

Jika ada error nama method di MainActivity.java, cocokkan dengan README
library: github.com/shiyinghan/UVCAndroid

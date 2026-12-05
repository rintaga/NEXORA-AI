# NEXORA AI — Native Android AI Assistant (ARM32 & ARM64)

**NEXORA AI** (`com.nexora.ai`) adalah aplikasi Android native berbahasa Java + komponen WebView JavaScript yang dioptimalkan untuk perangkat **ARM32 (`armeabi-v7a`)** dan **ARM64 (`arm64-v8a`)** dengan prioritas efisiensi pada perangkat **RAM 2 GB** (Android 8.0 API 26 hingga Android 16).

Repository resmi: `https://github.com/rintaga/NEXORA-AI`

## Fitur Utama
- **Antarmuka Modern**: Navigation Drawer, riwayat percakapan berpaginasi, kolom chat bawah, lampiran file & gambar, tombol mikrofon, dan **Model Selector** langsung di toolbar.
- **Sistem AI Fleksibel (BYOK)**: Mendukung OpenAI-Compatible, Google Gemini, dan Anthropic-Compatible dengan **Streaming SSE**, pengaturan Base URL, pergantian model tanpa ubah kode, serta penyimpanan API Key terenkripsi menggunakan **Android Keystore (AES-256-GCM)**.
- **Automatic Memory System**: AI mengusulkan fakta penting untuk disimpan, pengguna menyetujui atau menolak, lalu memori tersimpan di SQLite lokal (dapat dilihat, diedit, dihapus, dan dipakai ulang).
- **Projects**: Pisahkan percakapan, file terkait, memori project, dan instruksi AI khusus per project.
- **File Manager (SAF)**: Mendukung `TXT`, `PDF`, `DOCX`, `JSON`, `XML`, `ZIP`, `PNG`, `JPG`, `JPEG`, serta source code (`Java`, `JavaScript`, `Kotlin`, `C++`, `Python`) dengan konfirmasi pengguna sebelum dikirim ke API.
- **Code Assistant**: Mode khusus untuk analisis kode, debugging, perbaikan error, pembuatan kode, dan bantuan proyek Android dengan syntax highlighting JS.
- **Web Search**: Integrasi Search API / backend proxy (`backend/server.js`) atau DuckDuckGo Instant Answer, menyertakan link sumber ke konteks AI.
- **Voice Chat**: Speech-to-Text (`SpeechRecognizer`) dan Text-to-Speech (`TextToSpeech`) dengan default bahasa Indonesia (`id-ID`) dan pilihan bahasa lain.

## Struktur Repository
```text
NEXORA-AI/
├── .github/workflows/android.yml
├── app/
│   ├── build.gradle
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/web/
│       ├── java/com/nexora/ai/
│       └── res/
├── backend/
│   ├── package.json
│   └── server.js
├── docs/
│   └── ARCHITECTURE.md
├── build.gradle
├── settings.gradle
├── gradle.properties
└── README.md
```

## Cara Build melalui GitHub Actions
1. Push repository ini ke GitHub (`rintaga/NEXORA-AI`).
2. Workflow `.github/workflows/android.yml` akan otomatis berjalan saat `push` ke branch `main`/`master` atau melalui `workflow_dispatch`.
3. APK Debug (`armeabi-v7a`, `arm64-v8a`, dan `universal`) otomatis diunggah sebagai Artifact `nexora-ai-debug-apks`.
4. *(Opsional untuk Release APK)*: Tambahkan GitHub Secrets berikut di **Settings → Secrets and variables → Actions**:
   - `KEYSTORE_BASE64` (file `.jks`/`.keystore` yang di-encode base64)
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`

## Cara Build melalui Termux (Android)
Pastikan penyimpanan cukup (±2 GB) dan koneksi internet aktif:
```bash
pkg update && pkg upgrade -y
pkg install -y openjdk-17 gradle git wget unzip

git clone https://github.com/rintaga/NEXORA-AI.git
cd NEXORA-AI

# Siapkan Android SDK Command-Line Tools jika belum ada
mkdir -p $HOME/android-sdk/cmdline-tools
cd $HOME/android-sdk/cmdline-tools
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -O cmdtools.zip
unzip cmdtools.zip && mv cmdline-tools latest

export ANDROID_HOME=$HOME/android-sdk
export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools

yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

cd ~/NEXORA-AI
gradle assembleDebug --no-daemon
```
Hasil APK akan tersedia di `app/build/outputs/apk/debug/`.

## Keamanan
- Jangan pernah menanam API Key pribadi atau file `.keystore` ke dalam repository.
- Database SQLite (`nexora_ai.db`) hanya menyimpan metadata dan teks non-rahasia; seluruh API Key tersimpan terenkripsi di Android Keystore.

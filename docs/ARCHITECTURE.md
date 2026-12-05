# Arsitektur NEXORA AI

## 1. Desain Ringan untuk ARM32 & RAM 2 GB
- **Native Java UI**: Seluruh navigasi, input chat, database, file picker, dan voice chat dibangun dengan Android SDK Java tanpa framework web berat.
- **WebView Terkontrol**: `WebView` + `nexora_bridge.js` hanya dipakai saat pengguna membuka pratinjau Markdown/Code Assistant dan langsung di-`destroy()` saat dialog ditutup.
- **Pagination SQLite**: `NexoraRepository.getMessagesPage()` memuat maksimal 20 pesan per halaman (`LIMIT 20 OFFSET ?`) dengan indeks `(conversation_id, created_at)`.
- **Memory-Safe File Processing**: Gambar di-downsample ke maks `1024px` (`Bitmap.recycle()` segera dipanggil) dan pembacaan teks dibatasi `32.000` karakter.

## 2. Keamanan API Key
- API Key AI dan Search API Key **tidak pernah** disimpan di SQLite maupun source code.
- `KeystoreManager` membuat kunci `AES-256-GCM` di `AndroidKeyStore` dan menyimpan ciphertext + IV di `SharedPreferences` privat (`allowBackup=false`).

## 3. Sistem Memori Otomatis
- AI menyisipkan tag `[MEMORY_PROPOSAL: ...]` hanya bila mendeteksi fakta jangka panjang yang relevan.
- Aplikasi menampilkan banner persetujuan (`Simpan Memori` / `Tolak`) sebelum menulis ke tabel `memories`.

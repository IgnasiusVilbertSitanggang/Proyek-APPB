# Menjalankan APPB Java secara lokal

Ekstrak seluruh ZIP, lalu buka terminal di folder `APPB-Java` yang berisi `package.json`, `basis-data`, `backend`, dan `frontend`.

Siapkan JDK 21, Node.js 22.22 atau lebih baru beserta npm, dan MySQL Server 8.4 yang sudah menyala. Cek JDK dengan `javac -version` dan Node.js dengan `node -v`. Gradle Wrapper sudah tersedia di folder `backend`. Pemasangan pertama memerlukan koneksi internet untuk mengunduh dependensi.

## 1. Siapkan database

Jika schema `appb` sudah berisi tabel dan data dari versi APPB Java sebelumnya dengan struktur yang sama, langsung ke langkah 2. Untuk membuka riwayat di **Laporan Saya**, gunakan browser dan alamat frontend yang sama seperti saat membuat laporan. Jika ada foto lama, salin folder `backend/uploads` dari proyek sebelumnya atau arahkan `UPLOAD_DIR` ke folder foto yang sudah dipakai.

Untuk pemasangan baru, buka klien MySQL dari folder `APPB-Java`.

```sh
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u root -p
```

Masukkan kata sandi MySQL. Di prompt `mysql>`, jalankan perintah berikut secara berurutan.

```sql
CREATE DATABASE appb CHARACTER SET utf8mb4;
USE appb;
SOURCE basis-data/01_buat_tabel_appb.sql
SOURCE basis-data/03_isi_data_awal_appb.sql
SELECT COUNT(*) AS jumlah_laporan FROM laporan_bencana;
```

Hasil untuk pemasangan baru adalah **25 laporan**. Jika memakai MySQL Workbench, buat dan pilih schema `appb`, lalu buka dan jalankan file `01` dan `03` dengan urutan yang sama.

File `02_hapus_tabel_appb.sql` hanya untuk **reset**. Menjalankannya akan menghapus seluruh tabel APPB beserta isinya dari schema yang dipilih.

## 2. Sambungkan backend ke MySQL

Konfigurasi bawaan di `backend/src/main/resources/application.properties` menghubungkan aplikasi ke `127.0.0.1:3306/appb` dengan akun MySQL `appb` dan kata sandi `appb_pass`. Pilih salah satu cara berikut.

- **Menggunakan akun bawaan untuk demo.** Jika akun ini belum ada, jalankan dua perintah berikut di MySQL sebagai administrator. Akun ini hanya memerlukan akses ke schema `appb`.

  ```sql
  CREATE USER 'appb'@'127.0.0.1' IDENTIFIED BY 'appb_pass';
  GRANT SELECT, INSERT, UPDATE, DELETE ON appb.* TO 'appb'@'127.0.0.1';
  ```

- **Menggunakan akun MySQL yang sudah ada.** Di PowerShell yang akan menjalankan backend, atur variabel berikut. Ganti kedua nilai dengan akun MySQL yang memiliki akses ke schema `appb`. Jika nama schema, alamat, atau port berbeda, atur juga `DB_NAME`, `DB_HOST`, atau `DB_PORT` di terminal yang sama.

  ```powershell
  $env:DB_USER = 'nama_user_mysql'
  $env:DB_PASSWORD = 'kata_sandi_mysql'
  ```

Ketik `exit` untuk keluar dari prompt MySQL sebelum menjalankan perintah terminal.

## 3. Jalankan aplikasi

**Windows, terminal pertama (PowerShell)** — dari folder `APPB-Java`, jalankan backend.

```powershell
cd backend
.\gradlew.bat bootRun
```

**Windows, terminal kedua (PowerShell)** — buka kembali folder `APPB-Java`. Pasang dependensi sekali dan jalankan frontend.

```powershell
npm.cmd ci
npm.cmd run dev -w frontend
```

**Linux atau macOS** — dari folder `APPB-Java`, kedua layanan juga dapat dijalankan dalam satu terminal.

```sh
npm ci
npm run dev
```

Buka [APPB](http://127.0.0.1:5173). Untuk memeriksa koneksi dari frontend hingga MySQL, buka [cek koneksi](http://127.0.0.1:5173/api/cek). Respons yang diharapkan adalah `{"siap":true}`. Port frontend adalah `5173` dan port backend adalah `3000`. Kedua layanan memakai alamat lokal `127.0.0.1`. Tekan `Ctrl+C` di terminal yang menjalankan layanan untuk menghentikannya.

## 4. Coba alur utama

| Peran | Username demo | Kata sandi demo |
|---|---|---|
| Warga | Buka **Lapor Bencana** tanpa login | — |
| Admin | `admin_demo` | `AppbDemo2026!` |
| Petugas | `petugas_makassar_demo` | `AppbDemo2026!` |
| Relawan | `relawan_makassar_demo` | `AppbDemo2026!` |

Pada versi demo ini, kolom `password` akun admin, petugas, dan relawan menyimpan teks yang dimasukkan. Gunakan akun dan kata sandi fiktif untuk berkas yang dibagikan ke kelompok.

1. Pada data awal, buat laporan **Gempa Bumi** di Sulawesi Selatan → Kota Makassar → Mariso → Bontorannu. Isikan judul, alamat, dan deskripsi. Catat nomor laporan setelah terkirim.
2. Masuk sebagai petugas. Buka **Verifikasi**, pilih laporan tadi, lalu klik **Verifikasi (Jadikan Resmi)**. Laporan akan muncul di **Laporan Publik** dengan status **Belum Ditangani**. Antrean yang sudah terbuka diperbarui otomatis setiap 10 detik.
3. Masuk sebagai relawan, buka **Laporan Wilayah**, lalu perbarui status penanganan. Implementasi Java ini menentukan cakupan daftar laporan wilayah berdasarkan provinsi penugasan.
4. Untuk mencoba impor, masuk sebagai admin, buka **Impor Data**, dan pilih jenis data sebelum mengunduh template. Untuk akun petugas atau relawan, gunakan username baru dan isi status dengan `Aktif` atau `Nonaktif`. Huruf besar dan kecil diterima, termasuk `aktif` seperti pada contoh CSV kelompok. Gunakan CSV UTF-8 dengan pemisah koma atau XLSX. Klik **Validasi berkas**, periksa hasilnya, lalu klik **Simpan baris valid**.

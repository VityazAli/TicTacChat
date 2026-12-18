# TicTacChat

Game tic-tac-toe online dua pemain dengan ruang obrolan, dibangun dengan Java: GUI Swing, komunikasi socket TCP, dan database SQLite. Proyek ini adalah Final Exam mata kuliah Object-Oriented Programming (Team Project, dikerjakan secara individu).

- Penulis: [NAMA, NIM]
- Mata kuliah: [NAMA MATA KULIAH, KAMPUS, SEMESTER]
- Repository: [URL GITHUB]

## Fitur

- Registrasi dan login dengan password yang disimpan sebagai hash SHA-256 dengan salt
- Lobby dengan daftar pemain online (status bebas atau sibuk) dan chat umum
- Tantangan 1 lawan 1 yang bisa diterima, ditolak, atau kedaluwarsa setelah 30 detik
- Permainan tic-tac-toe bergiliran, dengan server sebagai wasit
- Chat khusus di dalam room, tombol menyerah, dan leaderboard yang tersimpan di database
- Deteksi putus koneksi dua arah: server tahu saat client mati, client tahu saat server mati

## Persyaratan

| Kebutuhan | Versi |
|---|---|
| JDK | 17 atau lebih baru |
| Maven | 3.8 atau lebih baru |
| Sistem operasi | Windows, macOS, atau Linux dengan layar grafis untuk GUI |

Tidak perlu memasang server database. SQLite berjalan sebagai satu berkas dan drivernya diunduh otomatis oleh Maven.

## Instalasi

```bash
git clone [URL GITHUB]
cd TicTacChat
mvn compile
```

Jika perintah `mvn` atau `java` tidak dikenali, pasang JDK dan Maven lalu pastikan keduanya ada di `PATH`. Cek dengan `java -version` dan `mvn -version`.

## Menjalankan

Urutan wajib: server dulu, baru client.

### 1. Server

```bash
mvn compile exec:java -Dexec.mainClass="com.tictacchat.server.GameServer"
```

Argumen opsional: port dan lokasi berkas database (bawaan `5000` dan `tictacchat.db`).

```bash
mvn compile exec:java -Dexec.mainClass="com.tictacchat.server.GameServer" -Dexec.args="6000 data.db"
```

Hentikan server dengan Ctrl+C. Semua client akan diberi tahu.

### 2. Client dengan GUI

Jalankan di terminal terpisah, satu kali per pemain.

```bash
mvn compile exec:java -Dexec.mainClass="com.tictacchat.gui.TicTacChatApp"
```

### 3. Client konsol (untuk uji manual)

```bash
mvn compile exec:java -Dexec.mainClass="com.tictacchat.client.ConsoleClient" -Dexec.args="localhost 5000"
```

Di client konsol kamu mengetik perintah protokol langsung, misalnya `LOGIN andi rahasia`. Ketik `/quit` untuk keluar.

### Menjalankan lewat VS Code

Buka folder proyek, pasang ekstensi "Extension Pack for Java", lalu klik Run di atas method `main` pada `GameServer` dan `TicTacChatApp`.

### Bermain dari dua komputer

Jalankan server di satu komputer dalam jaringan yang sama. Cari alamat IP komputer itu (misalnya `192.168.1.10`), lalu isi kolom Host di layar login client dengan alamat tersebut. Pastikan firewall mengizinkan port 5000.

## Panduan pengguna

1. **Daftar.** Isi host, port, username, dan password di layar login, lalu klik Daftar. Setelah berhasil, kamu langsung masuk ke lobby.
2. **Masuk.** Untuk akun yang sudah ada, klik Masuk.
3. **Lobby.** Daftar pemain online ada di kiri, leaderboard di bawahnya, chat umum di tengah.
4. **Menantang.** Pilih pemain berstatus bebas, lalu klik Tantang. Penerima melihat bar kuning dengan tombol Terima dan Tolak.
5. **Bermain.** Penantang selalu menjadi X dan jalan lebih dulu. Klik kotak kosong saat tulisan "Giliranmu" tampil.
6. **Selama game.** Gunakan kotak chat di kanan untuk mengobrol dengan lawan. Tombol Menyerah memberi kemenangan ke lawan.
7. **Selesai.** Hasil tampil di atas papan. Klik "Kembali ke lobby" untuk bermain lagi. Skor tercatat otomatis.
8. **Keluar.** Klik Keluar di lobby.

Aturan isian: username 3 sampai 16 karakter, hanya huruf dan angka, dan huruf besar kecil dianggap berbeda. Password 4 sampai 32 karakter tanpa spasi.

## Arsitektur

```
 [GUI Swing] <-> [NetworkClient] ==== TCP, teks per baris ==== [ClientHandler] <-> [RoomManager] <-> [GameSession]
                                                                                          |
                                                                                    [UserStore] <-> SQLite
```

Server adalah wasit. Client hanya mengirim niat langkah, dan server yang memvalidasi giliran serta kotak kosong, sehingga client yang dimodifikasi tidak bisa curang.

| Paket | Tanggung jawab |
|---|---|
| `game` | Papan dan aturan permainan, tanpa ketergantungan jaringan |
| `protocol` | Format pesan yang dipakai bersama oleh server dan client |
| `db` | Akun, hash password, dan statistik (antarmuka `UserStore`, implementasi SQLite dan memori) |
| `server` | Penerima koneksi, satu thread per client, lobby, tantangan, dan room |
| `client` | Koneksi, thread pembaca, PING otomatis, deteksi server mati |
| `gui` | Layar login, lobby, permainan, dan chat |

## Ringkasan protokol

Satu pesan satu baris, UTF-8, kolom dipisah satu spasi, maksimal 4096 karakter.

| Arah | Pesan |
|---|---|
| Client ke server | `REGISTER`, `LOGIN`, `LOGOUT`, `LIST`, `CHALLENGE`, `ACCEPT`, `DECLINE`, `MOVE`, `RESIGN`, `CHAT_ALL`, `CHAT_ROOM`, `LEADERBOARD`, `PING` |
| Server ke client | `OK`, `ERR`, `PLAYERS`, `INVITE`, `INVITE_DECLINED`, `START`, `BOARD`, `TURN`, `RESULT`, `OPPONENT_LEFT`, `CHAT_ALL`, `CHAT_ROOM`, `LEADERBOARD`, `PONG`, `SHUTDOWN` |

Contoh satu sesi:

```
C: LOGIN andi rahasia          S: OK LOGIN
C: CHALLENGE budi              S: OK CHALLENGE
(budi menerima)                S: START X budi / BOARD ......... / TURN X
C: MOVE 1 1                    S: BOARD ....X.... / TURN O
```

Spesifikasi lengkap, kode error, dan state machine ada di folder `docs/`.

## Pengujian

```bash
mvn test
```

| Jenis | Isi |
|---|---|
| Unit test | Logika papan dan sesi, parsing dan format protokol, penyimpanan akun |
| Stub | `InMemoryUserStore` menggantikan database, server palsu menguji `NetworkClient` |
| Kontrak | Test yang sama dijalankan terhadap implementasi memori dan SQLite |
| Integrasi | Server dan client sungguhan lewat socket localhost: satu game penuh, kode error, disconnect |
| Multithreaded | 30 client login bersamaan, 20 pendaftaran dan pencatatan skor bersamaan |
| Kegagalan | Database mati saat login atau saat menyimpan skor |
| Terdistribusi | Manual: server dan client di komputer berbeda, hasil dicatat di laporan |

GUI diuji secara manual dengan skenario di bagian troubleshooting dan di laporan.

## Kriteria performa

Target rancangan. Hasil pengukuran yang sebenarnya ada di laporan, bagian analisis.

| Kriteria | Target |
|---|---|
| Latensi pesan pada jaringan lokal | di bawah 200 ms |
| Jumlah client bersamaan | minimal 50 tanpa crash |
| Server mati terdeteksi client | maksimal 10 detik |
| Client mati terdeteksi server | maksimal 15 detik |
| Pesan rusak atau langkah ilegal | tidak menjatuhkan server |
| GUI | tidak membeku saat jaringan lambat |

## Troubleshooting

| Gejala | Penyebab dan solusi |
|---|---|
| `Address already in use` saat menjalankan server | Port 5000 dipakai program lain atau server lama masih hidup. Tutup yang lama atau pakai port lain: `-Dexec.args="6000"` |
| "Tidak bisa terhubung ke ..." di layar login | Server belum jalan, host atau port salah, atau firewall memblokir. Jalankan server dulu dan periksa isian |
| "Driver SQLite tidak ditemukan" | Dependensi belum terunduh. Jalankan `mvn compile` dengan koneksi internet |
| "Database tidak bisa dibuka" | Folder tujuan berkas `.db` tidak ada atau tidak bisa ditulis. Pakai lokasi lain lewat argumen kedua server |
| Error 203 "Akun sudah login di tempat lain" | Akun masih tercatat online. Jika client sebelumnya mati mendadak, tunggu sampai 15 detik lalu coba lagi |
| Error 201 | Username atau password salah. Username membedakan huruf besar dan kecil |
| Error 202 | Username sudah dipakai. Pilih nama lain |
| Dialog "Koneksi ke server hilang" | Server mati atau jaringan putus. Nyalakan server, lalu login ulang. Permainan yang berjalan tidak dilanjutkan |
| Tombol Tantang tidak bisa diklik | Pemain yang dipilih berstatus sibuk, atau kamu sedang menunggu jawaban atau punya undangan masuk |
| Tidak ada jendela saat menjalankan GUI | Lingkungan tanpa layar (SSH atau server). Jalankan di komputer dengan desktop, atau pakai `ConsoleClient` |
| `mvn` atau `java` tidak dikenali | Pasang JDK 17+ dan Maven, lalu tambahkan ke `PATH` |
| Karakter aneh di konsol Windows | Jalankan `chcp 65001` sebelum menjalankan program |

## Batasan yang diketahui

- Komunikasi belum terenkripsi. Password dikirim sebagai teks biasa lewat TCP, jadi gunakan hanya di jaringan tepercaya. Pengembangan lanjutan: TLS dengan `SSLServerSocket`.
- Tidak ada fitur masuk kembali ke game yang terputus. Pemain yang terputus dianggap kalah.
- Setiap pemain hanya bisa berada di satu game pada satu waktu.
- Seluruh keadaan lobby dilindungi satu lock, cukup untuk puluhan pemain tetapi bukan untuk ribuan.
- Belum ada riwayat pertandingan, spectator, atau rematch.

## Struktur repository

```
TicTacChat/
├── pom.xml
├── README.md
├── src/
│   ├── main/java/com/tictacchat/
│   │   ├── game/
│   │   ├── protocol/
│   │   ├── db/
│   │   ├── server/
│   │   ├── client/
│   │   └── gui/
│   └── test/java/com/tictacchat/
│       ├── game/
│       ├── protocol/
│       ├── db/
│       └── integration/
└── docs/
    ├── spesifikasi-protokol
    ├── flowchart/
    └── laporan
```

## Lisensi

[PILIH LISENSI ATAU TULIS "Dibuat untuk keperluan akademik."]

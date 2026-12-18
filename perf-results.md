# Hasil pengukuran performa TicTacChat

- Tanggal: 2026-12-18T19:08:44
- Java: 25.0.4.1 (Eclipse Adoptium)
- OS: Windows 11 10.0 (amd64)
- CPU: 16 core logis
- Memori maksimum JVM: 4022 MB
- Mode: server tertanam dengan SQLite, satu JVM dengan semua client

## Pengukuran beban


### 10 client bersamaan

- Login berhasil: 10 dari 10 (gagal: 0)
- Waktu sampai semua client masuk lobby: 0.08 detik
- PING tanpa jawaban: 0 dari 300
- Pesan chat yang tidak sampai: 0 dari 135
- Game selesai: 5 dari 5 game serentak

| Pengukuran | Sampel | Min (ms) | Rata-rata (ms) | Median (ms) | P95 (ms) | P99 (ms) | Maks (ms) |
|---|---|---|---|---|---|---|---|
| Register + login per client | 10 | 28.67 | 45.39 | 40.05 | 80.75 | 80.75 | 80.75 |
| PING ke PONG | 300 | 0.04 | 0.16 | 0.08 | 0.40 | 0.56 | 0.76 |
| Chat lobby, per penerima | 135 | 0.22 | 0.74 | 0.76 | 1.14 | 1.22 | 1.28 |
| Chat lobby, sampai ke semua penerima | 15 | 0.33 | 0.91 | 1.01 | 1.28 | 1.28 | 1.28 |
| Satu game penuh (5 langkah) | 5 | 8.67 | 21.71 | 22.17 | 33.45 | 33.45 | 33.45 |

### 25 client bersamaan

- Login berhasil: 25 dari 25 (gagal: 0)
- Waktu sampai semua client masuk lobby: 1.27 detik
- PING tanpa jawaban: 0 dari 750
- Pesan chat yang tidak sampai: 0 dari 360
- Game selesai: 12 dari 12 game serentak

| Pengukuran | Sampel | Min (ms) | Rata-rata (ms) | Median (ms) | P95 (ms) | P99 (ms) | Maks (ms) |
|---|---|---|---|---|---|---|---|
| Register + login per client | 25 | 18.37 | 373.49 | 152.52 | 1166.36 | 1264.30 | 1264.30 |
| PING ke PONG | 750 | 0.03 | 0.10 | 0.05 | 0.31 | 0.59 | 1.17 |
| Chat lobby, per penerima | 360 | 0.16 | 0.85 | 0.86 | 1.42 | 1.61 | 1.72 |
| Chat lobby, sampai ke semua penerima | 15 | 0.42 | 1.25 | 1.36 | 1.72 | 1.72 | 1.72 |
| Satu game penuh (5 langkah) | 12 | 14.06 | 49.67 | 47.06 | 82.11 | 82.11 | 82.11 |

### 50 client bersamaan

- Login berhasil: 50 dari 50 (gagal: 0)
- Waktu sampai semua client masuk lobby: 0.79 detik
- PING tanpa jawaban: 0 dari 1500
- Pesan chat yang tidak sampai: 0 dari 735
- Game selesai: 25 dari 25 game serentak

| Pengukuran | Sampel | Min (ms) | Rata-rata (ms) | Median (ms) | P95 (ms) | P99 (ms) | Maks (ms) |
|---|---|---|---|---|---|---|---|
| Register + login per client | 50 | 24.87 | 190.96 | 88.02 | 673.40 | 785.61 | 785.61 |
| PING ke PONG | 1500 | 0.02 | 0.06 | 0.03 | 0.18 | 0.26 | 0.59 |
| Chat lobby, per penerima | 735 | 0.13 | 1.16 | 1.14 | 2.02 | 2.21 | 2.43 |
| Chat lobby, sampai ke semua penerima | 15 | 0.54 | 1.91 | 2.07 | 2.43 | 2.43 | 2.43 |
| Satu game penuh (5 langkah) | 25 | 28.11 | 106.90 | 107.49 | 172.86 | 178.77 | 178.77 |

## Pengukuran deteksi kegagalan

| Skenario | Terukur | Target |
|---|---|---|
| Server berhenti terencana (SHUTDOWN) | 1 ms | segera |
| Server membeku (tanpa respons) | 10.00 detik | maksimal 10 detik |
| Client mati mendadak saat bermain (10 percobaan) | rata-rata 0.1 ms, maks 0.2 ms | segera |
| Client diam tanpa data | 15.00 detik | maksimal 15 detik |

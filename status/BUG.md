# Daftar Bug

Diperbarui: 22 Desember 2026

## Terbuka: ada di Stoky yang dipakai sekarang

| ID | Tingkat | Masalah | Dasar temuan |
|---|---|---|---|
| B-01 | High | Data tersimpan yang tidak bisa dibaca diganti data contoh lalu disimpan, sehingga stok asli hilang (`www/js/09-init.js`). Cegah dengan Backup JSON rutin. | Pembacaan kode, belum direproduksi di HP |
| B-02 | Medium | CSV berjudul kolom tetapi tanpa kolom SKU memakai kolom pertama (nama) sebagai SKU (`08-csv-import.js`). Sementara: sertakan kolom SKU atau pakai template. | Terbukti lewat tes |
| B-03 | Low | Nama barang berisi spasi saja bisa tersimpan sebagai nama kosong. | Pembacaan kode |
| B-04 | Low | Kasir boleh menjual melebihi stok tanpa peringatan; stok menjadi 0. | Pembacaan kode |

Rust sengaja meniru B-02, B-03, dan B-04. B-01 tidak ditiru: Rust mengembalikan galat.

## Belum dipastikan

| ID | Masalah |
|---|---|
| C-01 | Lengkungan gelap menimpa judul di layar Home pada potret emulator (terlihat lagi 22 Des, commit 40b5626). Perlu dibandingkan dengan Stoky asli di HP. |

## Terbuka: proyek migrasi

| ID | Masalah |
|---|---|
| M-01 | Secret `AI_APP_TOKEN` belum diisi di repo ini; bila Worker mewajibkan token, baca nota AI ditolak. |
| M-02 | Urutan daftar barang kembar untuk nama ber-huruf non-Latin bisa berbeda dari JavaScript (hanya urutan tampil). |
| M-03 | `backend-py` belum mengikuti Worker versi banyak API key. |
| M-04 | APK uji ditandatangani kunci debug yang berbeda tiap build: backup, copot, baru pasang build baru. |
| M-05 | Belum ada pengujian di HP sungguhan. |

## Sudah diperbaiki

| Masalah | Keterangan |
|---|---|
| Rust gagal mengenali merek di teks berhuruf seperti "é" | Batas kata regex disamakan dengan JavaScript |
| Filter 5.000 barang lambat | Hasil pengenalan merek disimpan |
| Isi SKU massal lambat pada data besar | Nomor terakhir dihitung sekali |
| Pemeriksaan data uji di CI tidak bisa gagal | Perintah cadangan yang menutupi kegagalan dihapus |
| Warning Node 20 di CI | Action dinaikkan ke versi terbaru |

## Keamanan

Token GitHub yang dipakai selama pengerjaan pernah dibagikan lewat chat. Cabut (revoke) setelah pekerjaan selesai.

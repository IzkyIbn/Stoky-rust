// Daftar stok, filter, pencarian, analitik, riwayat
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      const thresholdLow = it => Math.max(0, Math.floor(Number(it?.min_qty ?? stockSettings.low) || 0));
      const thresholdSafe = it => Math.max(thresholdLow(it) + 1, Math.floor(Number(it?.safe_qty ?? stockSettings.safe) || 0));
      const statusOf = it => {
        const qty = Math.max(0, Number(it?.qty) || 0);
        if (qty <= 0) return 'OUT';
        if (qty <= thresholdLow(it)) return 'LOW';
        if (qty < thresholdSafe(it)) return 'WATCH';
        return 'OK';
      };
      const statusLabel = status => ({ OUT: 'Habis', LOW: 'Menipis', WATCH: 'Belum aman', OK: 'Aman' }[status] || '—');

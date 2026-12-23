// Utilitas CSV dipakai bersama oleh impor, ekspor, template, dan uji regresi.
      const parseCsvRows = (text, delimiter) => {
        const src = String(text ?? '').replace(/^\uFEFF/, '');
        const rows = []; let row = [], value = '', quoted = false;
        for (let i = 0; i < src.length; i++) {
          const ch = src[i];
          if (quoted) {
            if (ch === '"' && src[i + 1] === '"') { value += '"'; i++; }
            else if (ch === '"') quoted = false;
            else value += ch;
            continue;
          }
          if (ch === '"' && value.trim() === '') { value = ''; quoted = true; continue; }
          if (ch === delimiter) { row.push(value.trim()); value = ''; continue; }
          if (ch === '\n' || ch === '\r') {
            row.push(value.trim()); value = '';
            if (row.some(cell => cell.trim() !== '')) rows.push(row);
            row = [];
            if (ch === '\r' && src[i + 1] === '\n') i++;
            continue;
          }
          value += ch;
        }
        if (quoted) throw new Error('CSV tidak valid: tanda kutip belum ditutup.');
        row.push(value.trim());
        if (row.some(cell => cell.trim() !== '')) rows.push(row);
        return rows;
      };
      const detectCsvDelimiter = text => {
        const candidates = [',', ';', '\t'];
        let best = ',', bestColumns = 0;
        for (const delimiter of candidates) {
          try {
            const columns = parseCsvRows(text, delimiter)[0]?.length || 0;
            if (columns > bestColumns) { best = delimiter; bestColumns = columns; }
          } catch (_) {}
        }
        return best;
      };
      const serializeCsv = (rows, delimiter = ';') => rows.map(row => row.map(value => `"${String(value ?? '').replace(/"/g, '""')}"`).join(delimiter)).join('\r\n');
      const sanitizeCsvFilename = name => {
        let base = String(name ?? '').trim().replace(/\.csv$/i, '');
        base = base.replace(/[<>:"/\\|?*\u0000-\u001F\u007F]/g, '-').replace(/\s+/g, '-').replace(/-+/g, '-').replace(/^\.+|[. -]+$/g, '').slice(0, 96).replace(/[. -]+$/g, '');
        if (!base) return '';
        if (/^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i.test(base)) base = `stok-${base}`;
        return `${base}.csv`;
      };
      const buildStockCsvTemplate = () => serializeCsv([
        ['SKU', 'Nama', 'Kategori', 'Merek HP', 'Merek Part', 'Stok', 'Menipis ≤', 'Aman ≥', 'Modal', 'Jual'],
        ['', '', '', '', '', '', '', '', '', '']
      ], ',') + '\r\n';

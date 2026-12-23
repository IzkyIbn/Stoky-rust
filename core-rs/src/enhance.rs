//! Pengolahan piksel RGBA foto nota: port dari 06c-image-enhance.js dan varian OCR di 06-receipt-ocr.js.
//! Penskalaan dan kompresi JPEG tetap tugas sisi Android/kanvas; modul ini hanya menerima piksel mentah.

/// Penulisan ke Uint8ClampedArray: dijepit 0..255, setengah dibulatkan ke genap.
fn clamp(v: f64) -> u8 {
    v.clamp(0.0, 255.0).round_ties_even() as u8
}

/// Math.round untuk nilai tidak negatif setelah dijepit 0..255.
fn round_byte(v: f64) -> u8 {
    (v + 0.5).floor().clamp(0.0, 255.0) as u8
}

fn luma(p: &[u8]) -> f64 {
    0.299 * p[0] as f64 + 0.587 * p[1] as f64 + 0.114 * p[2] as f64
}

fn lum_of(rgba: &[u8], n: usize) -> Vec<f32> {
    rgba.chunks_exact(4).take(n).map(|p| luma(p) as f32).collect()
}

fn percentile(hist: &[u32; 256], total: usize, frac: f64) -> i32 {
    let target = total as f64 * frac;
    let mut acc = 0f64;
    for (v, c) in hist.iter().enumerate() {
        acc += *c as f64;
        if acc >= target {
            return v as i32;
        }
    }
    255
}

fn histogram(lum: &[f32]) -> [u32; 256] {
    let mut hist = [0u32; 256];
    for v in lum {
        hist[((*v as f64 + 0.5) as usize).min(255)] += 1;
    }
    hist
}

fn fits(rgba: &[u8], w: usize, h: usize) -> bool {
    w.checked_mul(h).and_then(|n| n.checked_mul(4)).is_some_and(|n| n > 0 && rgba.len() == n)
}

pub fn edge_sharpness(rgba: &[u8], w: usize, h: usize) -> f64 {
    if w <= 2 || h <= 2 || !fits(rgba, w, h) {
        return 0.0;
    }
    let lum = lum_of(rgba, w * h);
    let hist = histogram(&lum);
    let range = percentile(&hist, lum.len(), 0.995) - percentile(&hist, lum.len(), 0.005);
    if range < 20 {
        return 0.0;
    }
    let mut mag = [0u32; 256];
    for y in 0..h - 1 {
        for x in 0..w - 1 {
            let i = y * w + x;
            let d = (lum[i + 1] as f64 - lum[i] as f64).abs().max((lum[i + w] as f64 - lum[i] as f64).abs());
            mag[((d + 0.5) as usize).min(255)] += 1;
        }
    }
    percentile(&mag, (w - 1) * (h - 1), 0.97) as f64 / range as f64
}

pub fn classify_blur(s: f64) -> &'static str {
    if s >= 0.55 {
        "sharp"
    } else if s >= 0.30 {
        "soft"
    } else {
        "blurry"
    }
}

pub fn stretch_contrast(rgba: &mut [u8], w: usize, h: usize) -> bool {
    if !fits(rgba, w, h) {
        return false;
    }
    let lum = lum_of(rgba, w * h);
    let hist = histogram(&lum);
    let (lo, hi) = (percentile(&hist, lum.len(), 0.005), percentile(&hist, lum.len(), 0.995));
    if !(30..=235).contains(&(hi - lo)) {
        return false;
    }
    let gain = 255.0 / (hi - lo) as f64;
    let lut: Vec<u8> = (0..256).map(|v| round_byte((v - lo) as f64 * gain)).collect();
    for p in rgba.chunks_exact_mut(4) {
        for c in &mut p[..3] {
            *c = lut[*c as usize];
        }
    }
    true
}

fn blur_line(src: &[f32], dst: &mut [f32], len: usize, stride: usize, offset: usize, r: usize) {
    let last = len as isize - 1;
    let at = |i: isize| src[offset + i.clamp(0, last) as usize * stride] as f64;
    let (r, div) = (r as isize, (2 * r + 1) as f64);
    let mut sum = 0f64;
    for i in -r..=r {
        sum += at(i);
    }
    for i in 0..len as isize {
        dst[offset + i as usize * stride] = (sum / div) as f32;
        sum += at(i + r + 1) - at(i - r);
    }
}

pub fn unsharp_mask(rgba: &mut [u8], w: usize, h: usize, amount: f64, radius: f64, threshold: f64) {
    if !fits(rgba, w, h) {
        return;
    }
    let r = ((radius + 0.5).floor() as usize).max(1);
    let lum = lum_of(rgba, w * h);
    let mut a = lum.clone();
    let mut b = vec![0f32; lum.len()];
    for _ in 0..2 {
        for y in 0..h {
            blur_line(&a, &mut b, w, 1, y * w, r);
        }
        for x in 0..w {
            blur_line(&b, &mut a, h, w, x, r);
        }
    }
    for (i, p) in rgba.chunks_exact_mut(4).enumerate() {
        let d = lum[i] as f64 - a[i] as f64;
        if d <= threshold && d >= -threshold {
            continue;
        }
        for c in &mut p[..3] {
            *c = clamp(*c as f64 + d * amount);
        }
    }
}

pub fn enhance_scale(longest: f64) -> f64 {
    if longest.is_nan() || longest <= 0.0 {
        1.0
    } else if longest < 1500.0 {
        (1800.0 / longest).min(4.0)
    } else if longest > 2200.0 {
        2200.0 / longest
    } else {
        1.0
    }
}

/// Mengubah piksel di tempat; mengembalikan (tingkat, kontras diregangkan, kekuatan).
pub fn enhance_rgba(rgba: &mut [u8], w: usize, h: usize, level: &str, scale: f64) -> (&'static str, bool, f64) {
    let (level, amount) = match level {
        "sharp" => ("sharp", 0.5),
        "blurry" => ("blurry", 1.6),
        _ => ("soft", 1.0),
    };
    let stretched = stretch_contrast(rgba, w, h);
    let scale = if scale == 0.0 || scale.is_nan() { 1.0 } else { scale };
    unsharp_mask(rgba, w, h, amount, (scale * 0.6).clamp(1.0, 3.0), 3.0);
    (level, stretched, amount)
}

/// Dua varian untuk OCR: abu-abu berkontras, lalu hitam-putih dengan ambang Otsu.
pub fn ocr_variants(rgba: &[u8]) -> (Vec<u8>, Vec<u8>) {
    let mut gray = rgba.to_vec();
    let mut hist = [0u64; 256];
    for p in gray.chunks_exact_mut(4) {
        let v = round_byte((luma(p) - 128.0) * 1.12 + 132.0);
        p[..3].fill(v);
        hist[v as usize] += 1;
    }
    let pixels: u64 = hist.iter().sum();
    let total: f64 = hist.iter().enumerate().map(|(i, c)| i as f64 * *c as f64).sum();
    let (mut background, mut weight, mut best, mut threshold) = (0f64, 0u64, -1f64, 150usize);
    for (i, count) in hist.iter().enumerate() {
        weight += count;
        if weight == 0 {
            continue;
        }
        let rest = pixels - weight;
        if rest == 0 {
            break;
        }
        background += i as f64 * *count as f64;
        let gap = background / weight as f64 - (total - background) / rest as f64;
        let variance = weight as f64 * rest as f64 * (gap * gap);
        if variance > best {
            best = variance;
            threshold = i;
        }
    }
    let mut binary = gray.clone();
    for p in binary.chunks_exact_mut(4) {
        let v = if (p[0] as usize) < threshold { 0 } else { 255 };
        p[..3].fill(v);
    }
    (gray, binary)
}

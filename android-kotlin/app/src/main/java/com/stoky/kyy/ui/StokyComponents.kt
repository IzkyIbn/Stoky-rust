package com.stoky.kyy.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

enum class PillTone { SUCCESS, WARNING, DANGER, INFO, NEUTRAL }

@Composable
fun BlueprintBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = StokyTheme.colors
    val bg = MaterialTheme.colorScheme.background
    Box(modifier.background(bg)) {
        Canvas(Modifier.fillMaxSize()) {
            // Ambient cyan-blue glow orb (top-right)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.glowPrimary, Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.06f),
                    radius = size.width * 0.78f,
                ),
                center = Offset(size.width * 0.88f, size.height * 0.06f),
                radius = size.width * 0.78f,
            )
            // Ambient neon-violet glow orb (left-bottom)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.glowSecondary, Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.72f),
                    radius = size.width * 0.9f,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.72f),
                radius = size.width * 0.9f,
            )
            if (!c.isDark) {
                val step = 36.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(c.gridLine, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(c.gridLine, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

/** Logo pita "S" gradien cyan-biru ke neon-violet (atau foto logo kustom toko). */
@Composable
fun BrandBadge(size: Dp = 40.dp, logoPath: String = "") {
    val c = StokyTheme.colors
    val customBitmap = remember(logoPath) {
        if (logoPath.isBlank()) null
        else runCatching {
            val file = File(logoPath)
            if (file.isFile) BitmapFactory.decodeFile(file.path)?.asImageBitmap() else null
        }.getOrNull()
    }
    Box(
        modifier = Modifier
            .size(size)
            .shadow(
                elevation = if (c.isDark) 10.dp else 4.dp,
                shape = RoundedCornerShape(size * 0.30f),
                ambientColor = c.brandEnd.copy(alpha = 0.45f),
                spotColor = c.brandStart.copy(alpha = 0.45f),
            )
            .clip(RoundedCornerShape(size * 0.30f))
            .background(if (c.isDark) Color(0xFF101730) else Color(0xFF121C36))
            .border(1.dp, c.cardBorder, RoundedCornerShape(size * 0.30f)),
        contentAlignment = Alignment.Center,
    ) {
        if (customBitmap != null) {
            Image(
                bitmap = customBitmap,
                contentDescription = "Logo toko",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Canvas(Modifier.size(size * 0.62f)) {
                val w = this.size.width
                val h = this.size.height
                val strokeWidth = w * 0.24f
                val path = Path().apply {
                    moveTo(w * 0.78f, h * 0.20f)
                    lineTo(w * 0.32f, h * 0.20f)
                    cubicTo(w * 0.14f, h * 0.20f, w * 0.14f, h * 0.50f, w * 0.34f, h * 0.50f)
                    lineTo(w * 0.66f, h * 0.50f)
                    cubicTo(w * 0.86f, h * 0.50f, w * 0.86f, h * 0.80f, w * 0.68f, h * 0.80f)
                    lineTo(w * 0.22f, h * 0.80f)
                }
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF38BDF8), Color(0xFF4F6EFF), Color(0xFF8B5CF6)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    ),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
fun LocalOnlineChip() {
    val c = StokyTheme.colors
    Surface(
        color = c.successContainer,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, c.success.copy(alpha = 0.25f)),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.success))
            Text("LOKAL • AI ONLINE", color = c.success, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
        }
    }
}

@Composable
fun StokyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = StokyTheme.colors
    val border = BorderStroke(1.dp, c.cardBorder)
    val shadowMod = if (c.isDark) modifier else modifier.shadow(
        elevation = if (c.glassLevel == "tinggi") 10.dp else 6.dp,
        shape = RoundedCornerShape(22.dp),
        ambientColor = Color(0x161F3758),
        spotColor = Color(0x161F3758),
    )
    val colors = CardDefaults.cardColors(
        containerColor = c.cardSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    )
    if (onClick != null) {
        Card(onClick = onClick, modifier = shadowMod, shape = RoundedCornerShape(22.dp), colors = colors, border = border) {
            Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    } else {
        Card(modifier = shadowMod, shape = RoundedCornerShape(22.dp), colors = colors, border = border) {
            Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
fun GradientPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = StokyTheme.colors
    val brush = if (enabled) Brush.horizontalGradient(listOf(c.btnGradStart, c.btnGradEnd))
    else Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.outlineVariant))
    val fg = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SoftPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = StokyTheme.colors
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(999.dp),
        color = c.softAccentBg,
        contentColor = c.onInfoContainer,
        border = BorderStroke(1.dp, c.softAccentBorder),
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun StatusPill(label: String, tone: PillTone, modifier: Modifier = Modifier) {
    val c = StokyTheme.colors
    val (bg, fg) = when (tone) {
        PillTone.SUCCESS -> c.successContainer to c.onSuccessContainer
        PillTone.WARNING -> c.warningContainer to c.onWarningContainer
        PillTone.DANGER -> c.dangerContainer to c.onDangerContainer
        PillTone.INFO -> c.infoContainer to c.onInfoContainer
        PillTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.22f)),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
fun EyebrowText(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 1.1.sp,
    )
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun KpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.INFO,
    sublabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = StokyTheme.colors
    val valueColor = when (tone) {
        PillTone.SUCCESS -> c.success
        PillTone.WARNING -> c.warning
        PillTone.DANGER -> c.danger
        PillTone.INFO -> MaterialTheme.colorScheme.primary
        PillTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
    }
    StokyCard(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontFeatureSettings = "tnum"),
            color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!sublabel.isNullOrBlank()) {
            Text(sublabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun HeroProfitCard(
    title: String,
    amount: String,
    subtitle: String,
    stats: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val c = StokyTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(22.dp), ambientColor = c.heroEnd.copy(alpha = 0.35f), spotColor = c.heroEnd.copy(alpha = 0.35f))
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(c.heroStart, c.heroMid, c.heroEnd)))
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = c.heroSub)
                Text(
                    amount,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 34.sp, fontFeatureSettings = "tnum"),
                    color = c.onHero,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.heroSub)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                stats.forEach { (k, v) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(k, style = MaterialTheme.typography.labelSmall, color = c.heroSub.copy(alpha = 0.85f), maxLines = 1)
                        Text(v, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            color = c.onHero, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Chart donat animasi + batang distribusi kesehatan stok terinspirasi Stoky 1.7.50.1. */
@Composable
fun HealthDonutCard(ok: Int, warn: Int, out: Int) {
    val c = StokyTheme.colors
    val sum = ok + warn + out
    val total = sum.coerceAtLeast(1)
    val okFrac by animateFloatAsState(ok.toFloat() / total, tween(StokyMotion.SLOW, easing = StokyMotion.SmoothOut), label = "ok")
    val warnFrac by animateFloatAsState(warn.toFloat() / total, tween(StokyMotion.SLOW, easing = StokyMotion.SmoothOut), label = "warn")
    val outFrac by animateFloatAsState(out.toFloat() / total, tween(StokyMotion.SLOW, easing = StokyMotion.SmoothOut), label = "out")
    val pct = if (sum == 0) 0 else ((ok * 100f) / sum).toInt()
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Butt)
                    drawArc(trackColor, 0f, 360f, false, style = stroke)
                    if (sum > 0) {
                        var start = -90f
                        if (okFrac > 0f) {
                            drawArc(c.success, start, okFrac * 360f, false, style = stroke)
                            start += okFrac * 360f
                        }
                        if (warnFrac > 0f) {
                            drawArc(c.warning, start, warnFrac * 360f, false, style = stroke)
                            start += warnFrac * 360f
                        }
                        if (outFrac > 0f) {
                            drawArc(c.danger, start, outFrac * 360f, false, style = stroke)
                        }
                    }
                }
                Text("$pct%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Distribusi Kesehatan Stok", style = MaterialTheme.typography.titleSmall)
                    Text("$pct% aman", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(999.dp)).background(trackColor)) {
                    if (okFrac > 0.001f) Box(Modifier.fillMaxHeight().weight(okFrac).background(c.success))
                    if (warnFrac > 0.001f) Box(Modifier.fillMaxHeight().weight(warnFrac).background(c.warning))
                    if (outFrac > 0.001f) Box(Modifier.fillMaxHeight().weight(outFrac).background(c.danger))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Aman $ok", style = MaterialTheme.typography.labelSmall, color = c.success)
                    Text("Pantau $warn", style = MaterialTheme.typography.labelSmall, color = c.warning)
                    Text("Habis $out", style = MaterialTheme.typography.labelSmall, color = c.danger)
                }
            }
        }
    }
}

@Composable
fun QuickToolTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    if (emphasized) GradientPillButton(label, onClick, modifier, icon = icon)
    else SoftPillButton(label, onClick, modifier)
}

@Composable
fun EmptyStateCard(
    title: String,
    message: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    StokyCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(22.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(StokyTheme.colors.infoContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = StokyTheme.colors.info, modifier = Modifier.size(24.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                GradientPillButton(actionLabel, onAction)
            }
        }
    }
}

/** Mini bar sparkline untuk kartu Omzet Hari Ini pada Beranda. */
@Composable
fun BarSparkline(values: List<Float>, modifier: Modifier = Modifier) {
    val safeValues = if (values.isEmpty()) listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f) else values
    val maxV = safeValues.maxOrNull()?.takeIf { it > 0f } ?: 1f
    val c = StokyTheme.colors
    Canvas(modifier) {
        val count = safeValues.size
        val gap = 4.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
        safeValues.forEachIndexed { i, raw ->
            val frac = (raw / maxV).coerceIn(0f, 1f)
            val barH = if (raw <= 0f) 4.dp.toPx() else (size.height * frac).coerceAtLeast(6.dp.toPx())
            val x = i * (barW + gap)
            val y = size.height - barH
            val isLast = i == count - 1
            drawRoundRect(
                brush = if (raw <= 0f) Brush.verticalGradient(listOf(c.cardBorder, c.cardBorder))
                else if (isLast) Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF6366F1)))
                else Brush.verticalGradient(listOf(Color(0xFF2563EB).copy(alpha = 0.85f), Color(0xFF4F46E5).copy(alpha = 0.55f))),
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )
        }
    }
}

/** Grafik garis bezier halus dengan gradien glow untuk layar Laporan. */
@Composable
fun SmoothLineChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier) {
    val c = StokyTheme.colors
    val pts = if (values.isEmpty()) listOf(0f, 0f) else if (values.size == 1) listOf(values[0], values[0]) else values
    val maxV = pts.maxOrNull()?.takeIf { it > 0f } ?: 1f
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(148.dp)) {
            val padX = 10.dp.toPx()
            val padTop = 14.dp.toPx()
            val padBot = 10.dp.toPx()
            val w = (size.width - padX * 2).coerceAtLeast(1f)
            val h = (size.height - padTop - padBot).coerceAtLeast(1f)

            repeat(3) { i ->
                val gy = padTop + h * (i / 2f)
                drawLine(c.cardBorder.copy(alpha = 0.45f), Offset(padX, gy), Offset(size.width - padX, gy), 1f)
            }

            val offsets = pts.mapIndexed { i, v ->
                val x = padX + w * (i.toFloat() / (pts.size - 1))
                val y = padTop + h * (1f - (v / maxV).coerceIn(0f, 1f))
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(offsets.first().x, offsets.first().y)
                for (i in 1 until offsets.size) {
                    val prev = offsets[i - 1]
                    val curr = offsets[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(offsets.last().x, size.height - padBot)
                lineTo(offsets.first().x, size.height - padBot)
                close()
            }
            drawPath(
                fillPath,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF4F6EFF).copy(alpha = 0.36f), Color(0xFF7C3AED).copy(alpha = 0.08f), Color.Transparent),
                ),
            )
            drawPath(
                linePath,
                brush = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFF8B5CF6))),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            offsets.forEachIndexed { idx, p ->
                val r = if (idx == offsets.lastIndex) 5.5.dp.toPx() else 3.dp.toPx()
                drawCircle(Color(0xFF6366F1).copy(alpha = 0.35f), radius = r * 2f, center = p)
                drawCircle(Color(0xFF7DD3FC), radius = r, center = p)
            }
        }
        if (labels.isNotEmpty()) {
            val step = (labels.size / 4).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.filterIndexed { i, _ -> i == 0 || i == labels.lastIndex || i % step == 0 }.take(5).forEach { lbl ->
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** Ikon folder berwarna modern untuk tampilan kategori Inventaris. */
@Composable
fun FolderIconBadge(category: String, modifier: Modifier = Modifier) {
    val tint = when {
        category.contains("lcd", true) || category.contains("layar", true) -> Color(0xFF3B82F6) to Color(0xFF60A5FA)
        category.contains("baterai", true) || category.contains("bat", true) -> Color(0xFFF59E0B) to Color(0xFFFCD34D)
        category.contains("flex", true) || category.contains("fleks", true) -> Color(0xFFEAB308) to Color(0xFFFDE047)
        category.contains("cas", true) || category.contains("konektor", true) || category.contains("papan", true) -> Color(0xFF06B6D4) to Color(0xFF67E8F9)
        category.contains("back", true) || category.contains("casing", true) -> Color(0xFFEC4899) to Color(0xFFF9A8D4)
        category.contains("ic", true) || category.contains("mesin", true) -> Color(0xFF10B981) to Color(0xFF6EE7B7)
        else -> Color(0xFF6366F1) to Color(0xFFA78BFA)
    }
    Box(
        modifier = modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(tint.first.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = tint.first,
                topLeft = Offset(0f, h * 0.16f),
                size = Size(w * 0.46f, h * 0.24f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(tint.second, tint.first)),
                topLeft = Offset(0f, h * 0.28f),
                size = Size(w, h * 0.60f),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(w * 0.12f, h * 0.44f),
                size = Size(w * 0.76f, h * 0.08f),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

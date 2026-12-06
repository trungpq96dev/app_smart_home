package vn.smarthome.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.smarthome.data.bomnuoc.KenhBomNuoc
import vn.smarthome.data.bomnuoc.LuongNuocThang
import vn.smarthome.data.bomnuoc.TrangThaiKetNoiBom
import vn.smarthome.ui.theme.Dim
import vn.smarthome.ui.theme.SH
import vn.smarthome.ui.theme.SHType
import vn.smarthome.ui.theme.tint
import kotlin.math.sin

/**
 * So do he thong bom nuoc ve bang Canvas theo bang mau [SH].
 *
 * Chi co van mot chieu co khi tinh (khong co van dien tu ban 5.x) va chi 1
 * phao vat ly (GPIO 25). Moi bom co animation doc lap (bom len bon = tuabin
 * 4 canh xanh duong/Cyan + bot nuoc vao bon; bom tang ap = 6 canh quay nhanh
 * xanh la + vong song xung ap luc vang/cam) va chi chay khi bom tuong ung bat.
 */
@Composable
fun SoDoBonNuoc(
    levelPercent: Double?,
    tankPumpRunning: Boolean,
    boostPumpRunning: Boolean,
    cityFlowing: Boolean,
    tankFull: Boolean,
    modifier: Modifier = Modifier,
    waterTemp: Double? = null,
    tankPumpTemp: Double? = null,
    boostPumpTemp: Double? = null,
) {
    val measurer = rememberTextMeasurer()
    val transition = rememberInfiniteTransition(label = "soDoBom")
    val anyFlow = tankPumpRunning || boostPumpRunning || cityFlowing
    val coHienThiNuoc = levelPercent != null || tankFull

    val tankSpin: Float = if (!tankPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
            label = "spinBomBon",
        ).value
    }

    val tankFlowPhase: Float = if (!tankPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 28f,
            animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing)),
            label = "flowBomBon",
        ).value
    }

    val tankBubblePhase: Float = if (!tankPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing)),
            label = "bubbleBomBon",
        ).value
    }

    val boostSpin: Float = if (!boostPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing)),
            label = "spinBomAp",
        ).value
    }

    val boostFlowPhase: Float = if (!boostPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 28f,
            animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing)),
            label = "flowBomAp",
        ).value
    }

    val boostPulse: Float = if (!boostPumpRunning) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "pulseBomAp",
        ).value
    }

    val cityFlowPhase: Float = if (!cityFlowing) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 28f,
            animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing)),
            label = "flowNuocMay",
        ).value
    }

    val wave: Float = if (!coHienThiNuoc || !anyFlow) 0f else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                tween(2400, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "waveBom",
        ).value
    }

    val levelTarget = when {
        levelPercent != null -> (levelPercent / 100.0).toFloat().coerceIn(0f, 1f)
        tankFull -> 0.92f
        else -> 0f
    }
    val level: Float = animateFloatAsState(
        targetValue = levelTarget,
        animationSpec = tween(500),
        label = "mucNuocSoDo",
    ).value

    Box(modifier.heightIn(min = 140.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            drawHeThongBom(
                level = level,
                coHienThiNuoc = coHienThiNuoc,
                tankPumpRunning = tankPumpRunning,
                boostPumpRunning = boostPumpRunning,
                cityFlowing = cityFlowing,
                tankFull = tankFull,
                tankSpin = tankSpin,
                tankFlowPhase = tankFlowPhase,
                tankBubblePhase = tankBubblePhase,
                boostSpin = boostSpin,
                boostFlowPhase = boostFlowPhase,
                boostPulse = boostPulse,
                cityFlowPhase = cityFlowPhase,
                wave = wave,
                waterTemp = waterTemp,
                tankPumpTemp = tankPumpTemp,
                boostPumpTemp = boostPumpTemp,
                measurer = measurer,
            )
        }
    }
}

private fun DrawScope.drawHeThongBom(
    level: Float,
    coHienThiNuoc: Boolean,
    tankPumpRunning: Boolean,
    boostPumpRunning: Boolean,
    cityFlowing: Boolean,
    tankFull: Boolean,
    tankSpin: Float,
    tankFlowPhase: Float,
    tankBubblePhase: Float,
    boostSpin: Float,
    boostFlowPhase: Float,
    boostPulse: Float,
    cityFlowPhase: Float,
    wave: Float,
    waterTemp: Double?,
    tankPumpTemp: Double?,
    boostPumpTemp: Double?,
    measurer: TextMeasurer,
) {
    val w = size.width
    val h = size.height
    if (w <= 4f || h <= 4f) return

    val rCorner = 8.dp.toPx()
    val sThin = 2.dp.toPx()
    val sLeg = 2.5.dp.toPx()

    val tankW = w * 0.42f
    val tankH = h * 0.44f
    val tankX = w * 0.45f
    val tankY = h * 0.05f
    val tankRect = Rect(tankX, tankY, tankX + tankW, tankY + tankH)
    val riserX = tankRect.left + tankW * 0.22f
    val outletX = tankRect.left + tankW * 0.52f
    val inset = 3.dp.toPx()

    drawRoundRect(
        color = SH.Card2,
        topLeft = Offset(tankRect.left, tankRect.top),
        size = Size(tankW, tankH),
        cornerRadius = CornerRadius(rCorner, rCorner),
    )

    // Ve muc nuoc ben trong bon (cam bien muc hoac phao bao day) + bot nuoc khi bom len bon chay
    clipRect(
        left = tankRect.left + inset,
        top = tankRect.top + inset,
        right = tankRect.right - inset,
        bottom = tankRect.bottom - inset,
    ) {
        if (coHienThiNuoc && level > 0.005f) {
            val waterH = (tankH - inset * 2) * level
            val waterTop = tankRect.bottom - inset - waterH

            drawRect(
                color = SH.Cyan.copy(alpha = 0.50f),
                topLeft = Offset(tankRect.left + inset, waterTop),
                size = Size((tankW - inset * 2).coerceAtLeast(0f), waterH + inset),
            )
            val path = Path().apply {
                val amp = if (tankPumpRunning || boostPumpRunning || cityFlowing) 2.5.dp.toPx() else 0.8.dp.toPx()
                val step = 3.dp.toPx()
                val band = 6.dp.toPx()
                moveTo(tankRect.left + inset, waterTop)
                var x = tankRect.left + inset
                while (x <= tankRect.right - inset) {
                    val rel = (x - tankRect.left) / tankW
                    val y = waterTop + sin(wave + rel * 6.4f) * amp
                    lineTo(x, y)
                    x += step
                }
                lineTo(tankRect.right - inset, waterTop + band)
                lineTo(tankRect.left + inset, waterTop + band)
                close()
            }
            drawPath(path, SH.Cyan.copy(alpha = 0.88f))
        }

        if (tankPumpRunning) {
            val streamH = (tankH * 0.72f).coerceAtLeast(16.dp.toPx())
            listOf(0f, 0.33f, 0.66f).forEachIndexed { idx, offset ->
                val p = (tankBubblePhase + offset) % 1f
                val bx = riserX + ((idx - 1) * 4.5.dp.toPx()) * (0.4f + p * 0.6f)
                val by = tankRect.bottom - inset - p * streamH
                val br = (3.2f - p * 1.4f).dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = (1f - p) * 0.75f),
                    radius = br,
                    center = Offset(bx, by),
                )
            }
        }
    }

    drawRoundRect(
        color = if (tankFull) SH.Green else SH.Border,
        topLeft = Offset(tankRect.left, tankRect.top),
        size = Size(tankW, tankH),
        cornerRadius = CornerRadius(rCorner, rCorner),
        style = Stroke(width = sThin),
    )

    // Phao duy nhat (GPIO 25)
    val floatY = tankRect.top + tankH * 0.16f
    val floatCenter = Offset(tankRect.right - 10.dp.toPx(), floatY)
    if (tankFull) {
        drawCircle(
            color = SH.Green.copy(alpha = 0.28f),
            radius = 7.dp.toPx(),
            center = floatCenter,
        )
    }
    drawCircle(
        color = if (tankFull) SH.Green else SH.TextOff,
        radius = 4.dp.toPx(),
        center = floatCenter,
    )

    // Nhiet do nuoc gan vao giua bon
    val waterTempText = waterTemp?.let { "${String.format("%.1f", it)}°C" } ?: "--°C"
    val waterTempColor = when {
        waterTemp == null -> SH.TextOff
        waterTemp >= 55.0 -> SH.Red
        waterTemp >= 45.0 -> SH.Amber
        else -> Color.White
    }
    val waterBorderColor = when {
        waterTemp == null -> SH.Border
        waterTemp >= 55.0 -> SH.Red
        waterTemp >= 45.0 -> SH.Amber
        else -> SH.Cyan.copy(alpha = 0.75f)
    }
    drawTempPill(
        measurer = measurer,
        text = waterTempText,
        center = Offset(tankRect.center.x, tankRect.center.y),
        textColor = waterTempColor,
        borderColor = waterBorderColor,
    )

    val legTop = tankRect.bottom
    val legBottom = h * 0.62f
    val legInset = 10.dp.toPx()
    listOf(tankRect.left + legInset, tankRect.right - legInset).forEach { x ->
        drawLine(SH.Border, Offset(x, legTop), Offset(x, legBottom), strokeWidth = sLeg)
    }

    val rPump = (h * 0.095f).coerceIn(8.dp.toPx(), 18.dp.toPx())
    val rBoost = rPump * 0.88f

    // ---- Ong tu bom len bon (dat ben trai) ----
    val pumpCx = w * 0.17f
    val pumpCy = h * 0.56f

    drawPipe(
        points = listOf(
            Offset(pumpCx + rPump, pumpCy),
            Offset(riserX, pumpCy),
            Offset(riserX, tankRect.bottom - 3.dp.toPx()),
        ),
        active = tankPumpRunning,
        phase = tankFlowPhase,
        flowColor = SH.Cyan,
        dashOn = 7.dp.toPx(),
        dashOff = 11.dp.toPx(),
    )

    // ---- Ong nuoc may vao bon (qua van mot chieu co khi) ----
    val cityY = h * 0.25f
    val cityValveX = w * 0.25f
    drawPipe(
        points = listOf(
            Offset(w * 0.04f, cityY),
            Offset(tankRect.left + tankW * 0.62f, cityY),
            Offset(tankRect.left + tankW * 0.62f, tankRect.top + 3.dp.toPx()),
        ),
        active = cityFlowing,
        phase = cityFlowPhase,
        flowColor = SH.Cyan,
        dashOn = 7.dp.toPx(),
        dashOff = 12.dp.toPx(),
    )
    drawCheckValve(Offset(cityValveX, cityY), cityFlowing)

    // ---- Ong ra tu bom tang ap (xanh la + xung vang ap luc cao) ----
    val boostCx = w * 0.63f
    val boostCy = h * 0.79f
    drawPipe(
        points = listOf(
            Offset(outletX, tankRect.bottom),
            Offset(outletX, boostCy),
            Offset(boostCx - rBoost, boostCy),
        ),
        active = boostPumpRunning,
        phase = boostFlowPhase,
        flowColor = SH.Green,
        dashOn = 9.dp.toPx(),
        dashOff = 8.dp.toPx(),
    )
    drawPipe(
        points = listOf(
            Offset(boostCx + rBoost, boostCy),
            Offset(w * 0.95f, boostCy),
        ),
        active = boostPumpRunning,
        phase = boostFlowPhase,
        flowColor = SH.Amber,
        glowColor = SH.Green.copy(alpha = 0.40f),
        dashOn = 10.dp.toPx(),
        dashOff = 7.dp.toPx(),
    )

    // Hai may bom voi 2 hieu ung rieng biet hoan toan
    drawTankPump(Offset(pumpCx, pumpCy), tankPumpRunning, tankSpin, rPump)
    drawBoostPump(Offset(boostCx, boostCy), boostPumpRunning, boostSpin, boostPulse, rBoost)

    val gap = 5.dp.toPx()
    drawLabel(measurer, "Bơm lên bồn", Offset(pumpCx - rPump - 4.dp.toPx(), pumpCy + rPump + gap))
    if (tankPumpTemp != null) {
        val tColor = when {
            tankPumpTemp >= 65.0 -> SH.Red
            tankPumpTemp >= 50.0 -> SH.Amber
            else -> SH.Cyan
        }
        drawTempPill(
            measurer = measurer,
            text = "${String.format("%.1f", tankPumpTemp)}°C",
            center = Offset(pumpCx, (pumpCy + rPump + gap + 22.dp.toPx()).coerceAtMost(h - 9.dp.toPx())),
            textColor = tColor,
            borderColor = tColor.copy(alpha = 0.65f),
        )
    }

    val boostLabelX = boostCx + rBoost + gap + 2.dp.toPx()
    drawLabel(measurer, "Bơm tăng áp", Offset(boostLabelX, boostCy - 17.dp.toPx()))
    val boostTempText = boostPumpTemp?.let { "${String.format("%.1f", it)}°C" } ?: "--°C"
    val boostTempColor = when {
        boostPumpTemp == null -> SH.TextOff
        boostPumpTemp >= 65.0 -> SH.Red
        boostPumpTemp >= 50.0 -> SH.Amber
        else -> SH.Orange
    }
    drawTempPill(
        measurer = measurer,
        text = boostTempText,
        center = Offset(
            x = (boostLabelX + 24.dp.toPx()).coerceAtMost(w - 22.dp.toPx()),
            y = (boostCy + 13.dp.toPx()).coerceAtMost(h - 9.dp.toPx()),
        ),
        textColor = boostTempColor,
        borderColor = if (boostPumpTemp == null) SH.Border else boostTempColor.copy(alpha = 0.65f),
    )

    drawLabel(measurer, "Van cơ khí", Offset(cityValveX - 22.dp.toPx(), cityY - 21.dp.toPx()))
    drawLabel(measurer, "Nước máy", Offset(w * 0.02f, cityY + 9.dp.toPx()))
}

private fun DrawScope.drawPipe(
    points: List<Offset>,
    active: Boolean,
    phase: Float,
    flowColor: Color = SH.Cyan,
    glowColor: Color = flowColor.copy(alpha = 0.35f),
    dashOn: Float = 7.dp.toPx(),
    dashOff: Float = 12.dp.toPx(),
) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    val outer = 6.5.dp.toPx()
    val inner = 3.5.dp.toPx()

    drawPath(path, SH.Border, style = Stroke(width = outer))
    drawPath(path, SH.Card, style = Stroke(width = inner))

    if (active) {
        drawPath(path, glowColor, style = Stroke(width = inner))
        drawPath(
            path,
            flowColor,
            style = Stroke(
                width = 2.3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(dashOn, dashOff),
                    -phase * density,
                ),
            ),
        )
    }
}

/** Bom len bon: tuabin 4 canh cong xanh duong/Cyan quay deu, co hao quang xanh khi chay. */
private fun DrawScope.drawTankPump(
    center: Offset,
    running: Boolean,
    spin: Float,
    radius: Float,
) {
    if (running) {
        drawCircle(SH.Cyan.copy(alpha = 0.20f), radius * 1.32f, center)
    }
    drawCircle(if (running) SH.Blue else SH.Card2, radius, center)
    drawCircle(
        if (running) SH.Cyan else SH.Border,
        radius,
        center,
        style = Stroke(width = 1.8.dp.toPx()),
    )

    val deg = if (running) spin else 0f
    rotate(degrees = deg, pivot = center) {
        val bladeColor = if (running) Color.White else SH.TextOff
        repeat(4) { i ->
            rotate(degrees = i * 90f, pivot = center) {
                val blade = Path().apply {
                    moveTo(center.x, center.y)
                    quadraticTo(
                        center.x + radius * 0.34f,
                        center.y - radius * 0.32f,
                        center.x + radius * 0.08f,
                        center.y - radius * 0.68f,
                    )
                }
                drawPath(blade, bladeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
    drawCircle(if (running) SH.Cyan else SH.TextOff, radius * 0.22f, center)
    drawCircle(if (running) Color.White else SH.Card2, radius * 0.10f, center)
}

/** Bom tang ap: 6 canh quay nhanh xanh la + vong song xung ap luc lan toa khi chay. */
private fun DrawScope.drawBoostPump(
    center: Offset,
    running: Boolean,
    spin: Float,
    pulse: Float,
    radius: Float,
) {
    if (running) {
        val rippleR = radius * (1.05f + pulse * 0.68f)
        drawCircle(
            color = SH.Amber.copy(alpha = (1f - pulse) * 0.70f),
            radius = rippleR,
            center = center,
            style = Stroke(width = 1.8.dp.toPx()),
        )
        drawCircle(SH.Green.copy(alpha = 0.22f), radius * 1.24f, center)
    }
    drawCircle(if (running) SH.Green else SH.Card2, radius, center)
    drawCircle(
        if (running) SH.Amber else SH.Border,
        radius,
        center,
        style = Stroke(width = 1.8.dp.toPx()),
    )

    val deg = if (running) spin else 0f
    rotate(degrees = deg, pivot = center) {
        val bladeColor = if (running) Color.White else SH.TextOff
        repeat(6) { i ->
            rotate(degrees = i * 60f, pivot = center) {
                drawLine(
                    bladeColor,
                    start = Offset(center.x, center.y - radius * 0.16f),
                    end = Offset(center.x, center.y - radius * 0.66f),
                    strokeWidth = 1.7.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
    drawCircle(if (running) SH.Amber else SH.TextOff, radius * 0.20f, center)
}

private fun DrawScope.drawTempPill(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    textColor: Color,
    borderColor: Color,
) {
    val layout = measurer.measure(
        text = AnnotatedString(text),
        style = SHType.Caption.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
        ),
    )
    val padX = 5.dp.toPx()
    val padY = 2.dp.toPx()
    val pw = layout.size.width.toFloat() + padX * 2
    val ph = layout.size.height.toFloat() + padY * 2
    if (pw > size.width || ph > size.height) return

    val left = (center.x - pw / 2f).coerceIn(0f, size.width - pw)
    val top = (center.y - ph / 2f).coerceIn(0f, size.height - ph)
    val cr = CornerRadius(6.dp.toPx(), 6.dp.toPx())

    drawRoundRect(
        color = SH.Bg.copy(alpha = 0.80f),
        topLeft = Offset(left, top),
        size = Size(pw, ph),
        cornerRadius = cr,
    )
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(left, top),
        size = Size(pw, ph),
        cornerRadius = cr,
        style = Stroke(width = 1.dp.toPx()),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(left + padX, top + padY),
    )
}

private fun DrawScope.drawCheckValve(center: Offset, flowing: Boolean) {
    val c = if (flowing) SH.Cyan else SH.TextOff
    val s = 6.dp.toPx()
    val r = s + 2.dp.toPx()
    drawCircle(SH.Bg, r, center)
    drawCircle(c, r, center, style = Stroke(width = 1.4.dp.toPx()))
    val tri = Path().apply {
        moveTo(center.x - s * 0.55f, center.y - s * 0.6f)
        lineTo(center.x + s * 0.7f, center.y)
        lineTo(center.x - s * 0.55f, center.y + s * 0.6f)
        close()
    }
    drawPath(tri, c)
}

private fun DrawScope.drawLabel(measurer: TextMeasurer, text: String, at: Offset) {
    val layout = measurer.measure(
        text = AnnotatedString(text),
        style = SHType.Caption.copy(color = SH.TextDim),
    )
    val tw = layout.size.width.toFloat()
    val th = layout.size.height.toFloat()
    if (tw > size.width || th > size.height) return
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(
            x = at.x.coerceIn(0f, size.width - tw),
            y = at.y.coerceIn(0f, size.height - th),
        ),
    )
}

/** Vong tron hien thi phan tram muc nuoc that. Null -> "--" (khong bao gio doan). */
@Composable
fun VongMucNuoc(
    percent: Double?,
    modifier: Modifier = Modifier,
    diameter: Dp = 104.dp,
    strokeWidth: Dp = 11.dp,
) {
    val target = ((percent ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 400),
        label = "vongMucNuoc",
    )

    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f))
            val topLeft = Offset(inset, inset)

            drawArc(
                color = SH.Card2,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )

            if (percent != null && animated > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to SH.Blue,
                        0.5f to SH.Cyan,
                        1f to SH.Blue,
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (percent == null) {
                Text("--", style = SHType.Value, color = SH.TextOff)
                Text("chưa có cảm biến", style = SHType.Caption, color = SH.TextOff)
            } else {
                Text("${percent.toInt()}%", style = SHType.Value, color = SH.Text)
            }
        }
    }
}

@Composable
fun BoChonCheDo(
    options: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val chipAlpha = when {
        !enabled -> 0.40f
        loading -> 0.75f
        else -> 1f
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (key, label) ->
            val isOn = selected == key
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .alpha(chipAlpha)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isOn) SH.Blue else SH.Card2)
                    .then(
                        if (isOn) Modifier
                        else Modifier.border(
                            BorderStroke(Dim.BorderWidth, SH.Border),
                            RoundedCornerShape(10.dp),
                        )
                    )
                    .clickable(enabled = enabled && !loading) { onSelect(key) },
                contentAlignment = Alignment.Center,
            ) {
                if (loading && isOn) {
                    VongXoayNho(color = Color.White, size = 15.dp)
                } else {
                    Text(
                        label,
                        style = SHType.Button,
                        color = if (isOn) Color.White else SH.TextDim,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun NutHanhDongBom(
    text: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    active: Boolean = false,
    height: Dp = Dim.ButtonH,
) {
    val container = if (active) color else color.copy(alpha = 0.90f)
    Button(
        onClick = onClick,
        modifier = modifier
            .height(height)
            .alpha(
                when {
                    !enabled -> 0.40f
                    loading -> 0.75f
                    else -> 1f
                }
            ),
        enabled = enabled && !loading,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = Color.White,
            disabledContainerColor = container,
            disabledContentColor = Color.White,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        if (loading) {
            VongXoayNho(color = Color.White, size = 16.dp)
            Spacer(Modifier.width(7.dp))
            Text("Đang gửi…", style = SHType.Button, maxLines = 1)
        } else {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = SHType.Button, maxLines = 1)
        }
    }
}

@Composable
fun CongTacBom(
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    activeColor: Color = SH.Green,
    contentDescription: String? = null,
) {
    val target = if (checked) 1f else 0f
    val t by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(150),
        label = "congTacBom",
    )

    val track = if (checked) activeColor else SH.Border

    Box(
        modifier
            .size(width = 48.dp, height = 28.dp)
            .alpha(
                when {
                    !enabled -> 0.40f
                    loading -> 0.75f
                    else -> 1f
                }
            )
            .clip(RoundedCornerShape(14.dp))
            .background(track)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(enabled = enabled && !loading, role = Role.Switch) { onToggle(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (loading) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                VongXoayNho(color = Color.White, size = 14.dp)
            }
        } else {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .padding(start = 20.dp * t)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun VongXoayNho(color: Color = SH.Text, size: Dp = 16.dp) {
    CircularProgressIndicator(
        modifier = Modifier.size(size),
        color = color,
        strokeWidth = 2.dp,
    )
}

@Composable
fun DongThongSoBom(
    icon: ImageVector,
    label: String,
    value: String?,
    unit: String? = null,
    accent: Color = SH.Cyan,
    unavailableReason: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            style = SHType.Caption,
            color = SH.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value == null) {
            Text("--", style = SHType.BodyMed, color = SH.TextOff)
            if (unavailableReason != null) {
                Spacer(Modifier.width(4.dp))
                Text(unavailableReason, style = SHType.Caption, color = SH.TextOff, maxLines = 1)
            }
        } else {
            Text(value, style = SHType.BodyMed, color = SH.Text, maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(unit, style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            }
        }
    }
}

@Composable
fun DongTrangThaiBom(
    icon: ImageVector,
    label: String,
    pillText: String,
    pillColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, pillColor, size = 22.dp, iconSize = 13.dp, shape = RoundedCornerShape(6.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            style = SHType.Caption,
            color = SH.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StatusPill(pillText, pillColor, showDot = false)
    }
}

@Composable
fun TrangThaiKetNoiBomPill(
    ketNoi: TrangThaiKetNoiBom,
    kenh: KenhBomNuoc,
    modifier: Modifier = Modifier,
) {
    val (chu, mau) = when (ketNoi) {
        is TrangThaiKetNoiBom.TrucTiep ->
            (if (kenh == KenhBomNuoc.LAN) "LAN · 1s" else "MQTT · 30s") to SH.Green
        TrangThaiKetNoiBom.ChuaCauHinh -> "Chưa cấu hình bơm" to SH.TextOff
        TrangThaiKetNoiBom.DangNoi -> "Đang nối bo bơm…" to SH.Amber
        TrangThaiKetNoiBom.ChiCoBroker -> "Chưa thấy bo bơm" to SH.Amber
        is TrangThaiKetNoiBom.SoCu -> "Số bơm cũ (${ketNoi.tuoiGiay}s)" to SH.Amber
        TrangThaiKetNoiBom.BoOffline -> "Bo bơm offline" to SH.Red
        TrangThaiKetNoiBom.MatBroker -> "Mất broker bơm" to SH.Red
        TrangThaiKetNoiBom.SaiTaiKhoan -> "Sai tài khoản MQTT" to SH.Red
        is TrangThaiKetNoiBom.Loi -> "Lỗi nối bo bơm" to SH.Red
    }
    StatusPill(chu, mau, modifier = modifier)
}

/**
 * Bieu do cot nhom luong nuoc theo thang (so lieu that tu /api/usage).
 * Cot Cyan = bom len bon, Cot Green = nuoc may (neu co).
 */
@Composable
fun BieuDoNuocThang(
    usage: List<LuongNuocThang>,
    maxMonths: Int = 6,
    modifier: Modifier = Modifier,
) {
    val data = usage.take(maxMonths).reversed()
    if (data.isEmpty()) return
    val max = data.maxOfOrNull { maxOf(it.bomLit, it.nuocMayLit ?: 0.0) }
        ?.coerceAtLeast(1.0) ?: 1.0

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        data.forEach { m ->
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    CotDon((m.bomLit / max).toFloat(), SH.Cyan, Modifier.weight(1f))
                    m.nuocMayLit?.let {
                        CotDon((it / max).toFloat(), SH.Green, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(m.nhanNgan, style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CotDon(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxHeight(fraction.coerceIn(0.03f, 1f))
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
            .background(color)
    )
}

fun dinhDangThoiGianChay(giay: Long): String {
    val h = giay / 3600
    val m = (giay % 3600) / 60
    val s = giay % 60
    return when {
        h > 0 -> "%d giờ %02d phút".format(h, m)
        m > 0 -> "%d phút %02d giây".format(m, s)
        else -> "$s giây"
    }
}

fun catSoThapPhan(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else String.format("%.1f", v)

package com.sovereign.dragonscale.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sovereign.dragonscale.network.GeoIpClient
import com.sovereign.dragonscale.network.GeoIpResponse
import com.sovereign.dragonscale.ui.theme.*
import kotlin.math.*

// ===========================================================================
// Realm Map — Global equirectangular parchment map
// ===========================================================================

@Composable
fun ThreatMapPanel(
    isConnected: Boolean,
    preVpnUserLoc: GeoIpResponse? = null,
    serverIp: String = "35.206.67.49",
    modifier: Modifier = Modifier
) {
    val userLoc = preVpnUserLoc
    var serverLoc by remember { mutableStateOf<GeoIpResponse?>(null) }

    LaunchedEffect(serverIp) {
        serverLoc = null
    }

    LaunchedEffect(isConnected, serverIp) {
        if (isConnected) {
            kotlinx.coroutines.delay(2500)
            var attempts = 0
            while (serverLoc == null && attempts < 6) {
                try {
                    val loc = GeoIpClient.lookupWithFallback(serverIp)
                    if (loc.latitude != 0.0) {
                        serverLoc = loc
                        break
                    }
                } catch (_: Exception) {}
                attempts++
                if (attempts < 6) kotlinx.coroutines.delay(3000)
            }
        } else {
            serverLoc = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "REALM MAP — THE KNOWN WORLD",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.5.sp),
                color = TextMuted
            )
            if (isConnected && userLoc != null) {
                Text(
                    "${userLoc?.ip} ➜ $serverIp",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace, fontSize = 9.sp
                    ),
                    color = KeepGold
                )
            }
        }

        Card(
            Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E0C0A)),
            border = androidx.compose.foundation.BorderStroke(1.dp, KeepGold.copy(alpha = 0.25f))
        ) {
            Box(Modifier.fillMaxSize()) {
                WorldMapCanvas(userLoc, serverLoc, isConnected)

                if (isConnected && userLoc != null && serverLoc != null) {
                    Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                        LocBadge("REALM", "${userLoc!!.city}, ${userLoc!!.region}", KeepGold)
                        Spacer(Modifier.height(3.dp))
                        LocBadge("KEEP", "${serverLoc!!.city}, ${serverLoc!!.region}", StatusConnected)
                    }
                    Column(
                        Modifier.align(Alignment.TopEnd).padding(10.dp)
                            .background(Color(0xDD0E0C0A), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "● SECURE PASSAGE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp, letterSpacing = 1.sp
                            ),
                            color = StatusConnected
                        )
                        Text(
                            "WireGuard · ChaCha20",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                            color = TextMuted
                        )
                    }
                }
                if (!isConnected && userLoc == null) {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "CHARTING THE REALM…",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                            color = TextMuted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Lower the drawbridge to light the secure path",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                            color = TextMuted.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocBadge(tag: String, info: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.background(Color(0xDD0E0C0A), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Box(Modifier.size(6.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(6.dp))
        Text(
            tag,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold, fontSize = 9.sp
            ),
            color = color
        )
        Spacer(Modifier.width(6.dp))
        Text(
            info,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
            color = TextSecondary
        )
    }
}

// ===========================================================================
// Global projection (equirectangular)
// ===========================================================================

private data class MapView(
    val offsetX: Float, val offsetY: Float,
    val mapW: Float, val mapH: Float
)

private fun computeWorldView(canvasW: Float, canvasH: Float, pad: Float): MapView {
    val availW = canvasW - 2 * pad
    val availH = canvasH - 2 * pad
    // World equirectangular aspect ≈ 2:1
    val aspect = 2.0
    val (mapW, mapH) = if (availW / availH > aspect) {
        (availH * aspect).toFloat() to availH
    } else {
        availW to (availW / aspect).toFloat()
    }
    val offsetX = pad + (availW - mapW) / 2f
    val offsetY = pad + (availH - mapH) / 2f
    return MapView(offsetX, offsetY, mapW, mapH)
}

/** lat [-90,90], lon [-180,180] → canvas point */
private fun projectWorld(lat: Double, lon: Double, mv: MapView): Offset {
    val x = mv.offsetX + ((lon + 180.0) / 360.0 * mv.mapW).toFloat()
    val y = mv.offsetY + ((90.0 - lat) / 180.0 * mv.mapH).toFloat()
    return Offset(
        x.coerceIn(mv.offsetX, mv.offsetX + mv.mapW),
        y.coerceIn(mv.offsetY, mv.offsetY + mv.mapH)
    )
}

// Simplified continent outlines (lon, lat pairs) for a distinctive parchment world
private val CONTINENTS: List<List<Pair<Double, Double>>> = listOf(
    // North America (simplified)
    listOf(
        -168.0 to 65.0, -140.0 to 70.0, -100.0 to 72.0, -60.0 to 60.0, -55.0 to 47.0,
        -65.0 to 45.0, -75.0 to 35.0, -80.0 to 25.0, -97.0 to 26.0, -110.0 to 23.0,
        -125.0 to 38.0, -130.0 to 50.0, -155.0 to 58.0, -168.0 to 65.0
    ),
    // South America
    listOf(
        -80.0 to 12.0, -60.0 to 5.0, -35.0 to -5.0, -35.0 to -25.0, -55.0 to -55.0,
        -70.0 to -50.0, -75.0 to -20.0, -80.0 to 0.0, -80.0 to 12.0
    ),
    // Europe
    listOf(
        -10.0 to 36.0, -9.0 to 44.0, -5.0 to 48.0, 0.0 to 51.0, 10.0 to 55.0,
        20.0 to 70.0, 30.0 to 70.0, 40.0 to 65.0, 30.0 to 45.0, 20.0 to 40.0,
        10.0 to 38.0, 0.0 to 36.0, -10.0 to 36.0
    ),
    // Africa
    listOf(
        -17.0 to 15.0, -5.0 to 35.0, 10.0 to 37.0, 32.0 to 31.0, 43.0 to 12.0,
        51.0 to 10.0, 40.0 to -5.0, 40.0 to -25.0, 20.0 to -35.0, 18.0 to -30.0,
        12.0 to 0.0, -5.0 to 5.0, -17.0 to 15.0
    ),
    // Asia
    listOf(
        40.0 to 65.0, 60.0 to 70.0, 100.0 to 75.0, 140.0 to 70.0, 170.0 to 65.0,
        145.0 to 45.0, 130.0 to 35.0, 120.0 to 20.0, 100.0 to 5.0, 95.0 to 15.0,
        80.0 to 10.0, 70.0 to 25.0, 60.0 to 25.0, 45.0 to 40.0, 40.0 to 65.0
    ),
    // Australia
    listOf(
        113.0 to -22.0, 130.0 to -12.0, 145.0 to -15.0, 153.0 to -28.0,
        145.0 to -38.0, 115.0 to -35.0, 113.0 to -22.0
    ),
)

@Composable
private fun WorldMapCanvas(
    userGeo: GeoIpResponse?, serverGeo: GeoIpResponse?, isConnected: Boolean
) {
    val anim = rememberInfiniteTransition(label = "realm")
    val pulseR by anim.animateFloat(
        8f, 26f,
        infiniteRepeatable(tween(2200, easing = EaseInOutCubic), RepeatMode.Reverse),
        label = "pr"
    )
    val pulseA by anim.animateFloat(
        0.85f, 0.08f,
        infiniteRepeatable(tween(2200, easing = EaseInOutCubic), RepeatMode.Reverse),
        label = "pa"
    )
    val beamT by anim.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(3200, easing = LinearEasing)),
        label = "bt"
    )
    val parchmentShift by anim.animateFloat(
        0f, 12f,
        infiniteRepeatable(tween(12000, easing = LinearEasing)),
        label = "ps"
    )

    val measurer = rememberTextMeasurer()

    Canvas(Modifier.fillMaxSize().padding(4.dp)) {
        val w = size.width
        val h = size.height
        val pad = 10f
        val mv = computeWorldView(w, h, pad)

        // Parchment-tinted night sea
        drawRect(Color(0xFF12100E))
        drawParchmentGrid(w, h, parchmentShift)
        drawContinents(mv)
        drawGraticule(mv)

        if (userGeo != null) {
            val uPt = projectWorld(userGeo.latitude, userGeo.longitude, mv)
            if (!uPt.x.isNaN() && !uPt.y.isNaN()) {
                drawRealmPin(uPt, KeepGold, pulseR, pulseA, isCastle = false)
                drawLabel(uPt, "Your Realm", measurer, KeepGold)
            }
        }

        if (isConnected && userGeo != null && serverGeo != null) {
            var uPt = projectWorld(userGeo.latitude, userGeo.longitude, mv)
            val sPt = projectWorld(serverGeo.latitude, serverGeo.longitude, mv)
            val valid = !uPt.x.isNaN() && !uPt.y.isNaN() && !sPt.x.isNaN() && !sPt.y.isNaN()
            if (valid) {
                val dist = hypot((sPt.x - uPt.x).toDouble(), (sPt.y - uPt.y).toDouble()).toFloat()
                if (dist < 30f && dist >= 0f) {
                    uPt = Offset(uPt.x - 36f, uPt.y + 22f)
                }
                if (dist > 1f) {
                    drawSecurePath(uPt, sPt, beamT)
                }
                drawRealmPin(uPt, KeepGold, pulseR, pulseA, isCastle = false)
                drawRealmPin(sPt, StatusConnected, pulseR * 0.75f, pulseA, isCastle = true)
                drawLabel(uPt, "Your Realm", measurer, KeepGold)
                drawLabel(sPt, "Sovereign Keep", measurer, StatusConnected)
            }
        } else if (userGeo != null) {
            // Still show user pin alone
        }
    }
}

private fun DrawScope.drawParchmentGrid(w: Float, h: Float, scroll: Float) {
    val fine = 18f
    val c = Color(0xFF2A2418)
    var y = scroll % fine
    while (y < h) {
        drawLine(c, Offset(0f, y), Offset(w, y), 0.4f)
        y += fine
    }
    var x = 0f
    while (x < w) {
        drawLine(c, Offset(x, 0f), Offset(x, h), 0.4f)
        x += fine
    }
}

private fun DrawScope.drawGraticule(mv: MapView) {
    val line = Color(0xFF3A3224)
    // meridians every 30°, parallels every 30°
    for (lon in -180..180 step 30) {
        val a = projectWorld(85.0, lon.toDouble(), mv)
        val b = projectWorld(-85.0, lon.toDouble(), mv)
        drawLine(line, a, b, 0.6f)
    }
    for (lat in -60..60 step 30) {
        val a = projectWorld(lat.toDouble(), -180.0, mv)
        val b = projectWorld(lat.toDouble(), 180.0, mv)
        drawLine(line, a, b, 0.6f)
    }
    // map frame
    drawRect(
        color = KeepGold.copy(alpha = 0.35f),
        topLeft = Offset(mv.offsetX, mv.offsetY),
        size = androidx.compose.ui.geometry.Size(mv.mapW, mv.mapH),
        style = Stroke(width = 1.5f)
    )
}

private fun DrawScope.drawContinents(mv: MapView) {
    val fill = Color(0xFF2A241C)
    val stroke = Color(0xFF5C4E38)
    for (poly in CONTINENTS) {
        if (poly.size < 3) continue
        val path = Path()
        val first = projectWorld(poly[0].second, poly[0].first, mv)
        path.moveTo(first.x, first.y)
        for (i in 1 until poly.size) {
            val p = projectWorld(poly[i].second, poly[i].first, mv)
            path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path, fill)
        drawPath(path, stroke, style = Stroke(width = 1.2f))
    }
}

private fun DrawScope.drawSecurePath(from: Offset, to: Offset, t: Float) {
    val mid = Offset(
        (from.x + to.x) / 2f,
        min(from.y, to.y) - abs(to.x - from.x) * 0.15f
    )
    val path = Path().apply {
        moveTo(from.x, from.y)
        quadraticBezierTo(mid.x, mid.y, to.x, to.y)
    }
    drawPath(
        path,
        KeepGold.copy(alpha = 0.35f),
        style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), t * 20f))
    )
    // traveling courier spark
    val px = (1 - t) * (1 - t) * from.x + 2 * (1 - t) * t * mid.x + t * t * to.x
    val py = (1 - t) * (1 - t) * from.y + 2 * (1 - t) * t * mid.y + t * t * to.y
    if (!px.isNaN() && !py.isNaN()) {
        drawCircle(KeepGold, 4f, Offset(px, py))
        drawCircle(KeepGold.copy(alpha = 0.3f), 10f, Offset(px, py))
    }
}

private fun DrawScope.drawRealmPin(
    center: Offset,
    color: Color,
    pulseR: Float,
    pulseA: Float,
    isCastle: Boolean
) {
    drawCircle(color.copy(alpha = pulseA * 0.4f), pulseR, center)
    drawCircle(color, if (isCastle) 7f else 5.5f, center)
    drawCircle(Color(0xFF0E0C0A), if (isCastle) 3f else 2.5f, center)
    if (isCastle) {
        // tiny battlement mark
        drawLine(color, Offset(center.x - 5f, center.y - 10f), Offset(center.x - 5f, center.y - 16f), 2f)
        drawLine(color, Offset(center.x, center.y - 10f), Offset(center.x, center.y - 18f), 2f)
        drawLine(color, Offset(center.x + 5f, center.y - 10f), Offset(center.x + 5f, center.y - 16f), 2f)
        drawLine(color, Offset(center.x - 6f, center.y - 10f), Offset(center.x + 6f, center.y - 10f), 2f)
    }
}

private fun DrawScope.drawLabel(
    at: Offset,
    text: String,
    measurer: androidx.compose.ui.text.TextMeasurer,
    color: Color
) {
    val layout = measurer.measure(
        text = text,
        style = TextStyle(
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Serif
        )
    )
    drawText(
        layout,
        topLeft = Offset(at.x + 10f, at.y - layout.size.height / 2f)
    )
}

package com.sovereign.dragonscale.ui.theme

import androidx.compose.ui.graphics.Color

// ---- Sovereign Keep — Medieval Castle Defense Palette ----

// Primary — Banner crimson & forge gold
val KeepCrimson = Color(0xFFB33A3A)
val KeepCrimsonDim = Color(0xFF7A2424)
val KeepGold = Color(0xFFC9A227)
val KeepGoldDim = Color(0xFF8A7018)
val KeepGoldGlow = Color(0x40C9A227)

// Secondary — Moss & cold iron
val KeepMoss = Color(0xFF4A6B4A)
val KeepIron = Color(0xFF6B7280)
val KeepSteel = Color(0xFF9CA3AF)

// Surface — night stone & parchment
val SurfaceDeep = Color(0xFF0B0A09)
val SurfaceDark = Color(0xFF141210)
val SurfaceCard = Color(0xFF1C1814)
val SurfaceCardElevated = Color(0xFF252019)
val Parchment = Color(0xFFE8D5A3)
val ParchmentDim = Color(0xFFC4B07A)

// On-surface text
val TextPrimary = Color(0xFFF2E8D5)
val TextSecondary = Color(0xFFB8A88A)
val TextMuted = Color(0xFF6B6254)

// Status — fortress states
val StatusConnected = Color(0xFF3D8B5A)      // Moat secure
val StatusDisconnected = Color(0xFFA63D3D)   // Breach
val StatusConnecting = Color(0xFFC9A227)     // Raising drawbridge

// Legacy aliases (map old cyber names so partial refs compile during transition)
val DragonCyan = KeepGold
val DragonCyanDim = KeepGoldDim
val DragonCyanGlow = KeepGoldGlow
val DragonViolet = KeepCrimson
val DragonVioletDim = KeepCrimsonDim
val DragonRed = KeepCrimson
val DragonRedDim = KeepCrimsonDim

package com.slesdrafts.slengine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val destinations = Tab.entries.filter { it.inBar }

/**
 * An ordinary, fixed Material-style navigation dock with a wallpaper-coloured active indicator.
 * It owns its layout space: no recording or blurring the whole page, duplicate labels, animated
 * shader/lens or per-frame spring simulation, and it never covers the end of the scrolling page.
 */
@Composable
internal fun BottomBar(tab: Tab, modifier: Modifier = Modifier, onSelect: (Tab) -> Unit) {
    val active = when (tab) { Tab.Me, Tab.OverlayBehavior -> Tab.Settings; Tab.Draft -> Tab.History; else -> tab }
    Column(modifier.fillMaxWidth().background(SlesColors.Surface), horizontalAlignment = Alignment.CenterHorizontally) {
        Hairline()
        Row(Modifier.navigationBarsPadding().widthIn(max = 640.dp).fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Top) {
            for (destination in destinations) {
                TabSlot(destination, destination == active, Modifier.weight(1f)) { onSelect(destination) }
            }
        }
    }
}

@Composable
private fun TabSlot(tab: Tab, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    val compact = LocalDensity.current.fontScale > 1.2f
    val (icon, label) = when (tab) {
        Tab.Live -> Glyph.Scan to t("Live", "Live")
        Tab.Draft -> Glyph.Swords to t("Draften", "Draft")
        Tab.Overlay -> Glyph.Layers to t("Overlay", "Overlay")
        Tab.History -> Glyph.History to if (compact) t("Zuletzt", "Recent") else t("Verlauf", "History")
        Tab.Me -> Glyph.Person to t("Ich", "Me")
        Tab.Settings, Tab.OverlayBehavior -> Glyph.Sliders to if (compact) t("Optionen", "Options") else t("Einstellungen", "Settings")
    }
    val colors = MaterialTheme.colorScheme
    Column(modifier.heightIn(min = 62.dp).clip(RoundedCornerShape(16.dp))
        .selectable(active, role = Role.Tab, onClick = onClick)
        .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(width = 58.dp, height = 30.dp).clip(RoundedCornerShape(18.dp))
            .background(if (active) colors.primary else SlesColors.Surface), contentAlignment = Alignment.Center) {
            GlyphIcon(icon, 21.dp, if (active) colors.onPrimary else SlesColors.TextSecondary)
        }
        Text(label, color = if (active) colors.primary else SlesColors.TextSecondary,
            fontSize = if (narrow) 10.sp else 11.sp, lineHeight = 14.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

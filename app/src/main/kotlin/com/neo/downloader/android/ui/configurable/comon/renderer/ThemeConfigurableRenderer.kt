package com.neo.downloader.android.ui.configurable.comon.renderer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.neo.downloader.android.ui.configurable.ConfigTemplate
import com.neo.downloader.android.ui.configurable.NextIcon
import com.neo.downloader.android.ui.configurable.RenderSpinnerInSheet
import com.neo.downloader.android.ui.configurable.TitleAndDescription
import com.neo.downloader.shared.ui.configurable.ConfigurableRenderer
import com.neo.downloader.shared.ui.configurable.ConfigurableUiProps
import com.neo.downloader.shared.ui.configurable.isConfigEnabled
import com.neo.downloader.shared.ui.configurable.item.ThemeConfigurable
import com.neo.downloader.shared.ui.widget.Text
import com.neo.downloader.shared.util.ui.icon.MyIcons
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.widget.MyIcon
import ir.neo.util.ifThen

object ThemeConfigurableRenderer : ConfigurableRenderer<ThemeConfigurable> {
    @Composable
    override fun RenderConfigurable(configurable: ThemeConfigurable, configurableUiProps: ConfigurableUiProps) {
        RenderThemeConfig(configurable, configurableUiProps)
    }

    @Composable
    private fun RenderThemeConfig(cfg: ThemeConfigurable, configurableUiProps: ConfigurableUiProps) {
        val value by cfg.stateFlow.collectAsState()
        val setValue = cfg::set
        val enabled = isConfigEnabled()
        val rows = remember(cfg.possibleValues) { cfg.possibleValues.chunked(2) }
        androidx.compose.foundation.layout.Column(
            modifier = configurableUiProps.modifier
                .padding(configurableUiProps.itemPaddingValues)
                .ifThen(!enabled) {
                    alpha(0.5f)
                }
        ) {
            TitleAndDescription(cfg, true)
            Spacer(Modifier.size(10.dp))
            rows.forEachIndexed { rowIndex, rowItems ->
                if (rowIndex > 0) {
                    Spacer(Modifier.size(8.dp))
                }
                Row(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowItems.forEach { option ->
                        val isSelected = option == value
                        val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
                        val borderColor = if (isSelected) {
                            myColors.primary
                        } else {
                            myColors.onSurface.copy(alpha = 0.12f)
                        }
                        val bgColor = if (isSelected) {
                            myColors.primary.copy(alpha = if (myColors.isLight) 0.10f else 0.14f)
                        } else {
                            myColors.surface
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clip(cardShape)
                                .border(if (isSelected) 1.5.dp else 1.dp, borderColor, cardShape)
                                .background(bgColor)
                                .clickable(enabled = enabled) { setValue(option) }
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                        ) {
                            Spacer(
                                Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, myColors.onSurface.copy(alpha = 0.25f), CircleShape)
                                    .background(option.color)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = cfg.describe(option).rememberString(),
                                maxLines = 1,
                                fontWeight = if (isSelected) {
                                    androidx.compose.ui.text.font.FontWeight.Bold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Medium
                                },
                                color = if (isSelected) myColors.primary else myColors.onSurface,
                            )
                        }
                    }
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

}

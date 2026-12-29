package com.neo.downloader.android.pages.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.neo.downloader.resources.Res
import com.neo.downloader.shared.util.div
import com.neo.downloader.shared.util.ui.icon.MyIcons
import com.neo.downloader.shared.util.ui.myColors
import com.neo.downloader.shared.util.ui.theme.myShapes
import com.neo.downloader.shared.util.ui.widget.MyIcon
import ir.neo.util.compose.IconSource
import ir.neo.util.compose.StringSource
import ir.neo.util.compose.asStringSource

object BottomNavigationConstants {
    const val DEFAULT_ICON_SIZE = 20
    const val DEFAULT_ICON_PADDING = 16
}

@Composable
fun BottomNavigation(
    modifier: Modifier,
    component: HomeComponent,
) {
    val isShowingAddMenu by component.isAddMenuShowing.collectAsState()
    val isMainMenuShowing by component.isMainMenuShowing.collectAsState()
    val isCategoryFilterMenuShowing by component.isCategoryFilterShowing.collectAsState()
    val filterMode = component.filterMode.value
    Row(
        modifier
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
        val borderColor = if (myColors.isLight) {
            myColors.onSurface / 0.12f
        } else {
            myColors.primary / 0.28f
        }
        val barBackground = if (myColors.isLight) {
            myColors.surface.copy(alpha = 0.94f)
        } else {
            myColors.surface.copy(alpha = 0.92f)
        }
        Box(
            Modifier
                .weight(1f)
                .height(IntrinsicSize.Max)
                .shadow(
                    elevation = if (myColors.isLight) 8.dp else 16.dp,
                    shape = pillShape,
                    ambientColor = if (myColors.isLight) myColors.onBackground / 0.08f else myColors.glowColor,
                    spotColor = if (myColors.isLight) myColors.onBackground / 0.08f else myColors.glowColor,
                )
                .clip(pillShape)
                .border(1.dp, borderColor, pillShape)
                .background(barBackground)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottonNavigationItem(
                    icon = MyIcons.earth,
                    contentDescription = Res.string.browser.asStringSource(),
                    onClick = component::openBrowser,
                    modifier = Modifier.weight(1f),
                    isSelected = false,
                    iconSize = 20.dp,
                )
                when (filterMode) {
                    is HomeComponent.FilterMode.Queue -> {
                        QueueIndicator(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(pillShape),
                            filterMode,
                            isSelected = isCategoryFilterMenuShowing,
                        ) {
                            component.setIsCategoryFilterShowing(!isCategoryFilterMenuShowing)
                        }
                    }

                    is HomeComponent.FilterMode.Status -> {
                        FilterStatusIndicator(
                            component,
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(pillShape),
                            filterMode,
                            isSelected = isCategoryFilterMenuShowing,
                            onClick = {
                                component.setIsCategoryFilterShowing(!isCategoryFilterMenuShowing)
                            }
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    RenderAddMenu(component)
                    BottonNavigationItem(
                        icon = MyIcons.add,
                        contentDescription = Res.string.add.asStringSource(),
                        onClick = {
                            component.setIsAddMenuShowing(!isShowingAddMenu)
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight(),
                        isSelected = isShowingAddMenu,
                    )
                }
                Box(Modifier.weight(1f)) {
                    RenderMainMenu(component)
                    BottonNavigationItem(
                        icon = MyIcons.menu,
                        contentDescription = Res.string.menu.asStringSource(),
                        onClick = {
                            component.setIsMainMenuShowing(!isMainMenuShowing)
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight(),
                        isSelected = isMainMenuShowing,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottonNavigationItem(
    icon: IconSource,
    contentDescription: StringSource,
    onClick: () -> Unit,
    modifier: Modifier,
    isSelected: Boolean,
    iconSize: androidx.compose.ui.unit.Dp = BottomNavigationConstants.DEFAULT_ICON_SIZE.dp,
) {
    val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
    val contentTint = if (isSelected) myColors.onPrimary else myColors.onSurface
    Box(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(pillShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BottomNavigationSelectedIndicator(isSelected)
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            MyIcon(
                icon = icon,
                contentDescription = contentDescription.rememberString(),
                modifier = Modifier.size(iconSize),
                tint = contentTint,
            )
            if (isSelected) {
                Spacer(Modifier.width(6.dp))
                com.neo.downloader.shared.ui.widget.Text(
                    text = contentDescription.rememberString(),
                    color = contentTint,
                    fontSize = com.neo.downloader.shared.util.ui.theme.myTextSizes.xs,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun BoxScope.BottomNavigationSelectedIndicator(
    isSelected: Boolean,
) {
    if (isSelected) {
        val pillShape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
        Box(
            Modifier
                .matchParentSize()
                .clip(pillShape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(myColors.primary, myColors.primaryVariant)
                    )
                )
        )
    }
}

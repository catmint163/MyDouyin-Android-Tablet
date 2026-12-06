package dev.margbug.mydouyin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.margbug.mydouyin.R
import dev.margbug.mydouyin.ui.cupertino.CupertinoTabItem
import dev.margbug.mydouyin.ui.cupertino.FloatingGlass
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors

internal val LocalTabletLayout = compositionLocalOf { false }
internal val TabletRailGutter = 88.dp
internal val DesktopHeaderHeight = 44.dp

private val AppMode.iconResource: Int
    get() = when (this) {
        AppMode.DOUYIN -> R.drawable.platform_douyin
        AppMode.HONGGUO -> R.drawable.platform_hongguo
        AppMode.TIKTOK -> R.drawable.platform_tiktok
        AppMode.BILI -> R.drawable.platform_bilibili
        AppMode.YOUTUBE -> R.drawable.platform_youtube
        AppMode.RENREN -> R.drawable.platform_renren
        AppMode.TVBOX -> R.drawable.platform_tvbox
    }

@Composable
internal fun DesktopHeader(
    mode: AppMode,
    query: String,
    onQueryChanged: (String) -> Unit,
    onModeSelected: (AppMode) -> Unit,
    onSearch: () -> Unit,
    account: SourceAccount?,
    onAccount: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = LocalCupertinoColors.current
    val onMedia = LocalOnDarkMedia.current
    val foreground = if (onMedia) Color.White else colors.label
    val secondary = if (onMedia) Color.White.copy(alpha = 0.78f) else colors.secondaryLabel
    var switcherOpen by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth().height(DesktopHeaderHeight).padding(horizontal = 12.dp)) {
        val searchWidth = (maxWidth * 0.32f).coerceAtMost(460.dp)
        Box(Modifier.align(Alignment.CenterStart)) {
            FloatingGlass(clear = true) {
                Row(
                    Modifier.height(34.dp).clickable(role = Role.Button) { switcherOpen = true }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Image(painterResource(mode.iconResource), null, Modifier.size(21.dp))
                    Text(mode.brand, color = foreground, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.KeyboardArrowDown, "切换平台", Modifier.size(13.dp), tint = secondary)
                }
            }
            DropdownMenu(
                expanded = switcherOpen,
                onDismissRequest = { switcherOpen = false },
                containerColor = if (onMedia) Color(0xFF20232B) else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp)
            ) {
                AppMode.entries.forEach { platform ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(platform.brand, color = foreground, style = MaterialTheme.typography.labelLarge)
                                if (platform.brand != platform.label) {
                                    Text(platform.label, color = secondary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        },
                        leadingIcon = { Image(painterResource(platform.iconResource), null, Modifier.size(26.dp)) },
                        trailingIcon = if (mode == platform) {
                            { Icon(Icons.Default.Check, "当前平台", Modifier.size(16.dp), tint = colors.accent) }
                        } else null,
                        onClick = {
                            switcherOpen = false
                            onModeSelected(platform)
                        }
                    )
                }
            }
        }
        if (!compact) FloatingGlass(
            Modifier.align(Alignment.Center).width(searchWidth).height(33.dp),
            clear = true
        ) {
            Row(
                Modifier.fillMaxSize().padding(start = 14.dp, end = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val inputStyle = MaterialTheme.typography.labelLarge
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChanged,
                    singleLine = true,
                    textStyle = inputStyle.copy(color = foreground),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box {
                            if (query.isEmpty()) Text("搜索你感兴趣的内容", color = secondary, style = inputStyle,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            field()
                        }
                    }
                )
                Box(Modifier.width(1.dp).height(13.dp).background(secondary.copy(alpha = 0.22f)))
                Row(
                    Modifier.fillMaxHeight().clip(CircleShape).clickable(onClick = onSearch)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Search, null, Modifier.size(15.dp), tint = foreground)
                    Text("搜索", color = foreground, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (compact) FloatingGlass(Modifier.size(34.dp), clear = true) {
                Box(Modifier.matchParentSize().clickable(role = Role.Button, onClick = onSearch),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Search, "搜索${mode.label}", Modifier.size(17.dp), tint = foreground)
                }
            }
            SourceAccountButton(mode, account, foreground, onAccount)
        }
    }
}

@Composable
internal fun CompactNavigation(
    tabs: List<CupertinoTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val foreground = if (LocalOnDarkMedia.current) Color.White else LocalCupertinoColors.current.label
    FloatingGlass(modifier) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(3.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Row(
                    Modifier.height(37.dp).clip(CircleShape)
                        .background(if (selected) foreground.copy(alpha = 0.14f) else Color.Transparent)
                        .selectable(selected, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(tab.icon, null, Modifier.size(15.dp), tint = foreground)
                    Text(tab.title, color = foreground, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun <T> FloatingTabs(
    items: List<T>,
    selectedIndex: Int,
    labelOf: (T) -> String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val foreground = if (LocalOnDarkMedia.current) Color.White else LocalCupertinoColors.current.label
    FloatingGlass(modifier) {
        Row(Modifier.fillMaxWidth().height(40.dp).padding(3.dp).selectableGroup()) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .background(if (selected) foreground.copy(alpha = 0.17f) else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) }),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        labelOf(item),
                        color = foreground.copy(alpha = if (selected) 1f else 0.77f),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun TabletNavigation(
    tabs: List<CupertinoTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    dividerAfter: Set<Int> = setOf(0),
    modifier: Modifier = Modifier
) {
    val colors = LocalCupertinoColors.current
    val foreground = if (LocalOnDarkMedia.current) Color.White else colors.label
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var pinnedOpen by remember { mutableStateOf(false) }
    var dismissedWhileHovered by remember { mutableStateOf(false) }
    val expanded = pinnedOpen || hovered && !dismissedWhileHovered

    LaunchedEffect(hovered) {
        if (!hovered) dismissedWhileHovered = false
    }

    fun close() {
        pinnedOpen = false
        dismissedWhileHovered = hovered
    }

    BackHandler(enabled = expanded, onBack = ::close)
    FloatingGlass(
        modifier.animateContentSize().hoverable(hover),
        shape = RoundedCornerShape(22.dp)
    ) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 8.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(foreground.copy(alpha = 0.12f))
                .clickable(role = Role.Button) { if (expanded) close() else pinnedOpen = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (expanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                if (expanded) "收起导航" else "展开导航",
                Modifier.size(20.dp),
                tint = foreground
            )
        }
        tabs.forEachIndexed { index, tab ->
            val selected = selectedIndex == index
            val tint = if (selected) colors.accent else foreground.copy(alpha = 0.88f)
            val item = Modifier.width(if (expanded) 110.dp else 44.dp).height(42.dp)
                .clip(CircleShape)
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = {
                        close()
                        onSelect(index)
                    }
                )
            val content: @Composable () -> Unit = {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(44.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Icon(tab.icon, if (expanded) null else tab.title, Modifier.size(20.dp), tint = tint)
                    }
                    if (expanded) {
                        Text(tab.title, color = foreground, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
            Box(item.background(if (selected) foreground.copy(alpha = 0.12f) else Color.Transparent)) {
                content()
            }
            if (index in dividerAfter) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 1.dp)
                    .width(if (expanded) 90.dp else 24.dp).height(1.dp).background(colors.separator))
            }
        }
    }
    }
}

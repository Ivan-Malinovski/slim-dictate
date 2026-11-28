// Added for Slim Dictate (see README.md).
// The parts the redesigned screens are built from: a page without an app bar, its two columns on wide windows,
// cards, grouped rows, pill buttons and the tabs (a bottom bar, or a rail at the side). Colours come from the
// theme (SlimTheme.kt). Titles are literals.

package dev.patrickgold.florisboard.app.settings.slim

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.lib.compose.LocalPreviewFieldController
import org.florisboard.lib.android.AndroidVersion
import org.florisboard.lib.compose.autoMirrorForRtl

/** The bottom tabs. Each one opens [route]; the bar shows on these screens only. */
enum class SlimTab(val label: String, val icon: ImageVector, val route: Any) {
    Home("Home", Icons.Outlined.Home, Routes.Settings.Home),
    Dictionary("Dictionary", Icons.AutoMirrored.Outlined.MenuBook, Routes.Settings.SlimDictionary()),
    Tone("Tone", Icons.Outlined.ChatBubbleOutline, Routes.Settings.DictateStyles),
    Settings("Settings", Icons.Outlined.Tune, Routes.Settings.SlimSettings),
}

/** The tab [destination] is the top screen of, or null for every other screen. */
fun slimTabFor(destination: NavDestination?): SlimTab? = when {
    destination == null -> null
    destination.hasRoute<Routes.Settings.Home>() -> SlimTab.Home
    destination.hasRoute<Routes.Settings.SlimDictionary>() -> SlimTab.Dictionary
    destination.hasRoute<Routes.Settings.DictateStyles>() -> SlimTab.Tone
    destination.hasRoute<Routes.Settings.SlimSettings>() -> SlimTab.Settings
    else -> null
}

/**
 * Goes to a tab. The back stack stays one tab deep above Home, and each tab comes back as it was left.
 * [route] differs from the tab's own when a screen opens a tab at a particular place; it then starts fresh.
 */
fun NavController.openSlimTab(tab: SlimTab, route: Any = tab.route) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = route == tab.route
    }
}

/** Whether the window is wide enough (an unfolded foldable, a tablet) for the tabs to move to the side. */
@Composable
fun slimSideTabs(): Boolean = SlimScreenPlan.sideTabs(LocalConfiguration.current.screenWidthDp)

@Composable
fun SlimTabBar(current: SlimTab, onSelect: (SlimTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .selectableGroup(),
            ) {
                for (tab in SlimTab.entries) {
                    SlimTabItem(tab, selected = tab == current, onSelect = onSelect, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** The same tabs down the side of a wide window, centred where the thumbs are. */
@Composable
fun SlimTabRail(current: SlimTab, onSelect: (SlimTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxHeight(), color = colors.surfaceContainer) {
        Row {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.systemBars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
                    )
                    .width(92.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 12.dp)
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                for (tab in SlimTab.entries) {
                    SlimTabItem(tab, selected = tab == current, onSelect = onSelect, modifier = Modifier.fillMaxWidth())
                }
            }
            VerticalDivider(thickness = 1.dp, color = colors.outlineVariant)
        }
    }
}

@Composable
private fun SlimTabItem(tab: SlimTab, selected: Boolean, onSelect: (SlimTab) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(tab) }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 32.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                tab.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
        Text(
            tab.label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A scrolling page with a large [title] and no app bar. [onBack] adds a round back button, for pages that are
 * not a tab. On a wide window the content stays centred and no wider than [maxWidth]; pages that split into
 * [SlimColumns] keep the default, one-column pages ask for less.
 */
@Composable
fun SlimPage(
    title: String? = null,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    maxWidth: Dp = 1000.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val previewFieldController = LocalPreviewFieldController.current
    val colors = MaterialTheme.colorScheme

    // The same system bar handling as FlorisScreen, which these pages do without.
    SideEffect {
        previewFieldController?.isVisible = false
        val window = (context as Activity).window
        window.statusBarColor = Color.Transparent.toArgb()
        if (AndroidVersion.ATLEAST_API29_Q) {
            window.navigationBarColor = Color.Transparent.toArgb()
            window.isNavigationBarContrastEnforced = true
        } else {
            window.navigationBarColor = colors.scrim.toArgb()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp),
    ) {
        if (onBack != null) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = colors.surfaceContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(22.dp).autoMirrorForRtl(),
                    )
                }
            }
        }
        if (title != null) {
            Text(
                title,
                modifier = Modifier.padding(top = 12.dp).semantics { heading() },
                fontSize = 34.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.onBackground,
            )
        }
        if (subtitle != null) {
            Text(
                subtitle,
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 16.sp,
                lineHeight = 23.sp,
                color = colors.onSurfaceVariant,
            )
        }
        content()
    }
}

/**
 * Two columns side by side where there is room, otherwise [start], [end] and [below] one under the other. Side by
 * side, [below] follows [start]. [endShift] moves the second column to line its first item up with the first's.
 * The three are composed the same way in both shapes, so folding the phone does not reset them.
 */
@Composable
fun SlimColumns(
    start: @Composable ColumnScope.() -> Unit,
    end: @Composable ColumnScope.() -> Unit,
    endShift: Dp = 0.dp,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    Layout(
        contents = listOf<@Composable () -> Unit>(
            { Column(content = start) },
            { Column(content = end) },
            { Column(content = below) },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) { (startParts, endParts, belowParts), constraints ->
        val width = constraints.maxWidth
        val sideBySide = SlimScreenPlan.twoColumns(width.toDp().value)
        val gap = 24.dp.roundToPx()
        val columnWidth = if (sideBySide) (width - gap) / 2 else width
        val column = Constraints.fixedWidth(columnWidth)
        val first = startParts.single().measure(column)
        val second = endParts.single().measure(column)
        val last = belowParts.single().measure(column)
        if (sideBySide) {
            val shift = endShift.roundToPx()
            layout(width, maxOf(first.height + last.height, second.height + shift)) {
                first.placeRelative(0, 0)
                last.placeRelative(0, first.height)
                second.placeRelative(columnWidth + gap, shift)
            }
        } else {
            layout(width, first.height + second.height + last.height) {
                first.placeRelative(0, 0)
                second.placeRelative(0, first.height)
                last.placeRelative(0, first.height + second.height)
            }
        }
    }
}

/** A quiet remark on why something here has no effect, with the way to change that. */
@Composable
fun SlimNotice(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = colors.onSurfaceVariant,
            )
            TextButton(onClick = onAction) { Text(action, fontWeight = FontWeight.Bold) }
        }
    }
}

/** A large card. [soft] tints it with the accent, for the one thing on a page that wants attention. */
@Composable
fun SlimCard(
    modifier: Modifier = Modifier,
    soft: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = if (soft) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (soft) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Column(modifier = Modifier.padding(22.dp), content = content)
    }
}

/** Rows that belong together: round corners around the group, thin gaps between the rows. */
@Composable
fun SlimGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )
}

/** The shape of a single row inside a [SlimGroup]. */
val SlimRowShape = RoundedCornerShape(6.dp)

@Composable
fun SlimRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    chip: String? = null,
    chevron: Boolean = true,
    shape: RoundedCornerShape = SlimRowShape,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = if (summary != null) 68.dp else 60.dp)
                .padding(start = 18.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                if (summary != null) {
                    Text(
                        summary,
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (chip != null) SlimChip(chip)
            if (chevron) SlimChevron()
        }
    }
}

/** A row that switches something. The whole row is the switch. */
@Composable
fun SlimSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    shape: RoundedCornerShape = SlimRowShape,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = colors.surfaceContainer) {
        Row(
            modifier = Modifier
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .heightIn(min = if (summary != null) 72.dp else 60.dp)
                .padding(start = 18.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f).alpha(if (enabled) 1f else 0.5f)) {
                Text(title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                if (summary != null) {
                    Text(
                        summary,
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
fun SlimChevron() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        modifier = Modifier.size(22.dp),
    )
}

/** A short state word on a tinted pill, such as "On". */
@Composable
fun SlimChip(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun SlimSectionLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp).semantics { heading() },
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The tall pill button. [quiet] is the second choice beside a main one. */
@Composable
fun SlimButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (quiet) colors.surfaceContainerHighest else colors.primary,
            contentColor = if (quiet) colors.onSurface else colors.onPrimary,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** Two or three views of one page, as a segmented switch. */
@Composable
fun SlimSegments(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.surfaceContainer else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

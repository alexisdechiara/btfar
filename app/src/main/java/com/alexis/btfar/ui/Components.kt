package com.alexis.btfar.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alexis.btfar.R
import kotlin.math.roundToInt

/** A screen with a large title that collapses on scroll, as in the Android settings. */
@Composable
fun AppScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /** Stays in sight above the scrolling content. */
    header: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val background = MaterialTheme.colorScheme.surfaceContainer
    val insets = if (onBack == null) WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else WindowInsets.safeDrawing
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = background,
        contentWindowInsets = insets,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour")
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        Column(Modifier.padding(start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction), top = padding.calculateTopPadding())) {
            header?.invoke()
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** Explanation under a group. */
@Composable
fun Footnote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** Items joined in one block; null entries are skipped, so the corners always fit. */
@Composable
fun ItemGroup(vararg items: (@Composable (ListItemShapes) -> Unit)?) {
    val shown = items.filterNotNull()
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        shown.forEachIndexed { i, item -> item(groupShapes(i, shown.size)) }
    }
}

@Composable
private fun groupShapes(index: Int, count: Int): ListItemShapes =
    if (count == 1) ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
    else ListItemDefaults.segmentedShapes(index, count)

@Composable
private fun groupColors() = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceBright,
)

@Composable
private fun LeadingIcon(@DrawableRes icon: Int) = Icon(painterResource(icon), contentDescription = null)

@Composable
fun ActionItem(
    shapes: ListItemShapes,
    title: String,
    supporting: String? = null,
    @DrawableRes icon: Int? = null,
    @DrawableRes trailing: Int? = R.drawable.ic_chevron_right,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        enabled = enabled,
        leadingContent = icon?.let { { LeadingIcon(it) } },
        trailingContent = trailing?.let { { Icon(painterResource(it), contentDescription = null) } },
        supportingContent = supporting?.let { { Text(it) } },
        colors = groupColors(),
    ) { Text(title) }
}

/** Plain information, with optional controls below the text. */
@Composable
fun InfoItem(
    shapes: ListItemShapes,
    title: String,
    supporting: String? = null,
    @DrawableRes icon: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
) {
    SegmentedListItem(
        shapes = shapes,
        leadingContent = icon?.let { { LeadingIcon(it) } },
        trailingContent = trailing,
        verticalAlignment = if (below == null) Alignment.CenterVertically else Alignment.Top,
        supportingContent = if (supporting == null && below == null) null else {
            {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    supporting?.let { Text(it) }
                    below?.let { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { it() } }
                }
            }
        },
        colors = groupColors(),
    ) { Text(title) }
}

@Composable
fun SwitchItem(
    shapes: ListItemShapes,
    title: String,
    supporting: String? = null,
    @DrawableRes icon: Int? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        onClick = { onChange(!checked) },
        shapes = shapes,
        modifier = Modifier.semantics { role = Role.Switch; stateDescription = if (checked) "Activé" else "Désactivé" },
        leadingContent = icon?.let { { LeadingIcon(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        supportingContent = supporting?.let { { Text(it) } },
        colors = groupColors(),
    ) { Text(title) }
}

@Composable
fun ChoiceItem(shapes: ListItemShapes, title: String, supporting: String, selected: Boolean, onClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier = Modifier.semantics { role = Role.RadioButton; stateDescription = if (selected) "Sélectionné" else "Non sélectionné" },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        supportingContent = { Text(supporting) },
        colors = groupColors(),
    ) { Text(title) }
}

@Composable
fun SliderItem(shapes: ListItemShapes, title: String, value: Int, unit: String, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    InfoItem(
        shapes, title,
        below = {
            Text("$value $unit".trim(), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
            Slider(
                value = value.toFloat(),
                onValueChange = { v -> ((v / step).roundToInt() * step).let { if (it != value) onChange(it) } },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                modifier = Modifier.semantics { contentDescription = title },
            )
        },
    )
}

/** Shrinks rather than being cut, for short labels in a fixed width with large text sizes. */
@Composable
fun OneLineText(text: String, style: TextStyle) = Text(
    text, style = style, maxLines = 1, softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
)

/** Connected buttons to pick one of a few options. */
@Composable
fun <T> ConnectedChoice(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, (value, label) ->
            ToggleButton(
                checked = value == selected,
                onCheckedChange = { onSelect(value) },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { OneLineText(label, MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun ButtonIcon(@DrawableRes icon: Int) {
    Icon(
        painterResource(icon), contentDescription = null,
        modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize),
    )
}

typealias GroupItem = @Composable (ListItemShapes) -> Unit

/** Turns a list into items for [ItemGroup]. */
fun <T> List<T>.toItems(item: @Composable (T, ListItemShapes) -> Unit): Array<GroupItem> =
    map<T, GroupItem> { value -> { shapes -> item(value, shapes) } }.toTypedArray()

// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.discover.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.discover.EARLIER_STACK_KEY
import com.ichi2.anki.discover.GrowthStats
import com.ichi2.anki.discover.SessionLength
import com.ichi2.anki.discover.StackGrowth
import com.ichi2.anki.discover.Surprise
import com.ichi2.anki.discover.TodayOption

/**
 * The Today card on top of the Lessons tab: how much to do today, and three lessons to pick
 * from. The full list of stacks stays below it.
 */
@Composable
internal fun TodayCard(
    options: List<TodayOption>,
    length: SessionLength,
    lessonsToday: Int,
    goalReached: Boolean,
    onLength: (SessionLength) -> Unit,
    onOpen: (TodayOption) -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.discover_today), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionLength.entries.forEach { option ->
                    FilterChip(
                        selected = option == length,
                        onClick = { onLength(option) },
                        label = { Text(stringResource(option.label())) },
                    )
                }
            }
            Text(
                if (goalReached) {
                    stringResource(R.string.discover_today_goal_reached)
                } else {
                    "${stringResource(length.hint())} ${stringResource(R.string.discover_today_progress, lessonsToday, length.lessons)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (goalReached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (options.isEmpty()) {
                EmptyText(stringResource(R.string.discover_today_nothing_open))
            }
            options.forEach { option -> TodayOptionRow(option, onClick = { onOpen(option) }) }
        }
    }
}

@Composable
private fun TodayOptionRow(
    option: TodayOption,
    onClick: () -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(option.kind.label()).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(option.lesson.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details =
                listOfNotNull(
                    option.stack.title,
                    option.lesson.readingMinutes?.let { pluralStringResource(R.plurals.discover_reading_minutes, it, it) },
                )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun SessionLength.label() =
    when (this) {
        SessionLength.Short -> R.string.discover_today_length_short
        SessionLength.Normal -> R.string.discover_today_length_normal
        SessionLength.Deep -> R.string.discover_today_length_deep
    }

private fun SessionLength.hint() =
    when (this) {
        SessionLength.Short -> R.string.discover_today_length_short_hint
        SessionLength.Normal -> R.string.discover_today_length_normal_hint
        SessionLength.Deep -> R.string.discover_today_length_deep_hint
    }

private fun TodayOption.Kind.label() =
    when (this) {
        TodayOption.Kind.Path -> R.string.discover_today_option_path
        TodayOption.Kind.Book -> R.string.discover_today_option_book
        TodayOption.Kind.Surprise -> R.string.discover_today_option_surprise
    }

/** One line on the Lessons tab that leads to "What you know". */
@Composable
internal fun GrowthSummaryCard(
    growth: GrowthStats,
    onClick: () -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.discover_growth_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(
                        pluralStringResource(R.plurals.discover_growth_summary, growth.mastered, growth.mastered),
                        growth.lastFourWeeks.takeIf { it != 0 }?.let {
                            stringResource(
                                R.string.discover_growth_last_four_weeks,
                                signed(it),
                            )
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun signed(n: Int) = if (n > 0) "+$n" else "$n"

/** "What you know": mastered cards now, per week, and per path and book. */
@Composable
internal fun GrowthScreen(
    growth: GrowthStats?,
    contentPadding: PaddingValues,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (growth == null) {
            item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                EmptyText(stringResource(R.string.discover_growth_loading))
            }
            return@LazyColumn
        }
        if (growth.total == 0) {
            item { EmptyText(stringResource(R.string.discover_growth_empty)) }
            return@LazyColumn
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${growth.mastered}", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        pluralStringResource(R.plurals.discover_growth_summary, growth.mastered, growth.mastered),
                        growth.lastFourWeeks.takeIf { it != 0 }?.let {
                            stringResource(
                                R.string.discover_growth_last_four_weeks,
                                signed(it),
                            )
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.discover_growth_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (growth.weekly.size >= 2) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.discover_growth_weekly), style = MaterialTheme.typography.labelLarge)
                        WeeklyLine(growth.weekly, Modifier.fillMaxWidth().height(96.dp))
                        Row {
                            Text(
                                "${growth.weekly.first()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${growth.weekly.last()}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.discover_growth_per_stack), style = MaterialTheme.typography.titleMedium) }
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column {
                    growth.stacks.forEachIndexed { index, stack ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        StackGrowthRow(stack)
                    }
                }
            }
        }
        item { GrowthLegend() }
    }
}

@Composable
private fun WeeklyLine(
    values: List<Int>,
    modifier: Modifier,
) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val description = values.joinToString(", ")
    Canvas(modifier.semantics { contentDescription = description }) {
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val stepX = size.width / (values.size - 1)

        fun point(i: Int) = Offset(i * stepX, size.height - size.height * values[i] / max)
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
        val path =
            Path().apply {
                values.indices.forEach { i ->
                    if (i ==
                        0
                    ) {
                        moveTo(point(i).x, point(i).y)
                    } else {
                        lineTo(point(i).x, point(i).y)
                    }
                }
            }
        drawPath(path, line, style = Stroke(width = 3.dp.toPx()))
        drawCircle(line, radius = 5.dp.toPx(), center = point(values.lastIndex))
    }
}

@Composable
private fun StackGrowthRow(stack: StackGrowth) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (stack.key == EARLIER_STACK_KEY) stringResource(R.string.discover_growth_earlier) else stack.title.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        GrowthBar(stack, Modifier.fillMaxWidth().height(10.dp))
        Text(
            stringResource(R.string.discover_growth_counts, stack.mastered, stack.learning, stack.new),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Mastered, learning and new side by side, as parts of all cards of a stack. */
@Composable
private fun GrowthBar(
    stack: StackGrowth,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val parts = listOf(stack.mastered to colors.primary, stack.learning to colors.tertiary, stack.new to colors.surfaceContainerHighest)
    Canvas(modifier.clip(RoundedCornerShape(5.dp))) {
        val total = stack.total.coerceAtLeast(1)
        var x = 0f
        parts.forEach { (count, color) ->
            val w = size.width * count / total
            if (w > 0f) drawRoundRect(color, Offset(x, 0f), Size(w, size.height), CornerRadius(0f))
            x += w
        }
    }
}

@Composable
private fun GrowthLegend() {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(
            R.string.discover_growth_mastered to colors.primary,
            R.string.discover_growth_learning to colors.tertiary,
            R.string.discover_growth_new to colors.surfaceContainerHighest,
        ).forEach { (label, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
                Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** One line after a lesson: the cards of its stack in the collection. */
@Composable
internal fun StackGrowthLine(stack: StackGrowth) {
    if (stack.total == 0 || stack.title == null) return
    Text(
        stringResource(R.string.discover_stack_growth, stack.total, stack.title, stack.mastered),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The surprise after a lesson, when there is one. */
@Composable
internal fun SurpriseCard(
    surprise: Surprise,
    mastered: Int,
) {
    var answerShown by rememberSaveable { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.discover_surprise_label).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            when (surprise) {
                is Surprise.MasteredCount ->
                    Text(
                        if (surprise.count == 1) {
                            stringResource(R.string.discover_surprise_mastered_first)
                        } else {
                            stringResource(R.string.discover_surprise_mastered, surprise.count, mastered.coerceAtLeast(surprise.count))
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                is Surprise.LongInterval ->
                    Text(stringResource(R.string.discover_surprise_interval, surprise.days), style = MaterialTheme.typography.titleMedium)
                is Surprise.FirstInStack ->
                    Text(
                        stringResource(R.string.discover_surprise_first_in_stack, surprise.title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                is Surprise.FromArchive -> {
                    Text(stringResource(R.string.discover_surprise_archive), style = MaterialTheme.typography.bodyMedium)
                    Text(AnnotatedString.fromHtml(surprise.card.question), style = MaterialTheme.typography.titleMedium)
                    if (answerShown) {
                        Text(AnnotatedString.fromHtml(surprise.card.answer), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.discover_surprise_archive_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    } else {
                        TextButton(onClick = { answerShown = true }) { Text(stringResource(R.string.discover_surprise_show_answer)) }
                    }
                }
            }
        }
    }
}

package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalendarDate
import com.example.data.OdiaDayEntry
import com.example.data.OdiaFormatting
import com.example.ui.OdiaCalendarUiState
import com.example.ui.components.PattachitraHeaderContainer
import com.example.ui.theme.LocalOdiaColors

@Composable
fun CalendarScreen(
    uiState: OdiaCalendarUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectMonth: (Int) -> Unit,
    onDateTapped: (CalendarDate) -> Unit,
    onAddReminderForDate: (CalendarDate, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalOdiaColors.current
    val remindersByDate = uiState.remindersByDate

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        // 1. Compact Curved Heritage Header (reduced top/bottom gaps so more content fits on screen)
        item {
            CalendarHeritageHeader(
                currentYear = uiState.currentYear,
                currentMonth = uiState.currentMonth,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onSelectMonth = onSelectMonth
            )
        }

        // 2. Square-Style Colorful Calendar Grid with compact spacing
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReferenceStyleMonthGrid(
                        year = uiState.currentYear,
                        month = uiState.currentMonth,
                        selectedDate = uiState.selectedDate,
                        entriesByKey = uiState.entriesByKey,
                        reminderDateKeys = remindersByDate.keys,
                        onDateTapped = onDateTapped
                    )

                    // Compact Color Legend
                    CalendarColorLegend()

                    // Upcoming / Month Festivals Section Title ("ଆଗାମୀ ପର୍ବ")
                    Text(
                        text = stringResource(R.string.section_upcoming_festivals),
                        style = MaterialTheme.typography.headlineSmall,
                        fontSize = 21.sp,
                        color = colors.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 2.dp, start = 2.dp)
                    )
                }
            }
        }

        // 3. Upcoming Festivals List — Holidays styled in Red, regular festivals in theme secondary
        val monthFestivals = uiState.currentMonthFestivals
        if (monthFestivals.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.empty_month_festivals),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.inkSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        } else {
            items(
                items = monthFestivals,
                key = { it.date.isoKey }
            ) { entry ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    UpcomingFestivalCard(
                        entry = entry,
                        hasReminder = remindersByDate.containsKey(entry.date.isoKey),
                        onClick = { onDateTapped(entry.date) },
                        onReminderClick = { onAddReminderForDate(entry.date, entry.festival) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarHeritageHeader(
    currentYear: Int,
    currentMonth: Int,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectMonth: (Int) -> Unit
) {
    val colors = LocalOdiaColors.current
    val monthRowState = rememberLazyListState()
    LaunchedEffect(currentMonth) {
        monthRowState.animateScrollToItem((currentMonth - 1).coerceIn(0, 11))
    }

    PattachitraHeaderContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 6.dp, bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = OdiaFormatting.sakabdaSamvatLine(currentYear, currentMonth),
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.5.sp,
                        color = colors.accentHighlight,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${OdiaFormatting.monthNameOdia(currentMonth)} ${OdiaFormatting.toOdiaDigits(currentYear)}",
                        style = MaterialTheme.typography.headlineLarge,
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        color = colors.pureWhite,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("calendar_month_title")
                    )
                    Text(
                        text = OdiaFormatting.odiaSolarSpan(currentMonth),
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 13.5.sp,
                        color = colors.pureWhite.copy(alpha = 0.92f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onPreviousMonth,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.pureWhite.copy(alpha = 0.16f))
                            .testTag("prev_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.cd_previous_month),
                            tint = colors.pureWhite,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    IconButton(
                        onClick = onNextMonth,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.pureWhite.copy(alpha = 0.16f))
                            .testTag("next_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.cd_next_month),
                            tint = colors.pureWhite,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Compact Scrollable Month Pills
            LazyRow(
                state = monthRowState,
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(OdiaFormatting.monthsOdia) { index, odiaMonth ->
                    val monthNum = index + 1
                    val isSelected = monthNum == currentMonth
                    Surface(
                        onClick = { onSelectMonth(monthNum) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) colors.accent else colors.pureWhite.copy(alpha = 0.15f),
                        border = if (isSelected) {
                            BorderStroke(1.dp, colors.pureWhite.copy(alpha = 0.85f))
                        } else {
                            BorderStroke(1.dp, colors.pureWhite.copy(alpha = 0.22f))
                        },
                        modifier = Modifier.testTag("month_pill_$monthNum")
                    ) {
                        Text(
                            text = odiaMonth,
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) colors.inkPrimary else colors.pureWhite,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReferenceStyleMonthGrid(
    year: Int,
    month: Int,
    selectedDate: CalendarDate,
    entriesByKey: Map<String, OdiaDayEntry>,
    reminderDateKeys: Set<String>,
    onDateTapped: (CalendarDate) -> Unit
) {
    val colors = LocalOdiaColors.current
    val today = remember { CalendarDate.today() }
    val firstDayOffset = CalendarDate.firstWeekdayOffsetSundayStart(year, month)
    val daysInMonth = CalendarDate.daysInMonth(year, month)
    val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
    val weeks = totalCells / 7

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_month_grid_card"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Bold Theme-Colored Weekday Row (Sunday in holiday red)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OdiaFormatting.weekdayHeadersOdia.forEachIndexed { idx, odiaDay ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = odiaDay,
                        style = MaterialTheme.typography.titleSmall,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (idx == 0) colors.holidayRed else colors.primary
                    )
                }
            }
        }

        // Crisp Square-Style Date Tiles
        for (week in 0 until weeks) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (col in 0 until 7) {
                    val cellIndex = week * 7 + col
                    val dayNum = cellIndex - firstDayOffset + 1
                    if (dayNum in 1..daysInMonth) {
                        val cellDate = CalendarDate(year, month, dayNum)
                        val entry = entriesByKey[cellDate.isoKey]
                        val isToday = cellDate == today
                        val isSelected = cellDate == selectedDate
                        val isSunday = col == 0
                        val hasReminder = reminderDateKeys.contains(cellDate.isoKey)

                        CalendarSquareDayTile(
                            date = cellDate,
                            entry = entry,
                            isSunday = isSunday,
                            isToday = isToday,
                            isSelected = isSelected,
                            hasReminder = hasReminder,
                            onClick = { onDateTapped(cellDate) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarSquareDayTile(
    date: CalendarDate,
    entry: OdiaDayEntry?,
    isSunday: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    hasReminder: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalOdiaColors.current
    val isFullMaroonHoliday = entry?.isFullMaroonHoliday == true
    val isSankranti = entry?.isSankranti == true
    val isPurnima = entry?.isPurnima == true
    val isAmavasya = entry?.isAmavasya == true
    val isEkadashi = entry?.isEkadashi == true
    val hasFestival = entry?.hasFestival == true

    // Explicit Green sheet column takes green fill; Red holiday mark from sheet takes red fill;
    // Regular festivals stay crisp white with a clean orange underline bar (no solid yellow fill).
    val useGreenFill = (entry?.isGreenMark == true) || (isSankranti && !isFullMaroonHoliday)
    val useRedFill = isFullMaroonHoliday && (entry?.isGreenMark != true)
    val isDarkSolidTile = useRedFill || useGreenFill

    val targetBg = when {
        useRedFill -> colors.holidayRed
        useGreenFill -> colors.sankrantiGreen
        isPurnima -> colors.purnimaTint
        isEkadashi -> colors.ekadashiTint
        else -> colors.surface
    }
    val animatedBg by animateColorAsState(targetValue = targetBg, label = "square_tile_bg")

    val numeralColor = when {
        useRedFill -> colors.pureWhite
        useGreenFill -> colors.sankrantiGoldText
        isSunday -> colors.holidayRed
        else -> colors.inkPrimary
    }

    val scale by animateFloatAsState(
        targetValue = if (isSelected && !isToday) 1.03f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "square_tile_scale"
    )

    val squareShape = RoundedCornerShape(10.dp)
    val showFestivalUnderline = hasFestival && !isDarkSolidTile && !isPurnima && !isAmavasya && !isEkadashi

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .scale(scale)
            .shadow(
                elevation = if (isDarkSolidTile) 2.dp else 0.8.dp,
                shape = squareShape,
                ambientColor = Color.Black.copy(alpha = 0.06f),
                spotColor = Color.Black.copy(alpha = 0.08f)
            )
            .clip(squareShape)
            .background(animatedBg)
            .then(
                when {
                    isToday -> Modifier.border(BorderStroke(2.dp, colors.todayOutline), squareShape)
                    isSelected -> Modifier.border(BorderStroke(1.8.dp, colors.primary), squareShape)
                    !isDarkSolidTile && !isPurnima && !isEkadashi ->
                        Modifier.border(BorderStroke(0.6.dp, colors.outline.copy(alpha = 0.55f)), squareShape)
                    else -> Modifier
                }
            )
            .clickable(onClick = onClick)
            .testTag("calendar_day_${date.isoKey}"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = OdiaFormatting.toOdiaDigits(date.day),
            style = MaterialTheme.typography.titleLarge,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = numeralColor
        )

        // Top-right lunar marker: Purnima (golden moon), Amavasya (dark dot), Ekadashi (teal crescent)
        when {
            isPurnima -> {
                PurnimaMoonIcon(
                    fillColor = colors.purnimaMoonFill,
                    borderColor = if (isDarkSolidTile) colors.pureWhite else colors.purnimaMoonBorder,
                    size = 9.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                )
            }
            isAmavasya -> {
                AmavasyaDotIcon(
                    dotColor = colors.amavasyaInk,
                    ringColor = if (isDarkSolidTile) colors.pureWhite else null,
                    size = 8.5.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                )
            }
            isEkadashi -> {
                EkadashiCrescentIcon(
                    color = if (isDarkSolidTile) colors.pureWhite else colors.ekadashiCrescent,
                    size = 10.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                )
            }
        }

        // Clean orange underline bar below date numeral for regular festivals (no yellow tile fill)
        if (showFestivalUnderline) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .width(16.dp)
                    .height(2.6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.festivalBarOrange)
            )
        }

        // Subtle reminder dot in top-left corner so it never overlaps top-right lunar icons
        if (hasReminder) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 4.dp, start = 4.dp)
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(if (isDarkSolidTile) colors.accentHighlight else colors.secondary)
            )
        }
    }
}

@Composable
private fun PurnimaMoonIcon(
    fillColor: Color,
    borderColor: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fillColor)
            .border(1.3.dp, borderColor, CircleShape)
    )
}

@Composable
private fun AmavasyaDotIcon(
    dotColor: Color,
    ringColor: Color?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(dotColor)
            .then(
                if (ringColor != null) Modifier.border(1.dp, ringColor, CircleShape) else Modifier
            )
    )
}

@Composable
private fun EkadashiCrescentIcon(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = this.size.minDimension * 0.16f
        val r = (this.size.minDimension - strokeWidth) / 2f
        val cx = this.size.width * 0.62f
        val cy = this.size.height * 0.5f
        val path = Path().apply {
            moveTo(cx + r * 0.25f, cy - r * 0.88f)
            cubicTo(
                cx - r * 0.68f, cy - r * 0.55f,
                cx - r * 0.68f, cy + r * 0.55f,
                cx + r * 0.25f, cy + r * 0.88f
            )
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun CalendarColorLegend() {
    val colors = LocalOdiaColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(0.9.dp, colors.outline.copy(alpha = 0.8f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_color_legend")
    ) {
        SingleLineFittingLegendRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            minGap = 6.dp
        ) {
            LegendItem(
                label = stringResource(R.string.legend_holiday),
                indicator = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.holidayRed)
                    )
                }
            )
            LegendItem(
                label = stringResource(R.string.legend_festival),
                indicator = {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.festivalBarOrange)
                    )
                }
            )
            LegendItem(
                label = stringResource(R.string.legend_sankranti),
                indicator = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.sankrantiGreen)
                    )
                }
            )
            LegendItem(
                label = stringResource(R.string.legend_amavasya),
                indicator = {
                    AmavasyaDotIcon(
                        dotColor = colors.amavasyaInk,
                        ringColor = null,
                        size = 8.5.dp
                    )
                }
            )
            LegendItem(
                label = stringResource(R.string.legend_purnima),
                indicator = {
                    PurnimaMoonIcon(
                        fillColor = colors.purnimaMoonFill,
                        borderColor = colors.purnimaMoonBorder,
                        size = 9.5.dp
                    )
                }
            )
        }
    }
}

/**
 * Places as many legend items as fit cleanly on ONE single horizontal line with even spacing.
 * Never wraps onto a second line or clips text on narrow screens or large font scales.
 */
@Composable
private fun SingleLineFittingLegendRow(
    minGap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val minGapPx = minGap.roundToPx()
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }

        val fitting = mutableListOf<androidx.compose.ui.layout.Placeable>()
        var usedWidth = 0
        for (placeable in placeables) {
            val needed = if (fitting.isEmpty()) placeable.width else usedWidth + minGapPx + placeable.width
            if (needed <= constraints.maxWidth || fitting.isEmpty()) {
                fitting.add(placeable)
                usedWidth = needed
            } else {
                break
            }
        }

        val height = fitting.maxOfOrNull { it.height } ?: 0
        val totalItemWidth = fitting.sumOf { it.width }
        val extraSpace = (constraints.maxWidth - totalItemWidth).coerceAtLeast(0)
        val gap = if (fitting.size > 1) extraSpace / (fitting.size - 1) else 0

        layout(constraints.maxWidth, height) {
            var x = 0
            for (placeable in fitting) {
                val y = (height - placeable.height) / 2
                placeable.placeRelative(x, y)
                x += placeable.width + gap
            }
        }
    }
}

@Composable
private fun LegendItem(
    label: String,
    indicator: @Composable () -> Unit
) {
    val colors = LocalOdiaColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        indicator()
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.inkPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Upcoming Festival Card ("ଆଗାମୀ ପର୍ବ"):
 * - Full-width festival title on line 1 (never squeezed or wrapped by the reminder button)
 * - Compact small reminder bell logo button aligned on the right of line 2
 * - Holidays use white card background with red square badge, red title text, and red "ଛୁଟି" tag
 */
@Composable
private fun UpcomingFestivalCard(
    entry: OdiaDayEntry,
    hasReminder: Boolean,
    onClick: () -> Unit,
    onReminderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalOdiaColors.current
    val isHolidayItem = entry.isFullMaroonHoliday || entry.isHoliday

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        shadowElevation = 1.5.dp,
        border = BorderStroke(
            width = if (isHolidayItem) 1.2.dp else 1.dp,
            color = if (isHolidayItem) colors.holidayRed.copy(alpha = 0.45f) else colors.outline.copy(alpha = 0.75f)
        ),
        modifier = modifier.testTag("month_festival_card_${entry.date.isoKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Square Date Badge: Red for Holidays, Secondary for regular festivals
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isHolidayItem) colors.holidayRed else colors.secondary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = OdiaFormatting.toOdiaDigits(entry.date.day),
                    style = MaterialTheme.typography.headlineSmall,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.pureWhite,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = entry.festival,
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 15.5.sp,
                    lineHeight = 21.sp,
                    color = if (isHolidayItem) colors.holidayRed else colors.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${OdiaFormatting.fullWeekdayOdia(entry.date.dayOfWeek)} • ${entry.tithi}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 13.5.sp,
                            color = if (isHolidayItem) colors.holidayRed.copy(alpha = 0.85f) else colors.inkSecondary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isHolidayItem) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colors.holidayRed
                            ) {
                                Text(
                                    text = "ଛୁଟି",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 11.sp,
                                    color = colors.pureWhite,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onReminderClick,
                        shape = RoundedCornerShape(8.dp),
                        color = if (hasReminder) colors.accentContainer else colors.secondarySoft,
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("festival_reminder_btn_${entry.date.isoKey}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (hasReminder) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.NotificationsNone
                                },
                                contentDescription = stringResource(R.string.cd_add_reminder),
                                tint = if (hasReminder) colors.primary else colors.secondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

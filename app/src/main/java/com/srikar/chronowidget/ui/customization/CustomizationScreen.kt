package com.srikar.chronowidget.ui.customization

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srikar.chronowidget.data.models.ColorOption
import com.srikar.chronowidget.data.models.ColorPalettes
import com.srikar.chronowidget.data.models.UserPreset
import com.srikar.chronowidget.data.models.WidgetPreferences
import com.srikar.chronowidget.data.preferences.PreferencesManager
import com.srikar.chronowidget.location.LocationHelper
import com.srikar.chronowidget.ui.preview.WidgetLivePreview
import com.srikar.chronowidget.weather.WeatherData
import com.srikar.chronowidget.weather.WeatherWorker
import com.srikar.chronowidget.widget.WidgetExtrasHelper
import com.srikar.chronowidget.widget.WidgetUpdater
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class ElementTarget(val displayName: String) {
    TIME_DIGITS("Time"),
    AM_PM("AM/PM"),
    WEEKDAY("Weekday"),
    DATE_DAY("Day"),
    MONTH_YEAR("Month/Yr"),
    WEATHER_ICON("Icon"),
    TEMPERATURE("Temp"),
    CONDITION("Condition"),
    CITY("City")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizationScreen(
    initialPrefs: WidgetPreferences,
    weather: WeatherData,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val preferencesManager = remember { PreferencesManager(context) }

    var draftPrefs by remember { mutableStateOf(initialPrefs) }
    var selectedTab by remember { mutableStateOf(0) }
    val tabTitles = listOf("Display", "Style", "Text & Size", "Behavior")

    var userPresets by remember {
        mutableStateOf(ColorPalettes.deserializePresets(draftPrefs.customPresetsJson))
    }

    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var editingPresetId by remember { mutableStateOf<String?>(null) }

    fun addRecentColor(newHex: String) {
        val sanitized = ColorPalettes.sanitizeHex(newHex)
        val currentList = draftPrefs.recentColorsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
        currentList.remove(sanitized)
        currentList.add(0, sanitized)
        draftPrefs = draftPrefs.copy(recentColorsCsv = currentList.take(8).joinToString(","))
    }

    fun applyPreset(preset: UserPreset) {
        draftPrefs = draftPrefs.copy(
            presetName = preset.name,
            timeDigitsColorHex = preset.timeColor,
            amPmTextColorHex = preset.amPmColor,
            weekdayTextColorHex = preset.weekdayColor,
            dateTextColorHex = preset.dateColor,
            monthYearTextColorHex = preset.monthYearColor,
            tempTextColorHex = preset.tempColor,
            conditionTextColorHex = preset.conditionColor,
            cityTextColorHex = preset.cityColor,
            timeFontSizeSp = preset.timeSize,
            amPmFontSizeSp = preset.amPmSize,
            dateFontSizeSp = preset.dateSize,
            tempFontSizeSp = preset.tempSize,
            conditionFontSizeSp = preset.conditionSize,
            cityFontSizeSp = preset.citySize,
            fontWeightName = preset.fontWeight,
            isItalic = preset.isItalic,
            backgroundOpacity = preset.bgOpacity
        )
        Toast.makeText(context, "Applied '${preset.name}'", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Customize Widget",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            draftPrefs = WidgetPreferences()
                            Toast.makeText(context, "Reset to defaults", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Defaults",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0E1117))
            )
        },
        bottomBar = {
            Surface(
                color = Color(0xFF11141C),
                border = BorderStroke(1.dp, Color(0xFF1F2937))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val updatedPrefs = draftPrefs.copy(
                                    customPresetsJson = ColorPalettes.serializePresets(userPresets)
                                )
                                preferencesManager.updatePreferences(updatedPrefs)
                                WeatherWorker.schedulePeriodicWork(context, updatedPrefs.weatherRefreshIntervalMinutes)
                                WidgetUpdater.updateAllWidgets(context)
                                Toast.makeText(context, "Saved & applied to widget!", Toast.LENGTH_SHORT).show()
                                onBack()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save & Apply to Widget", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        containerColor = Color(0xFF0E1117)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Compact Sticky Live Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E1117))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                WidgetLivePreview(
                    prefs = draftPrefs,
                    weather = weather,
                    enableInteractions = false,
                    showWallpaperPicker = true,
                    compact = true
                )
            }

            // 4 Clean Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF11141C),
                contentColor = Color(0xFF38BDF8),
                divider = {}
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedTab == index) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> DisplayTabContent(prefs = draftPrefs, onUpdate = { draftPrefs = it })
                    1 -> StyleTabContent(
                        prefs = draftPrefs,
                        userPresets = userPresets,
                        onUpdate = { draftPrefs = it },
                        onColorSelected = { addRecentColor(it) },
                        onApplyPreset = { applyPreset(it) },
                        onSaveNewPreset = {
                            presetNameInput = "My Theme"
                            editingPresetId = null
                            showSavePresetDialog = true
                        },
                        onRenamePreset = { preset ->
                            presetNameInput = preset.name
                            editingPresetId = preset.id
                            showSavePresetDialog = true
                        },
                        onDeletePreset = { id ->
                            userPresets = userPresets.filter { it.id != id }
                            draftPrefs = draftPrefs.copy(customPresetsJson = ColorPalettes.serializePresets(userPresets))
                            Toast.makeText(context, "Theme deleted", Toast.LENGTH_SHORT).show()
                        }
                    )
                    2 -> TextAndSizeTabContent(prefs = draftPrefs, onUpdate = { draftPrefs = it })
                    3 -> BehaviorTabContent(prefs = draftPrefs, onUpdate = { draftPrefs = it })
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = {
                Text(
                    text = if (editingPresetId == null) "Save Custom Theme" else "Rename Theme",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("Theme Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = presetNameInput.trim().ifEmpty { "My Theme" }
                        if (editingPresetId == null) {
                            val newPreset = UserPreset(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                timeColor = draftPrefs.timeDigitsColorHex,
                                amPmColor = draftPrefs.amPmTextColorHex,
                                weekdayColor = draftPrefs.weekdayTextColorHex,
                                dateColor = draftPrefs.dateTextColorHex,
                                monthYearColor = draftPrefs.monthYearTextColorHex,
                                tempColor = draftPrefs.tempTextColorHex,
                                conditionColor = draftPrefs.conditionTextColorHex,
                                cityColor = draftPrefs.cityTextColorHex,
                                timeSize = draftPrefs.timeFontSizeSp,
                                amPmSize = draftPrefs.amPmFontSizeSp,
                                dateSize = draftPrefs.dateFontSizeSp,
                                tempSize = draftPrefs.tempFontSizeSp,
                                conditionSize = draftPrefs.conditionFontSizeSp,
                                citySize = draftPrefs.cityFontSizeSp,
                                fontWeight = draftPrefs.fontWeightName,
                                isItalic = draftPrefs.isItalic,
                                bgOpacity = draftPrefs.backgroundOpacity,
                                isBuiltIn = false
                            )
                            userPresets = userPresets + newPreset
                        } else {
                            userPresets = userPresets.map { if (it.id == editingPresetId) it.copy(name = name) else it }
                        }
                        draftPrefs = draftPrefs.copy(
                            presetName = name,
                            customPresetsJson = ColorPalettes.serializePresets(userPresets)
                        )
                        showSavePresetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            },
            containerColor = Color(0xFF161B22)
        )
    }
}

// =======================================================================
// TAB 1: DISPLAY (What shows on the widget + Layout + Formats)
// =======================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplayTabContent(
    prefs: WidgetPreferences,
    onUpdate: (WidgetPreferences) -> Unit
) {
    var showAdvancedFormats by remember { mutableStateOf(false) }

    // 1. Layout & Alignment Card
    SectionCard(title = "Layout & Alignment") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TogglePill("Stacked", prefs.widgetLayoutStyle.equals("STACKED", true)) {
                onUpdate(prefs.copy(widgetLayoutStyle = "STACKED"))
            }
            TogglePill("Split (2-Column)", prefs.widgetLayoutStyle.equals("SPLIT", true)) {
                onUpdate(prefs.copy(widgetLayoutStyle = "SPLIT"))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text("Alignment", color = Color(0xFF94A3B8), fontSize = 11.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf("LEFT" to "Left", "CENTER" to "Centre", "RIGHT" to "Right").forEach { (k, label) ->
                TogglePill(label, prefs.horizontalAlignment.equals(k, true)) {
                    onUpdate(prefs.copy(horizontalAlignment = k))
                }
            }
            listOf("TOP" to "Top", "CENTER" to "Mid", "BOTTOM" to "Bottom").forEach { (k, label) ->
                TogglePill(label, prefs.verticalAlignment.equals(k, true)) {
                    onUpdate(prefs.copy(verticalAlignment = k))
                }
            }
        }
    }

    // 2. Clock & Date Card
    SectionCard(title = "Clock & Date") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TogglePill("Time", prefs.showTime) { onUpdate(prefs.copy(showTime = !prefs.showTime)) }
            TogglePill("24-Hour", prefs.is24Hour) { onUpdate(prefs.copy(is24Hour = !prefs.is24Hour)) }
            TogglePill("AM/PM", prefs.showAmPm) { onUpdate(prefs.copy(showAmPm = !prefs.showAmPm)) }
            TogglePill("Seconds", prefs.showSeconds) { onUpdate(prefs.copy(showSeconds = !prefs.showSeconds)) }
            TogglePill("Weekday", prefs.showWeekday) { onUpdate(prefs.copy(showWeekday = !prefs.showWeekday)) }
            TogglePill("Day", prefs.showDate) { onUpdate(prefs.copy(showDate = !prefs.showDate)) }
            TogglePill("Month", prefs.showMonth) { onUpdate(prefs.copy(showMonth = !prefs.showMonth)) }
            TogglePill("Year", prefs.showYear) { onUpdate(prefs.copy(showYear = !prefs.showYear)) }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showAdvancedFormats = !showAdvancedFormats }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Date & Time Formats", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Icon(
                imageVector = if (showAdvancedFormats) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(18.dp)
            )
        }

        if (showAdvancedFormats) {
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "EEEE, dd MMMM yyyy" to "Sunday, 01 Nov 2026",
                    "EEE, dd MMM yyyy" to "Sun, 01 Nov 2026",
                    "dd/MM/yyyy" to "01/11/2026",
                    "EEEE | MMMM dd" to "Sunday | Nov 01"
                ).forEach { (preset, sample) ->
                    TogglePill(
                        label = sample,
                        selected = prefs.dateFormatPreset == preset && prefs.customDateFormat.isEmpty()
                    ) {
                        onUpdate(prefs.copy(dateFormatPreset = preset, customDateFormat = ""))
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = prefs.customDateFormat,
                onValueChange = { onUpdate(prefs.copy(customDateFormat = it)) },
                label = { Text("Custom Date Pattern (optional)") },
                placeholder = { Text("e.g. dd MMM yyyy") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = prefs.timeFormatOverride,
                onValueChange = { onUpdate(prefs.copy(timeFormatOverride = it)) },
                label = { Text("Custom Time Pattern (optional)") },
                placeholder = { Text("e.g. hh:mm a") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
        }
    }

    // 3. Weather & Extras Card
    SectionCard(
        title = "Weather",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TogglePill("°C", prefs.isCelsius) { onUpdate(prefs.copy(isCelsius = true)) }
                TogglePill("°F", !prefs.isCelsius) { onUpdate(prefs.copy(isCelsius = false)) }
            }
        }
    ) {
        CompactSwitch("Show Weather on Widget", prefs.showWeather) {
            onUpdate(prefs.copy(showWeather = it))
        }
        if (prefs.showWeather) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TogglePill("Icon", prefs.showIcon) { onUpdate(prefs.copy(showIcon = !prefs.showIcon)) }
                TogglePill("Temperature", prefs.showTemperature) { onUpdate(prefs.copy(showTemperature = !prefs.showTemperature)) }
                TogglePill("Condition", prefs.showCondition) { onUpdate(prefs.copy(showCondition = !prefs.showCondition)) }
                TogglePill("City", prefs.showLocation) { onUpdate(prefs.copy(showLocation = !prefs.showLocation)) }
                TogglePill("Humidity", prefs.showHumidity) { onUpdate(prefs.copy(showHumidity = !prefs.showHumidity)) }
                TogglePill("High / Low", prefs.showHighLow) { onUpdate(prefs.copy(showHighLow = !prefs.showHighLow)) }
                TogglePill("Rain %", prefs.showRainChance) { onUpdate(prefs.copy(showRainChance = !prefs.showRainChance)) }
                TogglePill("Feels Like", prefs.showFeelsLike) { onUpdate(prefs.copy(showFeelsLike = !prefs.showFeelsLike)) }
                TogglePill("Wind", prefs.showWindSpeed) { onUpdate(prefs.copy(showWindSpeed = !prefs.showWindSpeed)) }
                TogglePill("AQI", prefs.showAqi) { onUpdate(prefs.copy(showAqi = !prefs.showAqi)) }
                TogglePill("Day/Night Icons", prefs.useDayNightIcons) { onUpdate(prefs.copy(useDayNightIcons = !prefs.useDayNightIcons)) }
            }
        }
    }

    // 4. Glanceable Utilities & World Clock Card
    SectionCard(title = "Extras & World Clock") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TogglePill("⏰ Next Alarm", prefs.showNextAlarm) { onUpdate(prefs.copy(showNextAlarm = !prefs.showNextAlarm)) }
            TogglePill("🔋 Battery %", prefs.showBattery) { onUpdate(prefs.copy(showBattery = !prefs.showBattery)) }
            TogglePill("🌐 2nd Timezone", prefs.showSecondTimezone) { onUpdate(prefs.copy(showSecondTimezone = !prefs.showSecondTimezone)) }
        }

        if (prefs.showSecondTimezone) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Timezone: ${prefs.secondTimezoneLabel} (${prefs.secondTimezoneId})", color = Color(0xFF38BDF8), fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(WidgetExtrasHelper.COMMON_TIMEZONES) { tz ->
                    TogglePill("${tz.shortLabel} · ${tz.displayName}", prefs.secondTimezoneId == tz.zoneId) {
                        onUpdate(prefs.copy(secondTimezoneId = tz.zoneId, secondTimezoneLabel = tz.shortLabel))
                    }
                }
            }
        }
    }
}

// =======================================================================
// TAB 2: STYLE (Themes, Card Background & Element Colours)
// =======================================================================
@Composable
private fun StyleTabContent(
    prefs: WidgetPreferences,
    userPresets: List<UserPreset>,
    onUpdate: (WidgetPreferences) -> Unit,
    onColorSelected: (String) -> Unit,
    onApplyPreset: (UserPreset) -> Unit,
    onSaveNewPreset: () -> Unit,
    onRenamePreset: (UserPreset) -> Unit,
    onDeletePreset: (String) -> Unit
) {
    var selectedElement by remember { mutableStateOf(ElementTarget.TIME_DIGITS) }
    var selectedPaletteIndex by remember { mutableStateOf(0) }

    val currentHex = when (selectedElement) {
        ElementTarget.TIME_DIGITS -> prefs.timeDigitsColorHex
        ElementTarget.AM_PM -> prefs.amPmTextColorHex
        ElementTarget.WEEKDAY -> prefs.weekdayTextColorHex
        ElementTarget.DATE_DAY -> prefs.dateTextColorHex
        ElementTarget.MONTH_YEAR -> prefs.monthYearTextColorHex
        ElementTarget.WEATHER_ICON -> prefs.weatherIconColorHex.ifEmpty { "#FFFFFF" }
        ElementTarget.TEMPERATURE -> prefs.tempTextColorHex
        ElementTarget.CONDITION -> prefs.conditionTextColorHex
        ElementTarget.CITY -> prefs.cityTextColorHex
    }

    fun applyColor(newHex: String) {
        val sanitized = ColorPalettes.sanitizeHex(newHex)
        onColorSelected(sanitized)
        onUpdate(
            when (selectedElement) {
                ElementTarget.TIME_DIGITS -> prefs.copy(timeDigitsColorHex = sanitized)
                ElementTarget.AM_PM -> prefs.copy(amPmTextColorHex = sanitized)
                ElementTarget.WEEKDAY -> prefs.copy(weekdayTextColorHex = sanitized)
                ElementTarget.DATE_DAY -> prefs.copy(dateTextColorHex = sanitized)
                ElementTarget.MONTH_YEAR -> prefs.copy(monthYearTextColorHex = sanitized)
                ElementTarget.WEATHER_ICON -> prefs.copy(weatherIconColorHex = sanitized)
                ElementTarget.TEMPERATURE -> prefs.copy(tempTextColorHex = sanitized)
                ElementTarget.CONDITION -> prefs.copy(conditionTextColorHex = sanitized)
                ElementTarget.CITY -> prefs.copy(cityTextColorHex = sanitized)
            }
        )
    }

    // 1. Themes Carousel
    SectionCard(
        title = "Themes",
        trailing = {
            TextButton(onClick = onSaveNewPreset, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color(0xFF38BDF8))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Save", color = Color(0xFF38BDF8), fontSize = 12.sp)
            }
        }
    ) {
        val allThemes = userPresets + ColorPalettes.BUILT_IN_THEMES
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(allThemes) { theme ->
                val isCurrent = prefs.presetName == theme.name
                Surface(
                    color = if (isCurrent) Color(0xFF1E293B) else Color(0xFF0F172A),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isCurrent) Color(0xFF0284C7) else Color(0xFF1F2937)),
                    modifier = Modifier.clickable { onApplyPreset(theme) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(ColorPalettes.parseColorSafe(theme.timeColor)))
                                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        )
                        Text(theme.name, color = Color.White, fontSize = 12.sp, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal)
                        if (!theme.isBuiltIn) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Rename",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onRenamePreset(theme) }
                            )
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = Color(0xFFF87171),
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onDeletePreset(theme.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    // 2. Card Background
    SectionCard(title = "Card Background") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TogglePill("Transparent", prefs.backgroundOpacity <= 0.01f) {
                onUpdate(prefs.copy(backgroundOpacity = 0.0f, cornerRadiusDp = 0))
            }
            TogglePill("Glass (40%)", prefs.backgroundOpacity in 0.35f..0.45f) {
                onUpdate(prefs.copy(backgroundColorHex = "#0F172A", backgroundOpacity = 0.40f, cornerRadiusDp = 24))
            }
            TogglePill("Dark Card", prefs.backgroundOpacity >= 0.85f) {
                onUpdate(prefs.copy(backgroundColorHex = "#11141C", backgroundOpacity = 0.95f, cornerRadiusDp = 24))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        CompactSlider("Background Opacity", "${(prefs.backgroundOpacity * 100).toInt()}%", prefs.backgroundOpacity, 0f..1f) {
            onUpdate(prefs.copy(backgroundOpacity = it))
        }
        if (prefs.backgroundOpacity > 0.01f) {
            CompactSlider("Corner Radius", "${prefs.cornerRadiusDp}dp", prefs.cornerRadiusDp.toFloat(), 0f..36f) {
                onUpdate(prefs.copy(cornerRadiusDp = it.toInt()))
            }
        }
        CompactSwitch("Auto-Contrast on Light Theme", prefs.autoContrastMode) {
            onUpdate(prefs.copy(autoContrastMode = it))
        }
    }

    // 3. Element Colours
    SectionCard(
        title = "Element Colours",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Apply All",
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable {
                        val s = ColorPalettes.sanitizeHex(currentHex)
                        onColorSelected(s)
                        onUpdate(
                            prefs.copy(
                                timeDigitsColorHex = s, amPmTextColorHex = s,
                                weekdayTextColorHex = s, dateTextColorHex = s,
                                monthYearTextColorHex = s, weatherIconColorHex = s,
                                tempTextColorHex = s, conditionTextColorHex = s,
                                cityTextColorHex = s
                            )
                        )
                    }
                )
                Text(
                    text = "Reset",
                    color = Color(0xFFF87171),
                    fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        onUpdate(
                            prefs.copy(
                                timeDigitsColorHex = "#FFFFFF", amPmTextColorHex = "#E2E8F0",
                                weekdayTextColorHex = "#FFFFFF", dateTextColorHex = "#FFFFFF",
                                monthYearTextColorHex = "#E2E8F0", weatherIconColorHex = "",
                                tempTextColorHex = "#FFFFFF", conditionTextColorHex = "#E2E8F0",
                                cityTextColorHex = "#E2E8F0"
                            )
                        )
                    }
                )
            }
        }
    ) {
        // Target Element Selector
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ElementTarget.values()) { target ->
                val hex = when (target) {
                    ElementTarget.TIME_DIGITS -> prefs.timeDigitsColorHex
                    ElementTarget.AM_PM -> prefs.amPmTextColorHex
                    ElementTarget.WEEKDAY -> prefs.weekdayTextColorHex
                    ElementTarget.DATE_DAY -> prefs.dateTextColorHex
                    ElementTarget.MONTH_YEAR -> prefs.monthYearTextColorHex
                    ElementTarget.WEATHER_ICON -> prefs.weatherIconColorHex.ifEmpty { "#FFFFFF" }
                    ElementTarget.TEMPERATURE -> prefs.tempTextColorHex
                    ElementTarget.CONDITION -> prefs.conditionTextColorHex
                    ElementTarget.CITY -> prefs.cityTextColorHex
                }
                FilterChip(
                    selected = selectedElement == target,
                    onClick = { selectedElement = target },
                    label = { Text(target.displayName, fontSize = 11.sp) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(ColorPalettes.parseColorSafe(hex)))
                                .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF0284C7),
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Palette category tabs + active 6 swatches
        val palettes = ColorPalettes.ALL_PALETTES
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            palettes.forEachIndexed { idx, palette ->
                TogglePill(palette.category, selectedPaletteIndex == idx) { selectedPaletteIndex = idx }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        PaletteSwatchesRow(
            colors = palettes[selectedPaletteIndex].colors,
            selectedHex = currentHex,
            onSelect = { applyColor(it) }
        )

        // Recent Colors
        val recentList = prefs.recentColorsCsv.split(",").map { it.trim() }.filter { ColorPalettes.isValidHex(it) }
        if (recentList.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Recent", color = Color(0xFF94A3B8), fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recentList.take(8).forEach { hex ->
                    val isCurrent = currentHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(ColorPalettes.parseColorSafe(hex)))
                            .border(if (isCurrent) 2.dp else 1.dp, if (isCurrent) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.3f), CircleShape)
                            .clickable { applyColor(hex) }
                    )
                }
            }
        }

        // Compact HEX input
        Spacer(modifier = Modifier.height(8.dp))
        var hexInput by remember(currentHex) { mutableStateOf(currentHex) }
        var hexError by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = hexInput,
                onValueChange = { input ->
                    hexInput = input
                    if (ColorPalettes.isValidHex(input)) {
                        hexError = false
                        applyColor(input)
                    } else {
                        hexError = true
                    }
                },
                label = { Text("Custom HEX") },
                isError = hexError,
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(ColorPalettes.parseColorSafe(hexInput)))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            )
        }
    }
}

// =======================================================================
// TAB 3: TEXT & SIZE (Typography, Shadow, Font Sizes & Spacing)
// =======================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextAndSizeTabContent(
    prefs: WidgetPreferences,
    onUpdate: (WidgetPreferences) -> Unit
) {
    // 1. Typography & Shadow
    SectionCard(title = "Typography & Shadow") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("LIGHT", "REGULAR", "MEDIUM", "SEMIBOLD", "BOLD").forEach { weight ->
                TogglePill(weight.capitalize(), prefs.fontWeightName.equals(weight, true)) {
                    onUpdate(prefs.copy(fontWeightName = weight))
                }
            }
            TogglePill("Italic", prefs.isItalic) { onUpdate(prefs.copy(isItalic = !prefs.isItalic)) }
        }

        Spacer(modifier = Modifier.height(6.dp))
        CompactSlider(
            label = "Letter Spacing",
            valueLabel = "${String.format(Locale.US, "%.1f", prefs.letterSpacingSp)}sp",
            value = prefs.letterSpacingSp,
            range = 0.0f..4.0f
        ) { onUpdate(prefs.copy(letterSpacingSp = it)) }

        CompactSwitch("Text Shadow", prefs.enableShadow) { onUpdate(prefs.copy(enableShadow = it)) }
        if (prefs.enableShadow) {
            CompactSlider("Shadow Opacity", "${(prefs.shadowOpacity * 100).toInt()}%", prefs.shadowOpacity, 0f..1f) {
                onUpdate(prefs.copy(shadowOpacity = it))
            }
            CompactSlider("Shadow Blur", "${prefs.shadowRadiusDp.toInt()}dp", prefs.shadowRadiusDp, 0f..12f) {
                onUpdate(prefs.copy(shadowRadiusDp = it))
            }
        }
    }

    // 2. Font & Icon Sizes
    SectionCard(title = "Font & Icon Sizes") {
        CompactSlider("Time Size", "${prefs.timeFontSizeSp}sp", prefs.timeFontSizeSp.toFloat(), 24f..64f) {
            onUpdate(prefs.copy(timeFontSizeSp = it.toInt()))
        }
        CompactSlider("AM/PM Size", "${prefs.amPmFontSizeSp}sp", prefs.amPmFontSizeSp.toFloat(), 10f..30f) {
            onUpdate(prefs.copy(amPmFontSizeSp = it.toInt()))
        }
        CompactSlider("Date Size", "${prefs.dateFontSizeSp}sp", prefs.dateFontSizeSp.toFloat(), 10f..28f) {
            onUpdate(prefs.copy(dateFontSizeSp = it.toInt()))
        }
        CompactSlider("Temperature Size", "${prefs.tempFontSizeSp}sp", prefs.tempFontSizeSp.toFloat(), 10f..28f) {
            onUpdate(prefs.copy(tempFontSizeSp = it.toInt()))
        }
        CompactSlider("Condition Size", "${prefs.conditionFontSizeSp}sp", prefs.conditionFontSizeSp.toFloat(), 9f..24f) {
            onUpdate(prefs.copy(conditionFontSizeSp = it.toInt()))
        }
        CompactSlider("City Size", "${prefs.cityFontSizeSp}sp", prefs.cityFontSizeSp.toFloat(), 9f..22f) {
            onUpdate(prefs.copy(cityFontSizeSp = it.toInt()))
        }
        CompactSlider("Weather Icon", "${prefs.weatherIconSizeDp}dp", prefs.weatherIconSizeDp.toFloat(), 16f..36f) {
            onUpdate(prefs.copy(weatherIconSizeDp = it.toInt()))
        }
    }

    // 3. Spacing & Padding
    SectionCard(title = "Spacing & Padding") {
        CompactSlider("Time → Date Gap", "${prefs.timeToDateSpacingDp}dp", prefs.timeToDateSpacingDp.toFloat(), 4f..24f) {
            onUpdate(prefs.copy(timeToDateSpacingDp = it.toInt()))
        }
        CompactSlider("Date → Weather Gap", "${prefs.dateToWeatherSpacingDp}dp", prefs.dateToWeatherSpacingDp.toFloat(), 4f..24f) {
            onUpdate(prefs.copy(dateToWeatherSpacingDp = it.toInt()))
        }
        CompactSlider("Inner Padding", "${prefs.paddingDp}dp", prefs.paddingDp.toFloat(), 0f..24f) {
            onUpdate(prefs.copy(paddingDp = it.toInt()))
        }
    }
}

// =======================================================================
// TAB 4: BEHAVIOR (Refresh, Location & Tap Actions)
// =======================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BehaviorTabContent(
    prefs: WidgetPreferences,
    onUpdate: (WidgetPreferences) -> Unit
) {
    // 1. Refresh Frequency & Location
    SectionCard(title = "Weather Refresh & Location") {
        Text("Refresh Interval", color = Color(0xFF94A3B8), fontSize = 11.sp)
        Spacer(modifier = Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(30 to "30m", 60 to "60m", 120 to "2h", 240 to "4h", 0 to "Manual").forEach { (min, label) ->
                TogglePill(label, prefs.weatherRefreshIntervalMinutes == min) {
                    onUpdate(prefs.copy(weatherRefreshIntervalMinutes = min))
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        CompactSwitch("Auto Detect Location (Zero-Battery)", prefs.useGpsLocation) {
            onUpdate(prefs.copy(useGpsLocation = it))
        }

        if (!prefs.useGpsLocation) {
            Spacer(modifier = Modifier.height(4.dp))
            Text("Fallback City: ${prefs.manualCityName}", color = Color(0xFF38BDF8), fontSize = 12.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LocationHelper.POPULAR_CITIES.take(4).forEach { city ->
                    TogglePill(city.cityName, prefs.manualCityName.equals(city.cityName, true)) {
                        onUpdate(
                            prefs.copy(
                                manualCityName = city.cityName,
                                manualLatitude = city.latitude,
                                manualLongitude = city.longitude
                            )
                        )
                    }
                }
            }
        }
    }

    // 2. Tap Actions
    SectionCard(title = "Widget Tap Actions") {
        TapActionRow(
            title = "Time Tap",
            selected = prefs.timeTapAction,
            options = listOf("CLOCK" to "Clock App", "DASHBOARD" to "Dashboard", "NONE" to "None"),
            onSelect = { onUpdate(prefs.copy(timeTapAction = it)) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        TapActionRow(
            title = "Date Tap",
            selected = prefs.dateTapAction,
            options = listOf("CALENDAR" to "Calendar", "DASHBOARD" to "Dashboard", "NONE" to "None"),
            onSelect = { onUpdate(prefs.copy(dateTapAction = it)) }
        )
        Spacer(modifier = Modifier.height(8.dp))
        TapActionRow(
            title = "Weather Tap",
            selected = prefs.weatherTapAction,
            options = listOf(
                "XIAOMI_OR_SYSTEM" to "Weather App",
                "DETAILS" to "Details",
                "REFRESH" to "Refresh Now",
                "DASHBOARD" to "Dashboard",
                "NONE" to "None"
            ),
            onSelect = { onUpdate(prefs.copy(weatherTapAction = it)) }
        )
    }
}

// =======================================================================
// COMPACT REUSABLE UI BUILDING BLOCKS
// =======================================================================
@Composable
private fun SectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131823))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                trailing?.invoke()
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun TogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Color(0xFF0284C7),
            selectedLabelColor = Color.White,
            containerColor = Color(0xFF0F172A),
            labelColor = Color(0xFFCBD5E1)
        )
    )
}

@Composable
private fun CompactSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xFFE2E8F0), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CompactSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color(0xFFE2E8F0), fontSize = 12.sp)
            Text(valueLabel, color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF38BDF8),
                activeTrackColor = Color(0xFF0284C7)
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TapActionRow(
    title: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = Color(0xFF94A3B8), fontSize = 11.sp)
        Spacer(modifier = Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (key, label) ->
                TogglePill(label, selected == key) { onSelect(key) }
            }
        }
    }
}

@Composable
private fun PaletteSwatchesRow(
    colors: List<ColorOption>,
    selectedHex: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        colors.forEach { option ->
            val isSelected = selectedHex.equals(option.hex, ignoreCase = true)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(option.hex) }
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(ColorPalettes.parseColorSafe(option.hex)))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = if (isColorDark(option.hex)) Color.White else Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = option.name,
                    color = Color(0xFF94A3B8),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

private fun isColorDark(hex: String): Boolean {
    return try {
        val colorInt = ColorPalettes.parseColorSafe(hex)
        val r = android.graphics.Color.red(colorInt)
        val g = android.graphics.Color.green(colorInt)
        val b = android.graphics.Color.blue(colorInt)
        (0.299 * r + 0.587 * g + 0.114 * b) < 140
    } catch (_: Exception) {
        false
    }
}

private fun String.capitalize(): String =
    this.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

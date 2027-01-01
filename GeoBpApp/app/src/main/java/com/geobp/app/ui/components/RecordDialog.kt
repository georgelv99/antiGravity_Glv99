package com.geobp.app.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.geobp.app.data.BpRecord
import com.geobp.app.data.MedStatus
import com.geobp.app.data.WeatherInfo
import com.geobp.app.ui.theme.BpPalette
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PillDoseIcon(
    isHalf: Boolean,
    tint: Color,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = 1.7.dp.toPx()
        val inset = stroke / 2f
        val diameter = this.size.minDimension - stroke
        val topLeft = Offset(inset, inset)
        val arcSize = Size(diameter, diameter)

        if (isHalf) {
            drawArc(
                color = tint,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = topLeft,
                size = arcSize
            )
            drawOval(
                color = tint,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke)
            )
            drawLine(
                color = tint,
                start = Offset(this.size.width / 2f, inset),
                end = Offset(this.size.width / 2f, this.size.height - inset),
                strokeWidth = stroke * 0.85f
            )
        } else {
            drawOval(
                color = tint,
                topLeft = topLeft,
                size = arcSize
            )
            drawLine(
                color = Color.White.copy(alpha = 0.7f),
                start = Offset(this.size.width * 0.26f, this.size.height / 2f),
                end = Offset(this.size.width * 0.74f, this.size.height / 2f),
                strokeWidth = stroke * 0.75f
            )
        }
    }
}

@Composable
fun RecordEditorDialog(
    editingRecord: BpRecord?,
    weather: WeatherInfo?,
    isLoadingWeather: Boolean,
    theme: BpPalette,
    onRefreshWeather: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        editingId: String?,
        date: String,
        time: String,
        sys: Int,
        dia: Int,
        hr: Int,
        medStatus: MedStatus,
        temperature: Double?,
        locationName: String,
        note: String
    ) -> Unit
) {
    val context = LocalContext.current
    val isEdit = editingRecord != null

    val nowDate = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) }
    val nowTime = remember { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) }

    var date by remember { mutableStateOf(editingRecord?.date ?: nowDate) }
    var time by remember { mutableStateOf(editingRecord?.time ?: nowTime) }
    var sysText by remember { mutableStateOf(editingRecord?.sys?.toString().orEmpty()) }
    var diaText by remember { mutableStateOf(editingRecord?.dia?.toString().orEmpty()) }
    var hrText by remember { mutableStateOf(editingRecord?.hr?.toString().orEmpty()) }
    var medStatus by remember { mutableStateOf(editingRecord?.medStatus ?: MedStatus.NONE) }
    var tempText by remember {
        mutableStateOf(
            when {
                editingRecord?.temperature != null -> String.format(Locale.US, "%.1f", editingRecord.temperature)
                !isEdit && weather != null -> String.format(Locale.US, "%.1f", weather.temperature)
                else -> ""
            }
        )
    }
    var locationText by remember {
        mutableStateOf(
            when {
                editingRecord != null -> editingRecord.locationName
                weather != null -> weather.locationName
                else -> ""
            }
        )
    }
    var userEditedWeather by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf(editingRecord?.note.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(weather) {
        if (!isEdit && weather != null && !userEditedWeather) {
            tempText = String.format(Locale.US, "%.1f", weather.temperature)
            locationText = weather.locationName
        }
    }

    val sysFocus = remember { FocusRequester() }
    val diaFocus = remember { FocusRequester() }
    val hrFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (!isEdit) {
            delay(180)
            runCatching { sysFocus.requestFocus() }
        }
    }

    fun openDatePicker() {
        val parts = date.split("-").mapNotNull { it.toIntOrNull() }
        val y = parts.getOrElse(0) { LocalDate.now().year }
        val m = (parts.getOrElse(1) { LocalDate.now().monthValue }) - 1
        val d = parts.getOrElse(2) { LocalDate.now().dayOfMonth }
        DatePickerDialog(context, { _, year, month, dayOfMonth ->
            date = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
        }, y, m, d).show()
    }

    fun openTimePicker() {
        val parts = time.split(":").mapNotNull { it.toIntOrNull() }
        val h = parts.getOrElse(0) { LocalTime.now().hour }
        val min = parts.getOrElse(1) { LocalTime.now().minute }
        TimePickerDialog(context, { _, hourOfDay, minute ->
            time = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
        }, h, min, true).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color.White,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Text(
                        text = if (isEdit) "修改紀錄" else "新增血壓紀錄",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.text,
                        letterSpacing = 0.2.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Date & Time row (shown here cleanly inside add/edit modal)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PickerBox(
                            label = "日期",
                            value = date,
                            icon = Icons.Rounded.CalendarToday,
                            theme = theme,
                            modifier = Modifier.weight(1.1f),
                            onClick = ::openDatePicker
                        )
                        PickerBox(
                            label = "時間",
                            value = time,
                            icon = Icons.Rounded.Schedule,
                            theme = theme,
                            modifier = Modifier.weight(0.9f),
                            onClick = ::openTimePicker
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // BP & Heart Rate inputs with auto-advance: Sys (3 digits) -> Dia (2 digits) -> HR
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BpNumberField(
                            label = "高壓 (收縮壓)",
                            value = sysText,
                            placeholder = "120",
                            theme = theme,
                            imeAction = ImeAction.Next,
                            focusRequester = sysFocus,
                            modifier = Modifier.weight(1f),
                            onNext = { runCatching { diaFocus.requestFocus() } },
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                val prevLen = sysText.length
                                sysText = digits
                                errorMsg = null
                                if (prevLen < 3 && digits.length == 3) {
                                    runCatching { diaFocus.requestFocus() }
                                }
                            }
                        )
                        BpNumberField(
                            label = "低壓 (舒張壓)",
                            value = diaText,
                            placeholder = "80",
                            theme = theme,
                            imeAction = ImeAction.Next,
                            focusRequester = diaFocus,
                            modifier = Modifier.weight(1f),
                            onNext = { runCatching { hrFocus.requestFocus() } },
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                val prevLen = diaText.length
                                diaText = digits
                                errorMsg = null
                                if (prevLen < 2 && digits.length == 2) {
                                    runCatching { hrFocus.requestFocus() }
                                }
                            }
                        )
                        BpNumberField(
                            label = "心率 (bpm)",
                            value = hrText,
                            placeholder = "72",
                            theme = theme,
                            imeAction = ImeAction.Done,
                            focusRequester = hrFocus,
                            modifier = Modifier.weight(1f),
                            onNext = {},
                            onValueChange = { raw ->
                                hrText = raw.filter { it.isDigit() }.take(3)
                                errorMsg = null
                            }
                        )
                    }

                    Text(
                        text = "輸入高壓 3 碼自動跳低壓 → 低壓 2 碼自動跳心率",
                        fontSize = 11.sp,
                        color = theme.muted,
                        modifier = Modifier.padding(top = 5.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Medication section: 沒吃藥 / 吃藥 + ◐ 半顆 / ● 整顆
                    Text(
                        text = "用藥狀態",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = theme.muted
                    )
                    Spacer(modifier = Modifier.height(7.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val noMedSelected = medStatus == MedStatus.NONE
                        MedButton(
                            selected = noMedSelected,
                            activeBg = Color(0xFF56606E),
                            borderColor = theme.border,
                            inactiveBg = theme.bg,
                            modifier = Modifier.weight(1f),
                            onClick = { medStatus = MedStatus.NONE }
                        ) {
                            Text(
                                text = "沒吃藥",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (noMedSelected) Color.White else theme.text
                            )
                        }

                        val takenSelected = medStatus.isTaken
                        MedButton(
                            selected = takenSelected,
                            activeBg = theme.primary,
                            borderColor = theme.border,
                            inactiveBg = theme.bg,
                            modifier = Modifier.weight(0.95f),
                            onClick = {
                                if (!medStatus.isTaken) medStatus = MedStatus.FULL
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Medication,
                                contentDescription = null,
                                tint = if (takenSelected) Color.White else theme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "吃藥",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (takenSelected) Color.White else theme.text
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(24.dp)
                                .background(theme.border)
                        )

                        val halfSelected = medStatus == MedStatus.HALF
                        MedButton(
                            selected = halfSelected,
                            activeBg = Color(0xFFC27C35),
                            borderColor = if (halfSelected) Color(0xFFC27C35) else Color(0xFFEEDBC5),
                            inactiveBg = Color(0xFFFDF8F2),
                            modifier = Modifier.weight(1f),
                            onClick = { medStatus = MedStatus.HALF }
                        ) {
                            PillDoseIcon(
                                isHalf = true,
                                tint = if (halfSelected) Color.White else Color(0xFFC27C35),
                                size = 14.dp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "半顆",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (halfSelected) Color.White else Color(0xFF9E6224)
                            )
                        }

                        val fullSelected = medStatus == MedStatus.FULL
                        MedButton(
                            selected = fullSelected,
                            activeBg = Color(0xFF3A8A6E),
                            borderColor = if (fullSelected) Color(0xFF3A8A6E) else Color(0xFFC9E6DB),
                            inactiveBg = Color(0xFFF2FAF7),
                            modifier = Modifier.weight(1f),
                            onClick = { medStatus = MedStatus.FULL }
                        ) {
                            PillDoseIcon(
                                isHalf = false,
                                tint = if (fullSelected) Color.White else Color(0xFF3A8A6E),
                                size = 14.dp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "整顆",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (fullSelected) Color.White else Color(0xFF2B6F57)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Auto-loaded local region & temperature (tucked inside Add/Edit dialog)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "當地氣溫與地區（自動載入）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = theme.muted
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLoadingWeather) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = theme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            IconButton(
                                onClick = {
                                    userEditedWeather = false
                                    onRefreshWeather()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "重新取得氣溫",
                                    tint = theme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = tempText,
                            onValueChange = { raw ->
                                tempText = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(6)
                                userEditedWeather = true
                            },
                            label = { Text("氣溫 (°C)", fontSize = 11.5.sp) },
                            placeholder = { Text("23.5", fontSize = 14.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = theme.primary,
                                unfocusedBorderColor = theme.border,
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = theme.bg.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = locationText,
                            onValueChange = {
                                locationText = it
                                userEditedWeather = true
                            },
                            label = { Text("地區", fontSize = 11.5.sp) },
                            placeholder = { Text("自動定位中", fontSize = 14.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = theme.primary,
                                unfocusedBorderColor = theme.border,
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = theme.bg.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier.weight(1.3f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("備註（選填）", fontSize = 11.5.sp) },
                        placeholder = { Text("例如：起床量、夜間、運動後...", fontSize = 14.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primary,
                            unfocusedBorderColor = theme.border,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = theme.bg.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg.orEmpty(),
                            color = theme.red,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.surfaceSoft,
                                contentColor = theme.text
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                        ) {
                            Text("取消", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                        }
                        Button(
                            onClick = {
                                val s = sysText.toIntOrNull()
                                val d = diaText.toIntOrNull()
                                val h = hrText.toIntOrNull()
                                if (s == null || d == null || h == null || s <= 0 || d <= 0 || h <= 0) {
                                    errorMsg = "請完整輸入高壓、低壓與心率數值"
                                    return@Button
                                }
                                val parsedTemp = tempText.trim().toDoubleOrNull()
                                onSave(
                                    editingRecord?.id,
                                    date,
                                    time,
                                    s,
                                    d,
                                    h,
                                    medStatus,
                                    parsedTemp,
                                    locationText,
                                    noteText
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.primary,
                                contentColor = Color.White
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                        ) {
                            Text("儲存", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerBox(
    label: String,
    value: String,
    icon: ImageVector,
    theme: BpPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(modifier = modifier) {
        Text(text = label, fontSize = 11.5.sp, color = theme.muted)
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(theme.surfaceSoft)
                .border(0.8.dp, theme.border, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = value,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.text
            )
        }
    }
}

@Composable
private fun BpNumberField(
    label: String,
    value: String,
    placeholder: String,
    theme: BpPalette,
    imeAction: ImeAction,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onNext: () -> Unit,
    onValueChange: (String) -> Unit
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = theme.muted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(5.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    color = Color(0xFFB0B7C3),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            textStyle = TextStyle(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = theme.text,
                fontFeatureSettings = "tnum"
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onNext = { onNext() }
            ),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = theme.primary,
                unfocusedBorderColor = theme.border,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = theme.bg.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
        )
    }
}

@Composable
private fun MedButton(
    selected: Boolean,
    activeBg: Color,
    borderColor: Color,
    inactiveBg: Color = Color(0xFFF9FAFB),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) activeBg else inactiveBg)
            .border(
                width = if (selected) 1.3.dp else 0.8.dp,
                color = if (selected) activeBg else borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

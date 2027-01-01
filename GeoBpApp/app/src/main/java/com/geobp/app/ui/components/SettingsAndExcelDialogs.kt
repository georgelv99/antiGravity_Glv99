package com.geobp.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.geobp.app.data.ThresholdConfig
import com.geobp.app.ui.theme.BpPalette
import com.geobp.app.ui.theme.BpThemes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    recordCount: Int,
    config: ThresholdConfig,
    theme: BpPalette,
    onSelectTheme: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (ThresholdConfig) -> Unit,
    onExportXlsx: () -> Unit,
    onImportXlsx: () -> Unit
) {
    var sysMax by remember { mutableStateOf(config.sysMax.toString()) }
    var sysMin by remember { mutableStateOf(config.sysMin.toString()) }
    var diaMax by remember { mutableStateOf(config.diaMax.toString()) }
    var diaMin by remember { mutableStateOf(config.diaMin.toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp)
                ) {
                    Text(
                        text = "設定與資料管理",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.text,
                        letterSpacing = 0.2.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Section 1: Local storage count + XLSX Import / Export
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(theme.surfaceSoft)
                            .border(0.8.dp, theme.border, RoundedCornerShape(18.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Storage,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "本機資料庫",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = theme.text
                                    )
                                    Text(
                                        text = "目前已儲存 $recordCount 筆血壓紀錄",
                                        fontSize = 12.sp,
                                        color = theme.muted
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onImportXlsx()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = theme.primary
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("匯入 XLSX", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    onDismiss()
                                    onExportXlsx()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = theme.primary,
                                    contentColor = Color.White
                                ),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("匯出 XLSX", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "與 Google 試算表 / Excel 相容（亦支援舊版 JSON），匯入時會自動略過重複資料。",
                            fontSize = 11.sp,
                            color = theme.muted,
                            lineHeight = 16.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Section 2: 7 Soft Theme Palettes
                    Text(
                        text = "柔和主題配色",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.text
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BpThemes.ordered.forEach { pal ->
                            val selected = pal.key == theme.key
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (selected) pal.primarySoft else Color(0xFFF7F8FA))
                                    .border(
                                        width = if (selected) 1.4.dp else 0.8.dp,
                                        color = if (selected) pal.primary else Color(0xFFE5E7EB),
                                        shape = RoundedCornerShape(99.dp)
                                    )
                                    .clickable { onSelectTheme(pal.key) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(pal.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = pal.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) pal.headerContent else theme.text
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    HorizontalDivider(color = theme.border, thickness = 0.8.dp)
                    Spacer(modifier = Modifier.height(16.dp))

                    // Section 3: Threshold Settings
                    Text(
                        text = "血壓警戒值",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = theme.text
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThresholdField("收縮壓大於（紅）", sysMax, theme, Modifier.weight(1f)) {
                            sysMax = it.filter(Char::isDigit).take(3)
                            errorMsg = null
                        }
                        ThresholdField("收縮壓小於（綠）", sysMin, theme, Modifier.weight(1f)) {
                            sysMin = it.filter(Char::isDigit).take(3)
                            errorMsg = null
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThresholdField("舒張壓大於（紅）", diaMax, theme, Modifier.weight(1f)) {
                            diaMax = it.filter(Char::isDigit).take(3)
                            errorMsg = null
                        }
                        ThresholdField("舒張壓小於（綠）", diaMin, theme, Modifier.weight(1f)) {
                            diaMin = it.filter(Char::isDigit).take(3)
                            errorMsg = null
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg.orEmpty(),
                            color = theme.red,
                            fontSize = 12.sp,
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
                            Text("關閉", fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = {
                                val sMax = sysMax.toIntOrNull()
                                val sMin = sysMin.toIntOrNull()
                                val dMax = diaMax.toIntOrNull()
                                val dMin = diaMin.toIntOrNull()
                                if (sMax == null || sMin == null || dMax == null || dMin == null) {
                                    errorMsg = "請輸入正確數值"
                                    return@Button
                                }
                                if (sMin >= sMax || dMin >= dMax) {
                                    errorMsg = "下限數值必須小於上限數值"
                                    return@Button
                                }
                                onSave(ThresholdConfig(sMax, sMin, dMax, dMin))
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
                            Text("儲存警戒值", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThresholdField(
    label: String,
    value: String,
    theme: BpPalette,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    Column(modifier = modifier) {
        Text(text = label, fontSize = 11.5.sp, color = theme.muted)
        Spacer(modifier = Modifier.height(5.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = theme.text
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = theme.primary,
                unfocusedBorderColor = theme.border,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = theme.bg.copy(alpha = 0.6f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

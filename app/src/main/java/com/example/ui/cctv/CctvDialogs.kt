package com.example.ui.cctv

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.CctvProject
import com.example.model.MaterialItem
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.BlueprintSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.viewmodel.UiState

@Composable
fun EditMaterialDialog(
    initialItem: MaterialItem?,
    onDismiss: () -> Unit,
    onSave: (MaterialItem) -> Unit
) {
    var name by remember { mutableStateOf(initialItem?.name ?: "") }
    var quantityText by remember { mutableStateOf((initialItem?.quantity ?: 1L).toString()) }
    var unit by remember { mutableStateOf(initialItem?.unit ?: "قطعة") }
    var category by remember { mutableStateOf(initialItem?.category ?: "تثبيت") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialItem == null) "إضافة خامة جديدة" else "تعديل الخامة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الصنف / الخامة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("الكمية") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("الوحدة") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("كاميرات", "كابلات", "توصيلات", "تثبيت").forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = quantityText.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                    if (name.isNotBlank()) {
                        onSave(MaterialItem(name.trim(), qty, unit.ifBlank { "قطعة" }, category))
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
            ) {
                Text("حفظ", color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun SavedCctvProjectsDialog(
    projectsState: UiState<List<CctvProject>>,
    onDismiss: () -> Unit,
    onSelect: (CctvProject) -> Unit,
    onDelete: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("المشاريع المحفوظة") },
        text = {
            when (projectsState) {
                is UiState.Loading -> Text("جاري التحميل...")
                is UiState.Error -> Text(projectsState.message, color = MaterialTheme.colorScheme.error)
                is UiState.Success -> {
                    if (projectsState.data.isEmpty()) {
                        Text(
                            "لا توجد مشاريع محفوظة بعد. اضغط حفظ المشروع بعد رسم المخطط.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        ) {
                            items(projectsState.data, key = { it.id }) { proj ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, BlueprintCardBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            onSelect(proj)
                                            onDismiss()
                                        }
                                        .testTag("saved_project_card_${proj.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(proj.siteName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${proj.cameras.size} كاميرات • ${proj.totalCableMeters} م سلك • ${proj.roomWidthMeters}x${proj.roomLengthMeters} م",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                onSelect(proj)
                                                onDismiss()
                                            }) {
                                                Icon(Icons.Filled.FolderOpen, contentDescription = "فتح المشروع", tint = ElectricCyan)
                                            }
                                            IconButton(onClick = { onDelete(proj.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "حذف المشروع", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

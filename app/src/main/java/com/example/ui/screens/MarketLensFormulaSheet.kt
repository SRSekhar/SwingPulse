package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.MarketLensQueryEngine
import com.example.data.remote.SavedScreenerQuery
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketLensFormulaSheet(
    currentFormula: String,
    savedScreens: List<SavedScreenerQuery> = emptyList(),
    onSaveScreen: (String, String) -> Unit = { _, _ -> },
    onDeleteScreen: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf(currentFormula) }
    var saveName by remember { mutableStateOf("") }
    var showSaveBox by remember { mutableStateOf(false) }
    val validation = remember(text) { MarketLensQueryEngine.validate(text) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("MarketLens Query Builder", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(
                "Use AND, OR, NOT, ( ), and math (+, -, *, /) — e.g. PRICE / EMA50 >= 1.02 AND NOT (DE > 0.5).",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = {
                    Text(
                        "RS >= 80 AND NOT (DE > 0.6 OR PE > 55)",
                        style = MonoNumberStyle,
                        color = TextMuted
                    )
                },
                minLines = 2,
                maxLines = 4,
                isError = !validation.isValid,
                supportingText = {
                    if (!validation.isValid && validation.error != null) {
                        Text(validation.error, color = CrimsonRisk, style = MaterialTheme.typography.labelSmall)
                    } else if (text.isNotBlank()) {
                        Text("Syntax valid", color = EmeraldPrimary, style = MaterialTheme.typography.labelSmall)
                    }
                },
                textStyle = MonoNumberStyle.copy(color = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanSecondary,
                    unfocusedBorderColor = BorderHairline,
                    errorBorderColor = CrimsonRisk,
                    focusedContainerColor = SurfaceElevated,
                    unfocusedContainerColor = SurfaceElevated
                ),
                modifier = Modifier.fillMaxWidth().testTag("formula_query_input")
            )

            // Quick Operators
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarketLensQueryEngine.quickOperators.forEach { op ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            text = if (text.isBlank()) "$op " else "${text.trimEnd()} $op "
                        },
                        label = { Text(op, style = MonoNumberStyle) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceElevated,
                            labelColor = EmeraldBright
                        )
                    )
                }
            }

            // Saved Custom Screens
            if (savedScreens.isNotEmpty()) {
                Text("My Saved Screens", style = MaterialTheme.typography.labelLarge, color = EmeraldBright)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    savedScreens.forEach { saved ->
                        FilterChip(
                            selected = text.trim().equals(saved.formula, ignoreCase = true),
                            onClick = { text = saved.formula },
                            label = { Text(saved.name, style = MaterialTheme.typography.labelSmall) },
                            trailingIcon = {
                                androidx.compose.material3.IconButton(
                                    onClick = { onDeleteScreen(saved.name) }
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Delete ${saved.name}",
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextPrimary,
                                selectedContainerColor = EmeraldDim,
                                selectedLabelColor = EmeraldBright
                            ),
                            modifier = Modifier.testTag("saved_screen_${saved.name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }

            if (showSaveBox) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it },
                        placeholder = { Text("Screen name (e.g. Clean VCP)", color = TextMuted) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("save_screen_name_input"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldPrimary,
                            unfocusedBorderColor = BorderHairline,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated
                        )
                    )
                    Button(
                        onClick = {
                            if (saveName.isNotBlank() && validation.isValid && text.isNotBlank()) {
                                onSaveScreen(saveName.trim(), text.trim())
                                saveName = ""
                                showSaveBox = false
                            }
                        },
                        enabled = saveName.isNotBlank() && validation.isValid && text.isNotBlank(),
                        modifier = Modifier.height(48.dp).testTag("confirm_save_screen_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                    ) {
                        Text("Save")
                    }
                }
            }

            Text("Preset Screens (NSE MarketLens)", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarketLensQueryEngine.presetQueries.forEachIndexed { idx, (label, formula) ->
                    FilterChip(
                        selected = text.trim().equals(formula, ignoreCase = true),
                        onClick = { text = formula },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceElevated,
                            labelColor = TextSecondary,
                            selectedContainerColor = CyanDim,
                            selectedLabelColor = CyanSecondary
                        ),
                        modifier = Modifier.testTag("formula_preset_$idx")
                    )
                }
            }

            Text("Tap to Insert Field", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarketLensQueryEngine.supportedFields.forEach { field ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            text = if (text.isBlank()) "$field " else "${text.trimEnd()} $field "
                        },
                        label = { Text(field, style = MonoNumberStyle) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceElevated,
                            labelColor = CyanSecondary
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        text = ""
                        onApply("")
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("clear_formula_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear", color = TextSecondary)
                }
                OutlinedButton(
                    onClick = { showSaveBox = !showSaveBox },
                    enabled = text.isNotBlank() && validation.isValid,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_save_screen_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, null, tint = CyanSecondary, modifier = Modifier.size(16.dp))
                    Text(" Save", color = CyanSecondary)
                }
                Button(
                    onClick = { onApply(text.trim()) },
                    enabled = validation.isValid,
                    modifier = Modifier.weight(1.4f).height(48.dp).testTag("apply_formula_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color(0xFF0A101D)
                    )
                ) {
                    Text("Run Query", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

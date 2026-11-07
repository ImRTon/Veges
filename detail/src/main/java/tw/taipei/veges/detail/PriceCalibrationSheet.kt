package tw.taipei.veges.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.launch
import tw.taipei.veges.designsystem.PillChoiceRow
import tw.taipei.veges.domain.ProduceCategory
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ProduceMarkupGroup
import tw.taipei.veges.domain.RetailCalibrationRegression
import tw.taipei.veges.domain.RetailCalibrationSample
import tw.taipei.veges.domain.RetailWeightUnit
import tw.taipei.veges.domain.UserRetailPriceReport

data class PriceCalibrationEditorState(
    val paidAmountInput: String = "",
    val weightInput: String = "1",
    val weightUnit: RetailWeightUnit = RetailWeightUnit.TAI_JIN,
    val showError: Boolean = false,
)

private data class WeightPreset(
    val label: String,
    val value: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceCalibrationSheet(
    produceName: String,
    conceptId: ProduceConceptId,
    category: ProduceCategory,
    commodityCodes: List<String>,
    currentMarketEstimate: BigDecimal?,
    latestWholesaleNtdPerTaiJin: BigDecimal?,
    editor: PriceCalibrationEditorState,
    existingReports: List<UserRetailPriceReport>,
    allReports: List<UserRetailPriceReport>,
    onPaidAmountChanged: (String) -> Unit,
    onWeightChanged: (String) -> Unit,
    onWeightUnitSelected: (RetailWeightUnit) -> Unit,
    onSave: () -> Unit,
    onDeleteReport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun hideThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { action() }
    }

    val group = ProduceMarkupGroup.classify(category, commodityCodes)
    val paidAmount = editor.paidAmountInput.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
    val weightAmount = editor.weightInput.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
    val wholesaleTaiJin = latestWholesaleNtdPerTaiJin
        ?: currentMarketEstimate?.let { est ->
            est.subtract(group.defaultParameters.interceptC)
                .coerceAtLeast(BigDecimal("2.0"))
                .divide(group.defaultParameters.slopeK, 4, RoundingMode.HALF_UP)
        }
        ?: BigDecimal("15.0")

    val draftSample = if (paidAmount != null && weightAmount != null) {
        RetailCalibrationSample.fromWeightPurchase(
            conceptId = conceptId,
            group = group,
            observedOn = LocalDate.now(),
            wholesaleNtdPerTaiJin = wholesaleTaiJin,
            paidTotalNtd = paidAmount,
            weightAmount = weightAmount,
            weightUnit = editor.weightUnit,
        )
    } else {
        null
    }

    val previewParams = draftSample?.let { sample ->
        RetailCalibrationRegression.parametersForConcept(
            conceptId = conceptId,
            category = category,
            commodityCodes = commodityCodes,
            samples = allReports.map(UserRetailPriceReport::toSample) + sample,
            referenceDate = LocalDate.now(),
        )
    }
    val previewEstimate = previewParams?.estimateFromWholesaleTaiJin(wholesaleTaiJin)
    val accent = MaterialTheme.colorScheme.primary

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 18.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "$produceName 價格校正",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    "輸入買到的金額與重量，自動換算每台斤並以回歸校正價格",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editor.paidAmountInput,
                    onValueChange = onPaidAmountChanged,
                    label = { Text("實付金額") },
                    suffix = { Text("元", fontWeight = FontWeight.Bold) },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                    isError = editor.showError && paidAmount == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calibration-paid-amount"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("25", "35", "50", "80", "100").forEach { amountPreset ->
                        val selected = editor.paidAmountInput.trim() == amountPreset
                        PresetChip(
                            label = "$amountPreset 元",
                            selected = selected,
                            onClick = { onPaidAmountChanged(amountPreset) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillChoiceRow(
                    items = RetailWeightUnit.entries,
                    selectedItem = editor.weightUnit,
                    onItemSelected = onWeightUnitSelected,
                    itemLabel = RetailWeightUnit::displayLabel,
                )
                OutlinedTextField(
                    value = editor.weightInput,
                    onValueChange = onWeightChanged,
                    label = { Text("購買重量") },
                    suffix = { Text(editor.weightUnit.shortUnitLabel(), fontWeight = FontWeight.Bold) },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                    isError = editor.showError && weightAmount == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSave() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calibration-weight-amount"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    editor.weightUnit.presets().forEach { preset ->
                        val selected = editor.weightInput.trim() == preset.value
                        PresetChip(
                            label = preset.label,
                            selected = selected,
                            onClick = { onWeightChanged(preset.value) },
                        )
                    }
                }
            }

            // 即時回歸預覽卡
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = accent.copy(alpha = if (draftSample != null) 0.42f else 0.16f),
                ),
            ) {
                Box(
                    modifier = Modifier.background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                accent.copy(alpha = if (draftSample != null) 0.16f else 0.05f),
                                Color.Transparent,
                            ),
                        ),
                        shape = RoundedCornerShape(20.dp),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (draftSample != null && previewEstimate != null && previewParams != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        "換算每台斤",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            draftSample.retailNtdPerTaiJin
                                                .setScale(1, RoundingMode.HALF_UP)
                                                .toPlainString(),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            " / 台斤",
                                            modifier = Modifier.padding(bottom = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "校正後市場參考",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        currentMarketEstimate?.let { before ->
                                            Text(
                                                "${before.setScale(1, RoundingMode.HALF_UP).toPlainString()} →",
                                                modifier = Modifier.padding(bottom = 2.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                        Text(
                                            previewEstimate.toPlainString(),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black,
                                            color = accent,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                        Text(
                                            "/ 台斤",
                                            modifier = Modifier.padding(bottom = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                            Text(
                                "回歸公式：批發價 × ${previewParams.slopeK.setScale(2, RoundingMode.HALF_UP)} + " +
                                    "${previewParams.interceptC.setScale(1, RoundingMode.HALF_UP)} 元",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                if (editor.showError) {
                                    "請輸入大於 0 的金額與重量"
                                } else {
                                    "輸入金額與重量後，這裡會即時預覽每台斤換算價與回歸校正結果"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (editor.showError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }

            if (existingReports.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "已回報紀錄（${existingReports.size} 筆）",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    existingReports.take(3).forEach { report ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${report.observedOn.monthValue}/${report.observedOn.dayOfMonth} · " +
                                    "${report.paidTotalNtd.stripTrailingZeros().toPlainString()} 元 / " +
                                    "${report.weightAmount.stripTrailingZeros().toPlainString()} ${report.weightUnit.shortUnitLabel()} " +
                                    "（${report.retailNtdPerTaiJin.setScale(1, RoundingMode.HALF_UP)} 元/台斤）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { onDeleteReport(report.reportId) }) {
                                Text("移除", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { hideThen(onDismiss) }) {
                    Text("取消")
                }
                Spacer(Modifier.padding(horizontal = 4.dp))
                Button(
                    onClick = {
                        if (draftSample != null) {
                            hideThen(onSave)
                        } else {
                            onSave()
                        }
                    },
                    modifier = Modifier.testTag("save-calibration-report"),
                ) {
                    Text("套用校正", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            accent.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent.copy(alpha = 0.45f) else Color.Transparent,
        ),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun RetailWeightUnit.displayLabel(): String = when (this) {
    RetailWeightUnit.TAI_JIN -> "台斤 (600g)"
    RetailWeightUnit.GRAM -> "公克 (g)"
    RetailWeightUnit.KILOGRAM -> "公斤 (kg)"
}

private fun RetailWeightUnit.shortUnitLabel(): String = when (this) {
    RetailWeightUnit.TAI_JIN -> "台斤"
    RetailWeightUnit.GRAM -> "g"
    RetailWeightUnit.KILOGRAM -> "kg"
}

private fun RetailWeightUnit.presets(): List<WeightPreset> = when (this) {
    RetailWeightUnit.TAI_JIN -> listOf(
        WeightPreset("半斤 (0.5)", "0.5"),
        WeightPreset("1 台斤", "1"),
        WeightPreset("1.5 台斤", "1.5"),
        WeightPreset("2 台斤", "2"),
    )
    RetailWeightUnit.GRAM -> listOf(
        WeightPreset("150g (約一包芽菜)", "150"),
        WeightPreset("250g (約一包葉菜)", "250"),
        WeightPreset("300g (半斤)", "300"),
        WeightPreset("600g (一斤)", "600"),
    )
    RetailWeightUnit.KILOGRAM -> listOf(
        WeightPreset("0.3 kg", "0.3"),
        WeightPreset("0.5 kg", "0.5"),
        WeightPreset("1 kg", "1"),
        WeightPreset("2 kg", "2"),
    )
}

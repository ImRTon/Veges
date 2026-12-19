package tw.taipei.veges.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.math.BigDecimal
import java.math.RoundingMode
import tw.taipei.veges.designsystem.AlertEditorSheet
import tw.taipei.veges.designsystem.PillChoiceRow
import tw.taipei.veges.designsystem.ProduceIllustration
import tw.taipei.veges.designsystem.produceContainerTransform
import tw.taipei.veges.designsystem.produceSharedIllustration
import tw.taipei.veges.designsystem.produceSharedName
import tw.taipei.veges.domain.Estimate
import tw.taipei.veges.domain.EstimationMath
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.ProduceCategory
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ProduceMarkupGroup
import tw.taipei.veges.domain.TrendPeriod
import tw.taipei.veges.domain.VariantMarketPrice

@Composable
fun DetailRoute(
    conceptId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    previewName: String? = null,
    previewIllustrationAsset: String? = null,
    onAlertSaved: () -> Unit = {},
) {
    val viewModel: DetailViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(conceptId) {
        viewModel.load(ProduceConceptId(conceptId))
    }
    DetailScreen(
        state = state,
        onBasisSelected = viewModel::selectBasis,
        onPeriodSelected = viewModel::selectPeriod,
        onToggleTracked = viewModel::toggleTracked,
        onSetAlert = viewModel::openAlertEditor,
        onOpenPriceCalibration = viewModel::openCalibrationEditor,
        onToggleMethodology = viewModel::toggleMethodology,
        onConfirmUntrack = viewModel::confirmUntrackAndRemoveAlerts,
        onDismissUntrack = viewModel::dismissUntrackConfirmation,
        onBack = onBack,
        conceptId = conceptId,
        previewName = previewName,
        previewIllustrationAsset = previewIllustrationAsset,
        modifier = modifier,
    )
    state.alertEditor?.let { editor ->
        AlertEditorSheet(
            produceName = state.concept?.householdName ?: previewName ?: "這項蔬果",
            currentPrice = state.estimate?.point?.amount?.takeIf { editor.basis == state.selectedBasis },
            basis = editor.basis,
            thresholdInput = editor.thresholdInput,
            showError = editor.showError,
            isEditing = editor.editingRule != null,
            onBasisSelected = viewModel::selectAlertBasis,
            onThresholdChanged = viewModel::updateAlertThreshold,
            onSave = { if (viewModel.saveAlert()) onAlertSaved() },
            onDelete = viewModel::deleteAlert,
            onDismiss = viewModel::closeAlertEditor,
        )
    }
    state.calibrationEditor?.let { editor ->
        val latestTrendKg = state.trendPoints
            .filter { point ->
                val avg = point.averageNtdPerKg
                avg != null && avg > BigDecimal.ZERO
            }
            .maxByOrNull { it.date }
            ?.averageNtdPerKg
        PriceCalibrationSheet(
            produceName = state.concept?.householdName ?: previewName ?: "這項蔬果",
            conceptId = state.concept?.id ?: ProduceConceptId(conceptId),
            category = state.concept?.category ?: ProduceCategory.VEGETABLE,
            commodityCodes = state.concept?.officialVariants?.map { it.code.value }.orEmpty(),
            currentMarketEstimate = state.estimate?.point?.amount,
            latestWholesaleNtdPerTaiJin = latestTrendKg?.let(EstimationMath::ntdPerKilogramToNtdPerTaiJin),
            editor = editor,
            existingReports = state.calibrationReports,
            allReports = state.allCalibrationReports,
            onPaidAmountChanged = viewModel::updateCalibrationPaidAmount,
            onWeightChanged = viewModel::updateCalibrationWeight,
            onWeightUnitSelected = viewModel::selectCalibrationWeightUnit,
            onSave = { viewModel.saveCalibrationReport() },
            onDeleteReport = viewModel::deleteCalibrationReport,
            onDismiss = viewModel::closeCalibrationEditor,
        )
    }
}

@Composable
fun DetailScreen(
    state: DetailUiState,
    onBasisSelected: (MarketBasis) -> Unit,
    onToggleTracked: () -> Unit,
    onToggleMethodology: () -> Unit,
    modifier: Modifier = Modifier,
    onPeriodSelected: (TrendPeriod) -> Unit = {},
    onSetAlert: () -> Unit = {},
    onOpenPriceCalibration: () -> Unit = {},
    onConfirmUntrack: () -> Unit = {},
    onDismissUntrack: () -> Unit = {},
    onBack: () -> Unit = {},
    conceptId: String? = null,
    previewName: String? = null,
    previewIllustrationAsset: String? = null,
) {
    var variantPricesVisible by rememberSaveable(state.concept?.id?.value) { mutableStateOf(false) }
    val vegetable = state.concept?.takeIf { it.category == ProduceCategory.VEGETABLE }
    state.untrackConfirmationCount?.let { count ->
        AlertDialog(
            onDismissRequest = onDismissUntrack,
            title = { Text("取消追蹤？") },
            text = { Text("這個品項有 $count 個啟用提醒。若繼續，這些提醒也會一併移除。") },
            confirmButton = {
                TextButton(onClick = onConfirmUntrack) { Text("移除追蹤與提醒") }
            },
            dismissButton = {
                TextButton(onClick = onDismissUntrack) { Text("保留") }
            },
        )
    }
    if (variantPricesVisible && vegetable != null) {
        VegetableVariantPriceDialog(
            householdName = vegetable.householdName,
            basis = state.selectedBasis,
            prices = state.variantPrices.filter { it.basis == state.selectedBasis },
            onDismiss = { variantPricesVisible = false },
        )
    }
    val displayName = state.concept?.householdName ?: previewName
    Surface(
        modifier = modifier
            .then(if (conceptId != null) Modifier.produceContainerTransform(conceptId) else Modifier)
            .fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        displayName ?: "蔬果詳情",
                        modifier = if (conceptId != null) Modifier.produceSharedName(conceptId) else Modifier,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                    )
                    if (displayName == null) {
                        Text(
                            "正在載入行情",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onSetAlert) {
                    Icon(
                        if (state.hasActiveAlert) Icons.Rounded.Notifications else Icons.Rounded.NotificationsNone,
                        contentDescription = if (state.hasActiveAlert) "編輯提醒" else "設定提醒",
                        tint = if (state.hasActiveAlert) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(onClick = onToggleTracked) {
                    Icon(
                        if (state.isTracked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (state.isTracked) "取消追蹤" else "加入追蹤",
                        tint = if (state.isTracked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            ProduceIllustration(
                assetPath = state.concept?.illustrationAsset ?: previewIllustrationAsset,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .then(
                        if (conceptId != null) {
                            Modifier.produceSharedIllustration(conceptId, MaterialTheme.shapes.extraLarge)
                        } else {
                            Modifier
                        },
                    )
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(MaterialTheme.shapes.extraLarge),
            )
            PillChoiceRow(
                items = MarketBasis.entries,
                selectedItem = state.selectedBasis,
                onItemSelected = onBasisSelected,
                itemLabel = MarketBasis::displayName,
            )
            val actualChange = actualDailyChangePercent(state)
            val topSignalColor = actualChangeAccentColor(actualChange)
            val bottomSignalColor = radarSignalAccentColor(state.priceDirectionEvaluation)
            Surface(
                modifier = Modifier.testTag("market-reference-price"),
                onClick = { variantPricesVisible = true },
                enabled = vegetable != null,
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    brush = dualZoneBorderBrush(
                        topSignalColor = topSignalColor,
                        bottomSignalColor = bottomSignalColor,
                    ),
                ),
                tonalElevation = 1.dp,
            ) {
                Box(
                    modifier = Modifier.background(
                        brush = dualZoneBackgroundBrush(
                            topSignalColor = topSignalColor,
                            bottomSignalColor = bottomSignalColor,
                        ),
                        shape = MaterialTheme.shapes.extraLarge,
                    ),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val point = state.estimate?.point
                            // 第一列：市場參考 + 日期（左），校正鈕 + 品種箭頭（右），整列滿寬不擠壓下方數字
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "市場參考",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    if (state.estimate != null && point != null) {
                                        val sourceDates = state.estimate.wholesaleSourceDates
                                            .distinct()
                                            .sorted()
                                            .joinToString("、") { "${it.monthValue}/${it.dayOfMonth}" }
                                        if (sourceDates.isNotEmpty()) {
                                            Text(
                                                "$sourceDates 批發行情",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val isCalibrated = state.calibrationReports.isNotEmpty()
                                    Surface(
                                        onClick = onOpenPriceCalibration,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("open-price-calibration"),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.onSurface.copy(
                                            alpha = if (isCalibrated) 0.16f else 0.07f,
                                        ),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(
                                                alpha = if (isCalibrated) 0.42f else 0.20f,
                                            ),
                                        ),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = CalibrationTuneIcon,
                                                contentDescription = "價格校正",
                                                modifier = Modifier.size(15.dp),
                                                tint = if (isCalibrated) {
                                                    MaterialTheme.colorScheme.onSurface
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                            )
                                        }
                                    }
                                    if (vegetable != null) {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "查看各品種價格",
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            // 第二列：左邊大價格 + /台斤，右邊真實漲跌，強制單行不換行
                            val priceText = point?.amount
                                ?.setScale(1, RoundingMode.HALF_UP)
                                ?.toPlainString() ?: "—"
                            val priceFontSize = if (priceText.length >= 6) 34.sp else 40.sp
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        priceText,
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            fontSize = priceFontSize,
                                            lineHeight = (priceFontSize.value + 2f).sp,
                                            letterSpacing = (-1).sp,
                                        ),
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        "/ 台斤",
                                        modifier = Modifier.padding(bottom = 5.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                if (actualChange != null) {
                                    ActualPriceChangeBadge(changePercent = actualChange)
                                }
                            }
                            if (state.estimate == null || point == null) {
                                Text(
                                    "目前無可用估算",
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        ItemPriceDirectionRadarCard(
                            householdName = state.concept?.householdName ?: "這項蔬果",
                            basis = state.selectedBasis,
                            evaluation = state.priceDirectionEvaluation,
                        )
                    }
                }
            }
            if (
                state.concept?.category == ProduceCategory.FRUIT &&
                state.variantPrices.size > 1
            ) {
                VariantPriceSection(
                    householdName = state.concept.householdName,
                    prices = state.variantPrices,
                )
            }
            WholesaleTrendChart(
                points = state.trendPoints,
                estimateHistory = state.estimateHistory,
                period = state.selectedPeriod,
                onPeriodSelected = onPeriodSelected,
            )
            HorizontalDivider()
            OutlinedButton(onClick = onToggleMethodology) {
                Text(if (state.methodologyExpanded) "收合方法與來源" else "方法與來源")
            }
            if (state.methodologyExpanded) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("資料說明", style = MaterialTheme.typography.titleMedium)
                        Text("估算公式：每台斤批發價 × 類別倍率 + 固定加價（依芽菜、菇類、葉菜、根莖、花果菜、水果調整）")
                        Text("批發價：各品種依成交量取中位價，少量高價品種不會拉高參考價。")
                        Text(
                            "台北合併：台北一、台北二同日有效資料依成交量加權。",
                        )
                        Text(
                            "K 線：7 日與 30 日每根為一個交易日，90 日與 1 年每根為一週；" +
                                "線體連接前一根與這一根的平均價，影線為官方高低價；價格單位皆為元/台斤。",
                        )
                        Text(
                            "資料來源：農業部農產品交易行情。",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VegetableVariantPriceDialog(
    householdName: String,
    basis: MarketBasis,
    prices: List<VariantMarketPrice>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${householdName}各品種參考價") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "${basis.displayName()}・元 / 台斤",
                    style = MaterialTheme.typography.labelLarge,
                )
                if (prices.isEmpty()) {
                    Text("目前無品種行情")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).testTag("variant-price-list"),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(prices, key = { _, price -> price.commodityCode.value }) { index, price ->
                            if (index > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        price.officialName.variantDisplayName(householdName),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        price.observedOn?.let {
                                            "行情日期 ${it.year}/${it.monthValue}/${it.dayOfMonth}"
                                        } ?: "目前無行情",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                val markup = ProduceMarkupGroup.classify(
                                    category = ProduceCategory.VEGETABLE,
                                    commodityCodes = listOf(price.commodityCode.value),
                                ).defaultParameters
                                Text(
                                    price.wholesaleAverage?.amount
                                        ?.let(markup::estimateFromWholesaleTaiJin)
                                        ?.toPlainString()
                                        ?: "—",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        },
    )
}

@Composable
private fun VariantPriceSection(
    householdName: String,
    prices: List<VariantMarketPrice>,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "品種批發行情",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )
            prices.forEachIndexed { index, price ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            price.officialName.variantDisplayName(householdName),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            price.observedOn?.let {
                                "行情日期 ${it.year}/${it.monthValue}/${it.dayOfMonth}"
                            } ?: "目前無行情",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            price.wholesaleAverage?.amount
                                ?.setScale(1, RoundingMode.HALF_UP)
                                ?.toPlainString()
                                ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            "批發均價 / 台斤",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun String.variantDisplayName(householdName: String): String {
    val prefix = "$householdName-"
    return removePrefix(prefix).ifBlank { this }
}

private fun MarketBasis.displayName(): String = when (this) {
    MarketBasis.TAIPEI_COMBINED -> "台北合併"
    MarketBasis.TAIPEI_FIRST -> "台北一"
    MarketBasis.TAIPEI_SECOND -> "台北二"
}

@Composable
private fun ActualPriceChangeBadge(
    changePercent: BigDecimal,
    modifier: Modifier = Modifier,
) {
    val rounded = changePercent.setScale(1, RoundingMode.HALF_UP)
    val sign = rounded.signum()
    val accent = when {
        sign > 0 -> RadarRisingRed
        sign < 0 -> RadarFallingGreen
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val arrow = when {
        sign > 0 -> "↗"
        sign < 0 -> "↘"
        else -> "→"
    }
    val formatted = if (sign > 0) "+${rounded.toPlainString()}%" else "${rounded.toPlainString()}%"
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                arrow,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 26.sp,
                    lineHeight = 28.sp,
                ),
                fontWeight = FontWeight.Black,
                color = accent,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                formatted,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 22.sp,
                    lineHeight = 24.sp,
                    letterSpacing = (-0.5).sp,
                ),
                fontWeight = FontWeight.Black,
                color = accent,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            "較前一交易日",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun actualDailyChangePercent(state: DetailUiState): BigDecimal? {
    val currentPoint = state.estimate?.point?.amount
    val latestDate = state.estimate?.wholesaleSourceDates?.maxOrNull()
    if (currentPoint != null && latestDate != null) {
        val previousPoint = state.estimateHistory
            .asSequence()
            .filter { it.point?.amount != null }
            .sortedWith(
                compareByDescending<Estimate> { it.wholesaleSourceDates.maxOrNull() }
                    .thenByDescending { it.calculatedAt },
            )
            .firstOrNull {
                val date = it.wholesaleSourceDates.maxOrNull()
                date != null && date < latestDate
            }
            ?.point
            ?.amount
        if (previousPoint != null && previousPoint > BigDecimal.ZERO) {
            return currentPoint
                .subtract(previousPoint)
                .divide(previousPoint, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal("100"))
        }
    }
    val orderedTrend = state.trendPoints
        .filter { point ->
            val avg = point.averageNtdPerKg
            avg != null && avg > BigDecimal.ZERO
        }
        .sortedByDescending { it.date }
    if (orderedTrend.size >= 2) {
        val latest = requireNotNull(orderedTrend[0].averageNtdPerKg)
        val previous = requireNotNull(orderedTrend[1].averageNtdPerKg)
        return latest
            .subtract(previous)
            .divide(previous, 4, RoundingMode.HALF_UP)
            .multiply(BigDecimal("100"))
    }
    return null
}

private val CalibrationTuneIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "CalibrationTune",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Top slider track & knob
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(4f, 7f)
            lineTo(12f, 7f)
            moveTo(18f, 7f)
            lineTo(20f, 7f)
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
        ) {
            moveTo(15f, 4.5f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
        }
        // Bottom slider track & knob
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(4f, 17f)
            lineTo(6f, 17f)
            moveTo(12f, 17f)
            lineTo(20f, 17f)
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
        ) {
            moveTo(9f, 14.5f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
        }
    }.build()
}

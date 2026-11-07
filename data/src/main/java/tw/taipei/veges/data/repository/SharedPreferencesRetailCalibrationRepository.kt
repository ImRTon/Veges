package tw.taipei.veges.data.repository

import android.content.Context
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tw.taipei.veges.data.sync.EstimateRefreshCoordinator
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ProduceMarkupGroup
import tw.taipei.veges.domain.RetailCalibrationRepository
import tw.taipei.veges.domain.RetailWeightUnit
import tw.taipei.veges.domain.UserRetailPriceReport

@Serializable
private data class StoredRetailPriceReportDto(
    val reportId: String,
    val conceptId: String,
    val group: String,
    val observedOn: String,
    val wholesaleNtdPerTaiJin: String,
    val paidTotalNtd: String,
    val weightAmount: String,
    val weightUnit: String,
    val retailNtdPerTaiJin: String,
)

@Singleton
class SharedPreferencesRetailCalibrationRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val estimateRefreshCoordinator: Lazy<EstimateRefreshCoordinator>,
) : RetailCalibrationRepository {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutableReports = MutableStateFlow(loadStoredReports())

    override fun observeReports(): Flow<List<UserRetailPriceReport>> = mutableReports.asStateFlow()

    override suspend fun allReports(): List<UserRetailPriceReport> = mutableReports.value

    override suspend fun saveReport(report: UserRetailPriceReport) {
        val updated = (mutableReports.value.filterNot { it.reportId == report.reportId } + report)
            .sortedWith(compareByDescending<UserRetailPriceReport> { it.observedOn }.thenByDescending { it.reportId })
        persist(updated)
        estimateRefreshCoordinator.get().calculateNewEstimates()
    }

    override suspend fun deleteReport(reportId: String) {
        val updated = mutableReports.value.filterNot { it.reportId == reportId }
        persist(updated)
        estimateRefreshCoordinator.get().calculateNewEstimates()
    }

    private fun persist(reports: List<UserRetailPriceReport>) {
        val dtos = reports.map { report ->
            StoredRetailPriceReportDto(
                reportId = report.reportId,
                conceptId = report.conceptId.value,
                group = report.group.name,
                observedOn = report.observedOn.toString(),
                wholesaleNtdPerTaiJin = report.wholesaleNtdPerTaiJin.toPlainString(),
                paidTotalNtd = report.paidTotalNtd.toPlainString(),
                weightAmount = report.weightAmount.toPlainString(),
                weightUnit = report.weightUnit.name,
                retailNtdPerTaiJin = report.retailNtdPerTaiJin.toPlainString(),
            )
        }
        preferences.edit().putString(REPORTS_KEY, json.encodeToString(dtos)).apply()
        mutableReports.value = reports
    }

    private fun loadStoredReports(): List<UserRetailPriceReport> {
        val raw = preferences.getString(REPORTS_KEY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredRetailPriceReportDto>>(raw).mapNotNull { dto ->
                runCatching {
                    UserRetailPriceReport(
                        reportId = dto.reportId,
                        conceptId = ProduceConceptId(dto.conceptId),
                        group = ProduceMarkupGroup.valueOf(dto.group),
                        observedOn = LocalDate.parse(dto.observedOn),
                        wholesaleNtdPerTaiJin = BigDecimal(dto.wholesaleNtdPerTaiJin),
                        paidTotalNtd = BigDecimal(dto.paidTotalNtd),
                        weightAmount = BigDecimal(dto.weightAmount),
                        weightUnit = RetailWeightUnit.valueOf(dto.weightUnit),
                        retailNtdPerTaiJin = BigDecimal(dto.retailNtdPerTaiJin),
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "retail_calibration_reports"
        const val REPORTS_KEY = "reports_v1"
    }
}

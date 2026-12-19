package tw.taipei.veges.data.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tw.taipei.veges.data.sync.HistoryRetention
import tw.taipei.veges.data.sync.SyncResult
import tw.taipei.veges.data.sync.SyncScheduler
import tw.taipei.veges.data.sync.SyncStatusRepository
import tw.taipei.veges.data.sync.SyncWorkerDelegate
import tw.taipei.veges.data.sync.WholesaleSyncCoordinator
import tw.taipei.veges.domain.HistoryRefreshRequester
import tw.taipei.veges.domain.PriceRefreshKind

@Module
@InstallIn(SingletonComponent::class)
abstract class RefreshPipelineModule {
    @Binds
    abstract fun bindSyncWorkerDelegate(delegate: SyncWorkerDelegateImpl): SyncWorkerDelegate

    @Binds
    abstract fun bindHistoryRefreshRequester(scheduler: SyncScheduler): HistoryRefreshRequester
}

class SyncWorkerDelegateImpl @javax.inject.Inject constructor(
    private val coordinator: WholesaleSyncCoordinator,
    private val statusRepository: SyncStatusRepository,
    private val historyRetention: HistoryRetention,
) : SyncWorkerDelegate {
    override suspend fun run(
        requestedConceptId: String?,
        catalogHistory: Boolean,
    ): SyncResult {
        val isHistory = requestedConceptId != null || catalogHistory
        val kind = if (isHistory) PriceRefreshKind.HISTORY else PriceRefreshKind.LATEST
        val mutex = if (isHistory) historySyncMutex else latestSyncMutex
        return mutex.withLock {
            statusRepository.recordStarted(kind)
            val result = when {
                requestedConceptId != null -> coordinator.synchronizeConceptHistory(
                    requestedConceptId,
                    onProgress = { stage, fraction ->
                        statusRepository.recordProgress(stage, fraction, kind)
                    },
                )
                catalogHistory -> coordinator.synchronizeCatalogHistory(
                    onProgress = { stage, fraction ->
                        statusRepository.recordProgress(stage, fraction, kind)
                    },
                )
                else -> coordinator.synchronizeLatest(
                    onProgress = { stage, fraction ->
                        statusRepository.recordProgress(stage, fraction, kind)
                    },
                )
            }
            if (result is SyncResult.Published) {
                historyRetention.pruneReplaceableWholesaleHistory()
            } else if (result is SyncResult.Failed) {
                statusRepository.recordFailure(kind = kind)
            }
            result
        }
    }

    private companion object {
        val latestSyncMutex = Mutex()
        val historySyncMutex = Mutex()
    }
}

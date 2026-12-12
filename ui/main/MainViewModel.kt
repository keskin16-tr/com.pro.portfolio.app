package com.portfolio.app.ui.main
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portfolio.app.data.local.AppDatabase
import com.portfolio.app.data.local.RatesCacheManager
import com.portfolio.app.data.local.AssetEntity
import com.portfolio.app.data.local.DividendEntity
import com.portfolio.app.data.local.TradeEntity
import com.portfolio.app.data.local.PortfolioSnapshotEntity
import com.portfolio.app.data.local.AssetPriceSnapshotEntity
import com.portfolio.app.data.importer.ImportedHolding
import com.portfolio.app.data.importer.ImportedPortfolio
import com.portfolio.app.data.remote.MarketDataRepository
import com.portfolio.app.data.remote.MarketRatesRepository
import com.portfolio.app.data.remote.MarketRate
import com.portfolio.app.data.repository.PortfolioRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
data class PriceSyncStatus(
 val totalAutomatic: Int = 0,
 val received: Int = 0,
 val updated: Int = 0,
 val failed: Int = 0,
 val sources: String = "",
 val lastUpdatedAt: Long = 0L,
 val message: String = "Fiyat güncellemesi bekleniyor"
)

class MainViewModel(application:Application):AndroidViewModel(application){
 private val database=AppDatabase.getDatabase(application)
 private val repository=PortfolioRepository(database)
 private val marketData=MarketDataRepository(application)
 private val marketRates=MarketRatesRepository()
 private val priceSyncMutex = kotlinx.coroutines.sync.Mutex()
 private val ratesCache=RatesCacheManager(application)
 private val _rates= kotlinx.coroutines.flow.MutableStateFlow(ratesCache.read())
 val rates:StateFlow<List<MarketRate>> = _rates
 private val _ratesSyncing = kotlinx.coroutines.flow.MutableStateFlow(false)
 val ratesSyncing: StateFlow<Boolean> = _ratesSyncing
 private var lastRatesSyncAt = 0L
 private suspend fun syncRates(force: Boolean = false) {
  val now = System.currentTimeMillis()
  if (!force && now - lastRatesSyncAt < 5 * 60_000L) return
  if (_ratesSyncing.value) return
  _ratesSyncing.value = true
  try {
   val fresh = marketRates.fetchRates().filter { it.value.isFinite() && it.value > 0.0 }
   if (fresh.isNotEmpty()) {
    ratesCache.write(fresh)
    _rates.value = fresh
    lastRatesSyncAt = System.currentTimeMillis()
   }
  } catch (_: Exception) {
   // Keep the last successful cached rates visible while offline/provider is unavailable.
  } finally {
   lastRatesSyncAt = System.currentTimeMillis()
   _ratesSyncing.value = false
  }
 }
 private val _priceSyncStatus = kotlinx.coroutines.flow.MutableStateFlow(PriceSyncStatus())
 val priceSyncStatus: StateFlow<PriceSyncStatus> = _priceSyncStatus
 private val _priceSnapshots=kotlinx.coroutines.flow.MutableStateFlow<List<AssetPriceSnapshotEntity>>(emptyList())
 val priceSnapshots:StateFlow<List<AssetPriceSnapshotEntity>> = _priceSnapshots
 private val _dailyPnlTry=kotlinx.coroutines.flow.MutableStateFlow<Double?>(null)
 val dailyPnlTry:StateFlow<Double?> = _dailyPnlTry
 private val _dailyPnlUsd=kotlinx.coroutines.flow.MutableStateFlow<Double?>(null)
 val dailyPnlUsd:StateFlow<Double?> = _dailyPnlUsd
 val assets:StateFlow<List<AssetEntity>> = repository.allAssets.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),emptyList())
 val trades:StateFlow<List<TradeEntity>> = repository.allTrades.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),emptyList())
 val tradeCount:StateFlow<Int> = repository.tradeCount.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),0)
 val dividends:StateFlow<List<DividendEntity>> = repository.allDividends.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),emptyList())
 val totalDividends:StateFlow<Double> = repository.totalNetDividends.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),0.0)
 val snapshots:StateFlow<List<PortfolioSnapshotEntity>> = repository.allSnapshots.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),emptyList())
 init {
  viewModelScope.launch {
   while (isActive) {
    val latestAssets = runCatching { database.assetDao().getAssetsOnce() }.getOrDefault(emptyList())
    val pricesChanged = syncAssetPrices(latestAssets)
    syncRates()
    val usdTry = _rates.value.firstOrNull { it.title.equals("Dolar / TL", true) }?.value
    runCatching { repository.recordDailySnapshot(usdTry) }
    if (pricesChanged || _priceSnapshots.value.isEmpty()) {
     runCatching { _priceSnapshots.value = database.assetPriceSnapshotDao().getAll() }
    }
    _dailyPnlTry.value = runCatching { repository.dailyProfitLoss("TRY") }.getOrNull()
    _dailyPnlUsd.value = runCatching { repository.dailyProfitLoss("USD") }.getOrNull()
    delay(60_000L)
   }
  }
 }
 private suspend fun syncAssetPrices(assets: List<AssetEntity>): Boolean {
  if (!priceSyncMutex.tryLock()) return false
  try {
  val automatic = assets.filter { !it.priceSource.equals("MANUAL", true) }
  if (automatic.isEmpty()) {
   _priceSyncStatus.value = PriceSyncStatus(message = "Otomatik fiyat kaynağı seçilmiş varlık yok", lastUpdatedAt = System.currentTimeMillis())
   return false
  }
  val quotes = runCatching { marketData.fetchQuotes(automatic) }.getOrElse { emptyMap() }
  var updated = 0
  var changedAny = false
  assets.forEach { asset ->
   val quote = quotes[asset.id] ?: return@forEach
   if (!quote.price.isFinite() || quote.price <= 0.0 || !quote.currency.equals(asset.currency, true)) return@forEach
   val previous = asset.lastPrice
   val threshold = maxOf(1e-8, kotlin.math.abs(previous ?: 0.0) * 1e-7)
   val changed = previous == null || kotlin.math.abs(quote.price - previous) > threshold
   val stale = System.currentTimeMillis() - (asset.priceUpdatedAt ?: 0L) > 5 * 60_000L
   if (changed || stale) {
    val saved = runCatching { repository.updatePrice(asset.id, quote.price, quote.updatedAt) }.isSuccess
    if (saved) { updated++; changedAny = true }
   }
  }
  val received = quotes.size.coerceAtMost(automatic.size)
  val sources = quotes.values.groupingBy { it.source }.eachCount()
    .entries.joinToString(" • ") { "${it.key}: ${it.value}" }
  val failed = (automatic.size - received).coerceAtLeast(0)
  val failedSymbols = automatic.filter { it.id !in quotes.keys }.take(6).joinToString(", ") { it.ticker }
  _priceSyncStatus.value = PriceSyncStatus(
   totalAutomatic = automatic.size, received = received, updated = updated, failed = failed,
   sources = sources, lastUpdatedAt = System.currentTimeMillis(),
   message = if (failed == 0) "Tüm otomatik fiyatlar alındı" else "$failed varlığın fiyatı alınamadı ($failedSymbols); önceki fiyatlar korundu"
  )
  return changedAny
  } finally {
   priceSyncMutex.unlock()
  }
 }
 fun refreshRates() { viewModelScope.launch { syncRates(force = true) } }
 fun refreshPrices() { viewModelScope.launch {
  val assets = runCatching { database.assetDao().getAssetsOnce() }.getOrDefault(emptyList())
  val changed = syncAssetPrices(assets)
  if (changed) runCatching { _priceSnapshots.value = database.assetPriceSnapshotDao().getAll() }
 } }
 fun addAsset(name:String,ticker:String,quantity:Double,costPrice:Double,category:String,broker:String,currency:String,priceSource:String,manualPrice:Double?,fee:Double=0.0,note:String="Alış işlemi"){viewModelScope.launch{runCatching{repository.recordBuy(name,ticker,quantity,costPrice,category=category,currency=currency,broker=broker,priceSource=priceSource,manualPrice=manualPrice,fee=fee,note=note)}}}
 fun buyAsset(asset:AssetEntity,quantity:Double,unitPrice:Double,fee:Double,note:String,onResult:(Result<Unit>)->Unit){
  viewModelScope.launch{
   onResult(runCatching{
    repository.recordBuy(
     name=asset.name,ticker=asset.ticker,quantity=quantity,unitPrice=unitPrice,
     category=asset.category,currency=asset.currency,fee=fee,broker=asset.broker,
     priceSource=asset.priceSource,manualPrice=if(asset.priceSource=="MANUAL") unitPrice else null,
     note=note.ifBlank { "Alış işlemi" }
    )
   })
  }
 }
 fun importHoldings(rows:List<ImportedHolding>,onResult:(Result<Pair<Int,Int>>)->Unit){viewModelScope.launch{onResult(runCatching{repository.importHoldings(rows)})}}
 fun restorePortfolio(backup:ImportedPortfolio,overwrite:Boolean,onResult:(Result<PortfolioRepository.RestoreResult>)->Unit){viewModelScope.launch{onResult(runCatching{repository.restorePortfolio(backup,overwrite)})}}
 fun classifyAsset(assetId:Long,category:String,broker:String,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.classifyAsset(assetId,category,broker)})}}
 fun addDividend(ticker:String,grossAmount:Double,taxPercent:Double,currency:String,note:String="",broker:String?=null){viewModelScope.launch{runCatching{repository.recordDividend(ticker,grossAmount,taxPercent,currency,note=note,broker=broker)}}}
 fun addCashFlow(assetId:Long,action:String,amount:Double,note:String,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.recordCashFlow(assetId,action,amount,note)})}}
 fun transferAsset(assetId:Long,destinationAccount:String,note:String,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.recordTransfer(assetId,destinationAccount,note)})}}
 fun sellAsset(assetId:Long,quantity:Double,unitPrice:Double,fee:Double,note:String="Satış işlemi",onResult:(Result<Unit>)->Unit){
  viewModelScope.launch{onResult(runCatching{repository.recordSell(assetId,quantity,unitPrice,fee,note)})}
 }
 fun updateAssetDetails(assetId:Long,name:String,ticker:String,category:String,broker:String,portfolioName:String,marketSymbol:String,notes:String,quantity:Double?,costPrice:Double?,currency:String,priceSource:String,manualPrice:Double?,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.updateAssetDetails(assetId,name,ticker,category,broker,portfolioName,marketSymbol,notes,quantity,costPrice,currency,priceSource,manualPrice)})}}
 fun editTrade(tradeId:Long,assetId:Long,action:String,quantity:Double,unitPrice:Double,fee:Double,note:String,executedAt:Long,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.editTrade(tradeId,assetId,action,quantity,unitPrice,fee,note,executedAt)})}}
 fun deleteTrade(tradeId:Long,onResult:(Result<Unit>)->Unit){viewModelScope.launch{onResult(runCatching{repository.deleteTrade(tradeId)})}}
 fun deleteAsset(asset:AssetEntity){viewModelScope.launch{repository.delete(asset)}}
}
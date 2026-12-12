package com.portfolio.app.ui.main

import android.content.Intent
import android.graphics.Typeface
import android.graphics.Color
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.portfolio.app.data.importer.ExcelImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column as ComposeColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card as ComposeCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme as ComposeMaterialTheme
import androidx.compose.material3.Surface as ComposeSurface
import androidx.compose.material3.Text as ComposeText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView
import com.portfolio.app.R
import com.portfolio.app.data.export.ExcelExporter
import com.portfolio.app.data.export.PdfExporter
import com.portfolio.app.data.local.AssetEntity
import com.portfolio.app.data.local.DividendEntity
import com.portfolio.app.data.local.TradeEntity
import com.portfolio.app.data.local.PortfolioSnapshotEntity
import com.portfolio.app.data.local.AssetPriceSnapshotEntity
import com.portfolio.app.data.remote.MarketRate
import com.portfolio.app.ui.main.PriceSyncStatus
import com.portfolio.app.databinding.ActivityMainBinding
import com.portfolio.app.ui.adapter.AssetAdapter
import com.portfolio.app.ui.dialog.AddAssetDialogFragment
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private lateinit var assetAdapter: AssetAdapter
    private lateinit var dashboardView: View
    private lateinit var bottomNavigation: BottomNavigationView
    private var analyticsContainer: LinearLayout? = null
    private var dividendsContainer: LinearLayout? = null
    private val analyticsSectionCards = mutableListOf<Pair<String, View>>()
    private var selectedAnalyticsSection = 0
    private var ratesContainer: LinearLayout? = null
    private var dashboardChartsContainer: LinearLayout? = null
    private val breakdownContainers = mutableMapOf<Int, LinearLayout>()
    private val pageViews = mutableMapOf<Int, View>()
    private val pageTexts = mutableMapOf<Int, TextView>()
    private val pageLists = mutableMapOf<Int, LinearLayout>()
    private val pageClockViews = mutableListOf<TextView>()
    private var currentAssets: List<AssetEntity> = emptyList()
    private var currentTrades: List<TradeEntity> = emptyList()
    private var currentDividends: List<DividendEntity> = emptyList()
    private var currentSnapshots: List<PortfolioSnapshotEntity> = emptyList()
    private var currentRates: List<MarketRate> = emptyList()
    private var ratesSyncing: Boolean = false
    private var currentPriceSyncStatus: PriceSyncStatus = PriceSyncStatus()
    private var priceSyncStatusView: TextView? = null
    private var currentPriceSnapshots: List<AssetPriceSnapshotEntity> = emptyList()
    private var tradeSearchQuery = ""
    private var tradeActionFilter = "Tümü"
    private var tradeCurrencyFilter = "Tümü"
    private var tradeDateFilter = "Tümü"
    private var assetSearchQuery = ""
    private var assetBrokerQuery = ""
    private var assetCategoryFilter = "Tümü"
    private var assetCurrencyFilter = "Tümü"
    private var assetPerformanceFilter = "Tümü"
    private var selectedSummaryCurrency = "TRY"
    private var dailyPnlTry: Double? = null
    private var dailyPnlUsd: Double? = null
    private var allocationSlices by mutableStateOf<List<com.portfolio.app.ui.chart.AllocationSlice>>(emptyList())
    private var allocationCategorySlices by mutableStateOf<List<com.portfolio.app.ui.chart.AllocationSlice>>(emptyList())
    private var allocationTotalLabel by mutableStateOf("—")
    private var allocationCurrencyCode by mutableStateOf("TRY")
    private val clockHandler = Handler(Looper.getMainLooper())
    private val analyticsRenderHandler = Handler(Looper.getMainLooper())
    private val analyticsRenderTask = Runnable { renderAnalyticsNow() }
    private val dashboardChartHandler = Handler(Looper.getMainLooper())
    private val dashboardChartTask = Runnable { renderDashboardChartsNow() }
    private val clockUpdate = object : Runnable {
        override fun run() {
            if (::binding.isInitialized) {
                val nowText = SimpleDateFormat("EEEE, dd MMMM yyyy • HH:mm:ss", Locale("tr", "TR")).format(Date())
                binding.tvCurrentDateTime.text = nowText
                pageClockViews.forEach { if (it.isShown) it.text = nowText }
                clockHandler.postDelayed(this, 1_000L)
            }
        }
    }

    private val createExcelDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? -> writeExcel(uri) }

    private val createPdfDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? -> writePdf(uri) }

    private val importExcelDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(::importExcel) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        dashboardView = binding.root.getChildAt(0)
        setupRecyclerView()
        setupNavigation()
        setupDashboardCharts()

        binding.fabAddAsset.visibility = View.GONE
        binding.btnTopAddAsset.setOnClickListener { showAddAssetDialog() }
        binding.btnTopSell.text = "İşlem Ekle"
        binding.btnTopSell.setOnClickListener { showAddTransactionDialog() }
        binding.btnCurrencyToggle.setOnClickListener { selectedSummaryCurrency = if (selectedSummaryCurrency == "TRY") "USD" else "TRY"; updateSummary() }
        binding.tvTopRatesStatus.setOnClickListener { viewModel.refreshRates() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.assets.collect { assets ->
                    currentAssets = assets
                    assetAdapter.submitList(assets)
                    updateSummary()
                    binding.tvAssetCount.text = getString(R.string.asset_count, assets.size)
                    binding.tvHoldingsCount.text = "${assets.size} kayıt"
                    binding.tvEmptyState.visibility = if (assets.isEmpty()) View.VISIBLE else View.GONE
                    updateDashboardAllocationChart()

                    updatePageContent()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.trades.collect { currentTrades = it; renderTrades(it, currentAssets); updateSummary(); updatePageContent() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.dividends.collect { currentDividends = it; updateSummary(); updatePageContent() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.snapshots.collect { currentSnapshots = it; updatePageContent() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.priceSnapshots.collect { currentPriceSnapshots = it; renderAnalytics() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.dailyPnlTry.collect { dailyPnlTry = it; updateSummary() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.dailyPnlUsd.collect { dailyPnlUsd = it; updateSummary() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.rates.collect { currentRates = it; updateSummary(); renderMarketRates(); renderTopRates(); if (pageViews[NAV_DIVIDENDS]?.visibility == View.VISIBLE) renderDividendRecordsPage() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.ratesSyncing.collect { syncing ->
                    ratesSyncing = syncing
                    renderTopRates()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.priceSyncStatus.collect { status ->
                    currentPriceSyncStatus = status
                    renderMarketRates()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        clockHandler.removeCallbacks(clockUpdate)
        clockUpdate.run()
    }

    override fun onStop() {
        clockHandler.removeCallbacks(clockUpdate)
        super.onStop()
    }

    private fun showAddAssetDialog() {
        AddAssetDialogFragment { name, ticker, quantity, costPrice, category, broker, currencyCode, priceSource, manualPrice ->
            viewModel.addAsset(name, ticker, quantity, costPrice, category, broker, currencyCode, priceSource, manualPrice)
        }.show(supportFragmentManager, "AddAssetDialog")
    }

    private fun launchExcelImport() {
        importExcelDocument.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
    }

    private fun importExcel(uri: Uri) {
        lifecycleScope.launch {
            try {
                val backup = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { ExcelImporter.readPortfolio(it) }
                        ?: error("Excel dosyası açılamadı.")
                }
                val tradeCounts = backup.trades.groupingBy { it.action }.eachCount()
                val preview = backup.assets.take(10).joinToString("\n") {
                    "${it.ticker} • ${formatNumber(it.quantity)} adet • ${currency(it.costPerUnit, it.currency)}"
                } + if (backup.assets.size > 10) "\n… ve ${backup.assets.size - 10} varlık daha" else ""
                val transactionSummary = "Alış: ${tradeCounts["BUY"] ?: 0} • Satış: ${tradeCounts["SELL"] ?: 0} • Para girişi: ${tradeCounts["CASH_IN"] ?: 0} • Para çıkışı: ${tradeCounts["CASH_OUT"] ?: 0} • Transfer: ${tradeCounts["TRANSFER"] ?: 0} • Temettü: ${tradeCounts["DIVIDEND"] ?: 0}"
                androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Excel yedeği doğrulandı")
                    .setMessage(
                        "${backup.assets.size} varlık ve ${backup.trades.size} işlem bulundu.\n$transactionSummary\n\n" +
                            "Örnek varlıklar:\n$preview\n\n" +
                            "Birleştir: mevcut varlıkları korur ve mükerrer olmayan işlem geçmişini ekler. Mevcut varlıklara ait içe aktarılan işlemler geçmiş kaydı olarak saklanır; bakiyeye yeniden uygulanmaz.\n\n" +
                            "Tamamen değiştir: mevcut portföy ve geçmiş kayıtlarını Excel yedeğiyle değiştirir."
                    )
                    .setNegativeButton("Vazgeç", null)
                    .setNeutralButton("Birleştir") { _, _ -> runPortfolioRestore(backup, overwrite = false) }
                    .setPositiveButton("Tamamen değiştir") { _, _ ->
                        androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                            .setTitle("Mevcut portföy silinecek")
                            .setMessage("Mevcut varlıklar, işlemler, temettüler ve grafik geçmişi silinerek Excel yedeği yüklenecek. Bu işlem geri alınamaz. Devam edilsin mi?")
                            .setNegativeButton("İptal", null)
                            .setPositiveButton("Evet, yedeği yükle") { _, _ -> runPortfolioRestore(backup, overwrite = true) }
                            .show()
                    }
                    .show()
            } catch (error: Exception) {
                Toast.makeText(this@MainActivity, "Excel okunamadı: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun runPortfolioRestore(backup: com.portfolio.app.data.importer.ImportedPortfolio, overwrite: Boolean) {
        viewModel.restorePortfolio(backup, overwrite) { result ->
            runOnUiThread {
                result.onSuccess { summary ->
                    val mode = if (overwrite) "Yedek geri yüklendi" else "Yedek birleştirildi"
                    Toast.makeText(
                        this@MainActivity,
                        "$mode: ${summary.assetsAdded} varlık, ${summary.tradesAdded} işlem eklendi; " +
                            "${summary.assetsSkipped} varlık ve ${summary.tradesSkipped} işlem atlandı.",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { error ->
                    Toast.makeText(this@MainActivity, "Geri yükleme başarısız; veritabanı değişmedi: ${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun setupNavigation() {
        val root = binding.root
        val pages = listOf(NAV_ASSETS, NAV_TRADES, NAV_DIVIDENDS, NAV_ANALYTICS, NAV_EXPORT, NAV_MORE, NAV_CATEGORIES, NAV_BROKERS, NAV_IMPORT, NAV_BIST, NAV_CRYPTO, NAV_RATES)
        pages.forEach { id ->
            val page = ScrollView(this).apply {
                visibility = View.GONE
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_navy))
                isFillViewport = true
                clipToPadding = false
                setPadding(dp(20), dp(24), dp(20), dp(24))
            }
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val title = TextView(this).apply {
                text = pageTitle(id)
                textSize = 25f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            }
            val body = TextView(this).apply {
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(18), 0, dp(18))
                setLineSpacing(dp(5).toFloat(), 1f)
            }
            if (id in listOf(NAV_DIVIDENDS, NAV_EXPORT, NAV_CATEGORIES, NAV_BROKERS, NAV_IMPORT, NAV_BIST, NAV_CRYPTO, NAV_RATES)) {
                content.addView(Button(this).apply {
                    text = "‹ Daha"
                    setOnClickListener { showPage(NAV_MORE) }
                })
            }
            if (id == NAV_ASSETS || id == NAV_TRADES) {
                val shortcuts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                shortcuts.addView(actionButton("Portföy", R.color.portfolio_blue) { showPage(NAV_ASSETS) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
                shortcuts.addView(actionButton("İşlemler", R.color.portfolio_orange) { showPage(NAV_TRADES) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) })
                content.addView(shortcuts)
            }
            content.addView(title)
            val pageClock = TextView(this).apply {
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(8), 0, dp(8))
            }
            pageClockViews += pageClock
            content.addView(pageClock)
            content.addView(body)
            if (id == NAV_DIVIDENDS) {
                body.visibility = View.GONE
                dividendsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                content.addView(dividendsContainer)
            }
            if (id == NAV_ASSETS) content.addView(actionButton("Yeni varlık / alış ekle", R.color.portfolio_green) { showAddAssetDialog() })
            if (id == NAV_TRADES) {
                content.addView(actionButton("İşlem Ekle", R.color.portfolio_green) { showAddTransactionDialog() })
            }
            if (id == NAV_TRADES) {
                val search = android.widget.EditText(this).apply {
                    hint = "Sembol, varlık adı veya not ara"; setSingleLine(true)
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                    setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { tradeSearchQuery = s?.toString().orEmpty(); renderTradeManagement() }
                        override fun afterTextChanged(s: android.text.Editable?) = Unit
                    })
                }
                content.addView(search)
                val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                fun addFilter(items: List<String>, onSelect: (String) -> Unit) {
                    val spinner = android.widget.Spinner(this@MainActivity).apply {
                        adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
                        onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { onSelect(items[position]); renderTradeManagement() }
                        }
                    }
                    filters.addView(spinner, LinearLayout.LayoutParams(0, dp(48), 1f))
                }
                addFilter(listOf("Tümü", "Alış", "Satış", "Para Girişi", "Para Çıkışı", "Transfer", "Temettü")) { tradeActionFilter = it }
                addFilter(listOf("Tümü", "TRY", "USD")) { tradeCurrencyFilter = it }
                addFilter(listOf("Tümü", "7 gün", "30 gün", "90 gün", "Bu yıl")) { tradeDateFilter = it }
                content.addView(filters)
            }
            if (id == NAV_ASSETS) {
                val search = android.widget.EditText(this).apply {
                    hint = "Sembol veya varlık adı ara"
                    setSingleLine(true)
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                    setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            assetSearchQuery = s?.toString().orEmpty()
                            renderAssetManagement()
                        }
                        override fun afterTextChanged(s: android.text.Editable?) = Unit
                    })
                }
                content.addView(search)
                val brokerSearch = android.widget.EditText(this).apply {
                    hint = "Aracı kurum / hesap filtrele"
                    setSingleLine(true)
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                    setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            assetBrokerQuery = s?.toString().orEmpty()
                            renderAssetManagement()
                        }
                        override fun afterTextChanged(s: android.text.Editable?) = Unit
                    })
                }
                content.addView(brokerSearch)
                fun addAssetFilter(items: List<String>, onSelect: (String) -> Unit, parent: LinearLayout) {
                    val spinner = android.widget.Spinner(this@MainActivity).apply {
                        adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
                        onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                                onSelect(items[position])
                                renderAssetManagement()
                            }
                        }
                    }
                    parent.addView(spinner, LinearLayout.LayoutParams(0, dp(46), 1f))
                }
                val firstFilterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                addAssetFilter(
                    listOf("Tümü", "Hisse (BIST)", "Amerikan Borsaları", "Yatırım Fonu", "Kripto", "Döviz", "Altın", "Emtia", "Tahvil / Bono", "Banka", "Nakit", "Diğer"),
                    { assetCategoryFilter = it }, firstFilterRow
                )
                addAssetFilter(listOf("Tümü", "TRY", "USD", "USDT", "EUR", "GBP", "JPY", "RUB"), { assetCurrencyFilter = it }, firstFilterRow)
                content.addView(firstFilterRow)
                val secondFilterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                addAssetFilter(listOf("Tümü", "Kârda", "Zararda", "Fiyatı yok", "Sıfır bakiye"), { assetPerformanceFilter = it }, secondFilterRow)
                content.addView(secondFilterRow)
            }
            if (id == NAV_ASSETS || id == NAV_TRADES || id == NAV_BIST || id == NAV_CRYPTO) {
                val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                content.addView(list)
                pageLists[id] = list
            }
            if (id == NAV_MORE) {
                content.addView(TextView(this).apply { text = "PİYASALAR"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green)); setPadding(0, dp(12), 0, dp(8)) })
                content.addView(actionButton("Borsa • BIST ve Amerikan hisseleri", R.color.portfolio_blue) { showPage(NAV_BIST) })
                content.addView(actionButton("Kripto varlıklar", R.color.portfolio_purple) { showPage(NAV_CRYPTO) })
                content.addView(actionButton("Güncel kurlar • Döviz, Altın, Gümüş", R.color.portfolio_green) { showPage(NAV_RATES) })
                content.addView(TextView(this).apply { text = "PORTFÖY ARAÇLARI"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green)); setPadding(0, dp(12), 0, dp(8)) })
                content.addView(actionButton("Kategori dağılımı", R.color.portfolio_blue) { showPage(NAV_CATEGORIES) })
                content.addView(actionButton("Mevcut varlıkları sınıflandır", R.color.portfolio_orange) { showClassificationDialog() })
                content.addView(actionButton("Aracı kurumlar", R.color.portfolio_purple) { showPage(NAV_BROKERS) })
                content.addView(actionButton("Temettü kayıtları", R.color.portfolio_green) { showPage(NAV_DIVIDENDS) })
                content.addView(actionButton("Excel raporu / dışa aktar", R.color.portfolio_orange) { showPage(NAV_EXPORT) })
                content.addView(actionButton("Excel'den içe aktar", R.color.portfolio_blue) { showPage(NAV_IMPORT); launchExcelImport() })
            }
            if (id == NAV_CATEGORIES || id == NAV_BROKERS) {
                val charts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                content.addView(charts)
                breakdownContainers[id] = charts
            }
            if (id == NAV_IMPORT) {
                content.addView(actionButton("Excel dosyası seç (.xlsx)", R.color.portfolio_green) { launchExcelImport() })
            }
            if (id == NAV_BIST || id == NAV_CRYPTO) {
                content.addView(actionButton("Varlık ekle", R.color.portfolio_green) { showAddAssetDialog() })
            }
            if (id == NAV_RATES) {
                content.addView(TextView(this).apply {
                    text = "COINGECKO API (İSTEĞE BAĞLI)"
                    textSize = 11f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green))
                    setPadding(0, dp(10), 0, dp(5))
                })
                val coinGeckoKeyInput = android.widget.EditText(this).apply {
                    hint = "CoinGecko Demo API anahtarı"
                    setSingleLine(true)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    setText(getSharedPreferences("market_data_settings", MODE_PRIVATE).getString("coingecko_demo_api_key", "").orEmpty())
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                    setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                content.addView(coinGeckoKeyInput)
                content.addView(actionButton("CoinGecko anahtarını kaydet", R.color.portfolio_blue) {
                    val key = coinGeckoKeyInput.text?.toString()?.trim().orEmpty()
                    getSharedPreferences("market_data_settings", MODE_PRIVATE).edit()
                        .putString("coingecko_demo_api_key", key).apply()
                    Toast.makeText(this, if (key.isBlank()) "CoinGecko anahtarı temizlendi; Binance yedeği kullanılabilir." else "CoinGecko anahtarı cihaza kaydedildi. Şimdi fiyatları yenileyin.", Toast.LENGTH_LONG).show()
                })
                content.addView(TextView(this).apply {
                    text = "Anahtar yalnızca bu cihazdaki uygulama ayarlarında saklanır; GitHub deposuna eklenmez. Boş bırakılırsa CoinGecko herkese açık erişimi ve Binance yedeği kullanılır."
                    textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(0, dp(5), 0, dp(10))
                })
                content.addView(actionButton("Kurları yenile", R.color.portfolio_green) { viewModel.refreshRates() })
                content.addView(actionButton("Varlık fiyatlarını şimdi güncelle", R.color.portfolio_blue) { viewModel.refreshPrices() })
                val syncStatusView = TextView(this).apply {
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(0, dp(10), 0, dp(12))
                }
                priceSyncStatusView = syncStatusView
                content.addView(syncStatusView)
                val rates = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                content.addView(rates)
                ratesContainer = rates
            }
            if (id == NAV_ANALYTICS) {
                val chartColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                content.addView(chartColumn)
                analyticsContainer = chartColumn
            }
            if (id == NAV_EXPORT) {
                content.addView(actionButton("Excel yedeği oluştur (.xlsx)", R.color.portfolio_green) {
                    createExcelDocument.launch("PortfolioPro_Yedek.xlsx")
                })
                content.addView(actionButton("PDF portföy raporu oluştur (.pdf)", R.color.portfolio_orange) {
                    createPdfDocument.launch("PortfolioPro_Rapor.pdf")
                })
                content.addView(actionButton("Excel dosyasından içe aktar", R.color.portfolio_blue) {
                    launchExcelImport()
                })
            }
            page.addView(content)
            root.addView(page, CoordinatorLayout.LayoutParams(
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
                CoordinatorLayout.LayoutParams.MATCH_PARENT
            ).apply { gravity = Gravity.TOP; bottomMargin = dp(76) })
            pageViews[id] = page
            pageTexts[id] = body
        }

        bottomNavigation = BottomNavigationView(this).apply {
            labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
            menu.add(0, NAV_HOME, 0, "Özet").setIcon(android.R.drawable.ic_menu_view)
            menu.add(0, NAV_ASSETS, 1, "Portföy").setIcon(android.R.drawable.ic_menu_agenda)
            menu.add(0, NAV_TRADES, 2, "İşlemler").setIcon(android.R.drawable.ic_menu_sort_by_size)
            menu.add(0, NAV_ANALYTICS, 3, "Analiz").setIcon(android.R.drawable.ic_menu_gallery)
            menu.add(0, NAV_MORE, 4, "Daha").setIcon(android.R.drawable.ic_menu_more)
            setOnItemSelectedListener { item ->
                showPage(item.itemId)
                true
            }
        }
        root.addView(bottomNavigation, CoordinatorLayout.LayoutParams(
            CoordinatorLayout.LayoutParams.MATCH_PARENT, dp(76)
        ).apply { gravity = Gravity.BOTTOM })
        (binding.fabAddAsset.layoutParams as? CoordinatorLayout.LayoutParams)?.let { params ->
            params.bottomMargin = dp(90)
            binding.fabAddAsset.layoutParams = params
        }
        bottomNavigation.selectedItemId = NAV_HOME
        updatePageContent()
    }

    private fun showPage(id: Int) {
        dashboardView.visibility = if (id == NAV_HOME) View.VISIBLE else View.GONE
        pageViews.forEach { (pageId, view) -> view.visibility = if (pageId == id) View.VISIBLE else View.GONE }
        if (id == NAV_HOME) renderDashboardCharts()
        val selectedNavId = if (id in listOf(NAV_DIVIDENDS, NAV_EXPORT, NAV_CATEGORIES, NAV_BROKERS, NAV_IMPORT, NAV_BIST, NAV_CRYPTO, NAV_RATES)) NAV_MORE else id
        bottomNavigation.menu.findItem(selectedNavId)?.isChecked = true
        binding.fabAddAsset.visibility = View.GONE
        updatePageContent()
    }

    private fun updatePageContent() {
        if (!::dashboardView.isInitialized) return
        if (dashboardView.visibility == View.VISIBLE) {
            renderDashboardCharts()
            return
        }
        val visiblePage = pageViews.entries.firstOrNull { it.value.visibility == View.VISIBLE }?.key ?: return
        when (visiblePage) {
            NAV_ASSETS -> renderAssetManagement()
            NAV_TRADES -> renderTradeManagement()
            NAV_DIVIDENDS -> renderDividendRecordsPage()
            NAV_ANALYTICS -> renderAnalytics()
            NAV_BIST -> renderMarketAssets(NAV_BIST)
            NAV_CRYPTO -> renderMarketAssets(NAV_CRYPTO)
            NAV_RATES -> renderMarketRates()
            NAV_CATEGORIES, NAV_BROKERS -> renderBreakdownPages()
            NAV_IMPORT -> pageTexts[NAV_IMPORT]?.text =
                "Excel çalışma kitabında Varlıklar ve İşlemler sayfaları bulunmalıdır. Varlıklar sayfası id, name, symbol, category, account, quantity, unit_price, currency ve cost_per_unit alanlarını; İşlemler sayfası işlem türü, miktar, birim fiyat, tarih, applied ve gerçekleşen kâr/zarar alanlarını kullanır. Alış, satış, para girişi, para çıkışı, transfer ve temettü geçmişi birlikte geri yüklenir. Birleştirme mevcut varlıkları korur; tam değiştirme mevcut portföyü yedek dosyayla değiştirir."
            NAV_MORE -> pageTexts[NAV_MORE]?.text =
                "Kategori ve aracı kurum dağılımlarını inceleyin; temettü kayıtlarına ulaşın veya Excel dosyalarını içe/dışa aktarın."
            NAV_EXPORT -> pageTexts[NAV_EXPORT]?.text =
                "Excel yedeği, içe aktarma ile uyumlu iki sayfa (Varlıklar ve İşlemler), filtrelenebilir başlıklar ve sabit başlık satırı içerir. PDF raporu portföy özetini, varlıkları ve işlem/temettü geçmişini çok sayfalı A4 biçiminde dışa aktarır."
        }
    }

    private fun renderDividendRecordsPage() {
        val container = dividendsContainer ?: return
        container.removeAllViews()
        val records = currentDividends.sortedByDescending { it.paymentDate }
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ComposeMaterialTheme {
                    DividendRecordsContent(records)
                }
            }
        }
        container.addView(composeView, LinearLayout.LayoutParams(-1, -2))
    }

    @Composable
    private fun DividendRecordsContent(dividends: List<DividendEntity>) {
        val grouped = dividends.groupBy { it.currency.uppercase(Locale.ROOT) }.toSortedMap()
        ComposeColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ComposeCard(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFF131A2A))) {
                ComposeColumn(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ComposeText("TOPLAM TEMETTÜ", color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    if (grouped.isEmpty()) {
                        ComposeText("0,00 TRY", color = ComposeColor(0xFF10B981), style = ComposeMaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        ComposeText("Henüz temettü kaydı bulunmuyor.", color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.bodySmall)
                    } else {
                        grouped.forEach { (code, items) ->
                            val gross = items.sumOf { it.grossAmount }
                            val tax = items.sumOf { it.withholdingTax }
                            val net = items.sumOf { it.netAmount }
                            ComposeColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ComposeText("TOPLAM ÖZET • $code", color = ComposeColor(0xFF10B981), style = ComposeMaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                SummaryAmountRow("Brüt temettü", currency(gross, code), ComposeColor(0xFFE5EAF3), convertedTry = if (code == "USD") convertCurrency(gross, code, "TRY")?.let { "≈ " + currency(it, "TRY") } else null)
                                SummaryAmountRow("Stopaj", currency(tax, code), ComposeColor(0xFFEF4444), convertedTry = if (code == "USD") convertCurrency(tax, code, "TRY")?.let { "≈ " + currency(it, "TRY") } else null)
                                SummaryAmountRow("Net temettü", currency(net, code), ComposeColor(0xFF10B981), true, if (code == "USD") convertCurrency(net, code, "TRY")?.let { "≈ " + currency(it, "TRY") } else null)
                            }
                            if (code != grouped.keys.last()) ComposeSurface(color = ComposeColor(0x334C78A8), modifier = Modifier.fillMaxWidth().height(1.dp)) {}
                        }
                    }
                    ComposeText("${dividends.size} ödeme kaydı • USD tutarlarının TRY karşılığı güncel Dolar/TL kuruyla hesaplanır", color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.bodySmall)
                }
            }
            ComposeCard(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFF131A2A))) {
                ComposeColumn(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    ComposeText("Temettü geçmişi", color = ComposeColor(0xFFE5EAF3), style = ComposeMaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        TableCell("TARİH", 0.78f, true)
                        TableCell("VARLIK", 1.15f, true)
                        TableCell("MİKTAR", 0.85f, true, true)
                        TableCell("NET", 1.05f, true, true)
                    }
                    ComposeSurface(color = ComposeColor(0x334C78A8), modifier = Modifier.fillMaxWidth().height(1.dp)) {}
                    if (dividends.isEmpty()) {
                        ComposeText("Henüz temettü kaydı bulunmuyor.", color = ComposeColor(0xFF9AA9C2), modifier = Modifier.padding(vertical = 14.dp))
                    } else {
                        dividends.forEach { item ->
                            val date = SimpleDateFormat("dd.MM.yy", Locale("tr", "TR")).format(Date(item.paymentDate))
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                                TableCell(date, 0.78f)
                                ComposeColumn(modifier = Modifier.weight(1.15f)) {
                                    ComposeText(item.ticker.ifBlank { "Varlık #${item.assetId}" }, color = ComposeColor(0xFFE5EAF3), style = ComposeMaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    ComposeText("Brüt ${currency(item.grossAmount, item.currency)}", color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.labelSmall)
                                    ComposeText("Stopaj ${currency(item.withholdingTax, item.currency)}", color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.labelSmall)
                                }
                                TableCell(formatNumber(item.quantityAtPayment), 0.85f, false, true)
                                TableCell(currency(item.netAmount, item.currency), 1.05f, false, true)
                            }
                            ComposeSurface(color = ComposeColor(0x223F5878), modifier = Modifier.fillMaxWidth().height(1.dp)) {}
                        }
                    }
                }
            }
        }
    }
    @Composable
    private fun SummaryAmountRow(label: String, amount: String, color: ComposeColor, emphasize: Boolean = false, convertedTry: String? = null) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ComposeText(label, color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.bodyMedium)
            ComposeColumn(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                ComposeText(amount, color = color, style = ComposeMaterialTheme.typography.bodyMedium, fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium)
                if (convertedTry != null) ComposeText(convertedTry, color = ComposeColor(0xFF9AA9C2), style = ComposeMaterialTheme.typography.labelSmall)
            }
        }
    }

    @Composable
    private fun RowScope.TableCell(value: String, weight: Float, header: Boolean = false, end: Boolean = false) {
        ComposeText(
            text = value,
            modifier = Modifier.weight(weight),
            color = if (header) ComposeColor(0xFF10B981) else ComposeColor(0xFFE5EAF3),
            style = if (header) ComposeMaterialTheme.typography.labelSmall else ComposeMaterialTheme.typography.bodySmall,
            fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start
        )
    }

    private fun addDividendRecordsTable(
        container: LinearLayout,
        dividends: List<DividendEntity>,
        limit: Int?,
        title: String
    ) {
        val sorted = dividends.sortedByDescending { it.paymentDate }
        val rows = if (limit == null) sorted else sorted.take(limit)
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
            strokeWidth = dp(1)
            setStrokeColor(ColorStateList.valueOf(0x334C78A8))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(12), dp(13), dp(12))
        }
        body.addView(TextView(this).apply {
            text = title
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            setPadding(0, 0, 0, dp(8))
        })
        fun addCells(parent: LinearLayout, date: String, asset: String, net: String, detail: String, header: Boolean = false) {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(if (header) 7 else 9), 0, dp(if (header) 7 else 9))
            }
            fun cell(value: String, weight: Float, align: Int = Gravity.START) {
                row.addView(TextView(this@MainActivity).apply {
                    text = value
                    textSize = if (header) 10f else 12f
                    gravity = align or Gravity.CENTER_VERTICAL
                    maxLines = if (header) 1 else 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    typeface = if (header) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(ContextCompat.getColor(this@MainActivity,
                        if (header) R.color.portfolio_green else R.color.portfolio_text))
                }, LinearLayout.LayoutParams(0, -2, weight))
            }
            cell(date, .82f)
            cell(if (header) asset else "$asset\n$detail", 1.35f)
            cell(net, 1.05f, Gravity.END)
            parent.addView(row)
            if (!header) parent.addView(View(this@MainActivity).apply {
                setBackgroundColor(0x223F5878)
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            })
        }
        addCells(body, "TARİH", "VARLIK", "NET", "", true)
        if (rows.isEmpty()) {
            body.addView(TextView(this).apply {
                text = "Henüz temettü kaydı bulunmuyor."
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(12), 0, dp(8))
            })
        } else rows.forEach { dividend ->
            val date = SimpleDateFormat("dd.MM.yy", Locale("tr", "TR")).format(Date(dividend.paymentDate))
            val detail = "Brüt ${currency(dividend.grossAmount, dividend.currency)} • Stopaj ${currency(dividend.withholdingTax, dividend.currency)}"
            addCells(body, date, dividend.ticker.ifBlank { "Varlık #${dividend.assetId}" },
                currency(dividend.netAmount, dividend.currency), detail)
        }
        if (limit != null && sorted.size > rows.size) {
            body.addView(TextView(this).apply {
                text = "Tüm kayıtları görmek için Temettüler sayfasını açın"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green))
                setPadding(0, dp(9), 0, dp(2))
                setOnClickListener { showPage(NAV_DIVIDENDS) }
            })
        }
        card.addView(body)
        container.addView(card)
    }
    private fun fxRateToTry(currencyCode: String): Double? {
        return when (currencyCode.uppercase(Locale.ROOT)) {
            "TRY" -> 1.0
            "USD", "USDT" -> currentRates.firstOrNull { it.title.equals("Dolar / TL", true) }?.value
            "EUR" -> currentRates.firstOrNull { it.title.equals("Euro / TL", true) }?.value
            "JPY" -> currentRates.firstOrNull { it.title.equals("Japon Yeni / TL", true) }?.value
            "RUB" -> currentRates.firstOrNull { it.title.equals("Rus Rublesi / TL", true) }?.value
            "GBP" -> currentRates.firstOrNull { it.title.equals("Sterlin / TL", true) }?.value
            else -> null
        }?.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun convertCurrency(amount: Double, source: String, target: String): Double? {
        val from = if (source.equals("USDT", true)) "USD" else source.uppercase(Locale.ROOT)
        val to = if (target.equals("USDT", true)) "USD" else target.uppercase(Locale.ROOT)
        if (from == to) return amount
        val sourceTry = fxRateToTry(from) ?: return null
        val targetTry = fxRateToTry(to) ?: return null
        return amount * sourceTry / targetTry
    }

    private fun updateSummary() {
        val displayCurrency = selectedSummaryCurrency
        fun sumConverted(rows: List<Pair<Double, String>>): Double? {
            var total = 0.0
            rows.forEach { (amount, code) ->
                val converted = convertCurrency(amount, code, displayCurrency) ?: return null
                total += converted
            }
            return total
        }

        val marketValue = sumConverted(currentAssets.map {
            it.quantity * (it.lastPrice ?: it.costPrice) to it.currency
        })
        val pnlRows = mutableListOf<Pair<Double, String>>()
        currentAssets.forEach { pnlRows += (it.quantity * ((it.lastPrice ?: it.costPrice) - it.costPrice)) to it.currency }
        currentTrades.filter { it.action == "SELL" }.forEach { pnlRows += it.realizedProfit to it.currency }
        currentDividends.forEach { pnlRows += it.netAmount to it.currency }
        val pnl = sumConverted(pnlRows)

        val capitalRows = mutableListOf<Pair<Double, String>>()
        currentAssets.forEach { capitalRows += (it.openingQuantity * it.openingCostPrice) to it.currency }
        currentTrades.filter { it.action == "BUY" }.forEach { capitalRows += (it.quantity * it.unitPrice + it.fee) to it.currency }
        val capital = sumConverted(capitalRows)
        val percent = if (pnl != null && capital != null && capital > 0.0) pnl / capital * 100.0 else null

        binding.btnCurrencyToggle.text = if (displayCurrency == "TRY") "₺" else "\$"
        binding.btnCurrencyToggle.contentDescription = if (displayCurrency == "TRY") "Dolar görünümüne geç" else "Türk lirası görünümüne geç"
        binding.tvTotalValue.text = marketValue?.let { currency(it, displayCurrency) } ?: "Gerekli döviz kuru bekleniyor"
        binding.tvTotalProfitLoss.text = pnl?.let { currency(it, displayCurrency) } ?: "Gerekli döviz kuru bekleniyor"
        binding.tvTotalProfitLossPercent.text = percent?.let { String.format(Locale("tr", "TR"), "%+.2f%% toplam getiri", it) } ?: "Getiri yüzdesi hesaplanamıyor"
        binding.tvTotalProfitLoss.setTextColor(ContextCompat.getColor(this, if ((pnl ?: 0.0) < 0.0) R.color.portfolio_orange else R.color.portfolio_green))
        binding.tvTotalProfitLossPercent.setTextColor(ContextCompat.getColor(this, if ((percent ?: 0.0) < 0.0) R.color.portfolio_orange else R.color.portfolio_green))

        val todayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val active = currentAssets.filter { it.quantity > 0.0 }
        val snapshotsByAsset = currentPriceSnapshots.groupBy { it.assetId }
        val dailyComparisons = active.mapNotNull { asset ->
            val previous = snapshotsByAsset[asset.id].orEmpty().asSequence()
                .filter { it.snapshotDate < todayStart }.maxByOrNull { it.snapshotDate }
                ?: return@mapNotNull null
            val price = asset.lastPrice ?: return@mapNotNull null
            val change = convertCurrency((price - previous.price) * asset.quantity, asset.currency, displayCurrency)
                ?: return@mapNotNull null
            val previousValue = convertCurrency(previous.price * asset.quantity, asset.currency, displayCurrency)
                ?: return@mapNotNull null
            if (!change.isFinite() || !previousValue.isFinite() || previousValue <= 0.0) null
            else change to previousValue
        }
        val todayDividends = sumConverted(currentDividends.filter { it.paymentDate >= todayStart }
            .map { it.netAmount to it.currency }) ?: 0.0
        // A missing history row for one manual/offline holding must not hide valid daily moves
        // from every other holding. The displayed coverage makes partial results explicit.
        val dailyFromSnapshots = dailyComparisons.takeIf { it.isNotEmpty() }?.sumOf { it.first }
        val previousValueFromSnapshots = dailyComparisons.takeIf { it.isNotEmpty() }?.sumOf { it.second }

        val legacyCurrenciesOnly = active.all {
            it.currency.equals("TRY", true) || it.currency.equals("USD", true) || it.currency.equals("USDT", true)
        }
        val hasTry = active.any { it.currency.equals("TRY", true) }
        val hasUsd = active.any { it.currency.equals("USD", true) || it.currency.equals("USDT", true) }
        val legacyDaily = if (legacyCurrenciesOnly) {
            val parts = mutableListOf<Pair<Double, String>>()
            if (hasTry) dailyPnlTry?.let { parts += it to "TRY" }
            if (hasUsd) dailyPnlUsd?.let { parts += it to "USD" }
            if (parts.isNotEmpty()) sumConverted(parts) else null
        } else null
        val dailyBase = dailyFromSnapshots ?: legacyDaily
        val daily = dailyBase?.plus(todayDividends) ?: todayDividends.takeIf { it > 0.0 }
        val dailyPercent = when {
            dailyFromSnapshots != null && (previousValueFromSnapshots ?: 0.0) > 0.0 ->
                (daily ?: 0.0) / previousValueFromSnapshots!! * 100.0
            legacyDaily != null && (marketValue ?: 0.0) - (daily ?: 0.0) > 0.0 ->
                (daily ?: 0.0) / ((marketValue ?: 0.0) - (daily ?: 0.0)) * 100.0
            else -> null
        }
        val dailyCoverage = if (dailyFromSnapshots != null) " • ${dailyComparisons.size}/${active.size} varlık" else if (legacyDaily != null) " • geçmiş kaydı bulunan varlıklar" else ""
        val dailyPercentLabel = dailyPercent?.let { String.format(Locale("tr", "TR"), " (%+.2f%%)", it) } ?: ""
        binding.tvDailyProfitLoss.text = daily?.let { currency(it, displayCurrency) + dailyPercentLabel + dailyCoverage }
            ?: "Önceki güne ait fiyat kaydı henüz yok"
        binding.tvDailyProfitLoss.setTextColor(ContextCompat.getColor(this, if ((daily ?: 0.0) < 0.0) R.color.portfolio_orange else R.color.portfolio_text))
        binding.tvHeaderTitle.contentDescription = "Toplam portföy piyasa değeri: " + binding.tvTotalValue.text + ". Kâr zarar: " + binding.tvTotalProfitLoss.text + ". Getiri: " + binding.tvTotalProfitLossPercent.text
        updateDashboardAllocationChart()
        if (dashboardView.visibility == View.VISIBLE) renderDashboardCharts()
    }

    private fun setupDashboardCharts() {
        val scroll = dashboardView as? androidx.core.widget.NestedScrollView
        val content = scroll?.getChildAt(0) as? LinearLayout ?: return
        val charts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(16))
        }
        content.addView(charts)
        dashboardChartsContainer = charts
        binding.portfolioChart.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ComposeMaterialTheme {
                    com.portfolio.app.ui.chart.PortfolioAllocationChart(
                        slices = allocationSlices,
                        categorySlices = allocationCategorySlices,
                        totalLabel = allocationTotalLabel,
                        currencyCode = allocationCurrencyCode
                    )
                }
            }
        }
        renderDashboardCharts()
    }

    private fun updateDashboardAllocationChart() {
        val active = currentAssets.filter { it.quantity > 0.0 }
        val converted = active.mapNotNull { asset ->
            val native = asset.quantity * (asset.lastPrice ?: asset.costPrice)
            convertCurrency(native, asset.currency, selectedSummaryCurrency)?.let { asset to it }
        }
        val complete = converted.size == active.size && converted.isNotEmpty()
        if (!complete) {
            allocationSlices = emptyList()
            allocationCategorySlices = emptyList()
            allocationTotalLabel = "Kur bekleniyor"
            allocationCurrencyCode = selectedSummaryCurrency
            binding.tvChartEmpty.visibility = View.VISIBLE
            binding.tvChartEmpty.text = if (active.isEmpty()) "Henüz portföy varlığı yok" else "Eksik döviz kuru nedeniyle dağılım hesaplanamıyor"
            return
        }
        val total = converted.sumOf { it.second }
        if (total <= 0.0) {
            allocationSlices = emptyList()
            allocationCategorySlices = emptyList()
            allocationTotalLabel = "—"
            binding.tvChartEmpty.visibility = View.VISIBLE
            binding.tvChartEmpty.text = "Dağılım için pozitif piyasa değeri bulunamadı"
            return
        }
        val sorted = converted.sortedByDescending { it.second }
        val top = sorted.take(5)
        val remainder = sorted.drop(5).sumOf { it.second }
        val assets = top.map { (asset, value) ->
            val duplicateTicker = active.count { it.ticker.equals(asset.ticker, true) } > 1
            val label = if (duplicateTicker) "${asset.ticker} • ${asset.broker}" else asset.ticker
            com.portfolio.app.ui.chart.AllocationSlice(label, value, value / total * 100.0)
        }.toMutableList()
        if (remainder > 0.0) assets += com.portfolio.app.ui.chart.AllocationSlice("Diğer", remainder, remainder / total * 100.0)
        val categoryValues = converted.groupBy { categoryLabel(it.first.category) }
            .map { (label, rows) -> label to rows.sumOf { it.second } }
            .sortedByDescending { it.second }
        val categories = categoryValues.take(5).map { (label, value) ->
            com.portfolio.app.ui.chart.AllocationSlice(label, value, value / total * 100.0)
        }.toMutableList()
        val otherCategories = categoryValues.drop(5).sumOf { it.second }
        if (otherCategories > 0.0) {
            categories += com.portfolio.app.ui.chart.AllocationSlice("Diğer kategoriler", otherCategories, otherCategories / total * 100.0)
        }
        allocationSlices = assets
        allocationCategorySlices = categories
        allocationTotalLabel = currency(total, selectedSummaryCurrency)
        allocationCurrencyCode = selectedSummaryCurrency
        binding.tvChartEmpty.visibility = View.GONE
    }

    private fun renderDashboardCharts() {
        if (!::dashboardView.isInitialized || dashboardView.visibility != View.VISIBLE) return
        dashboardChartHandler.removeCallbacks(dashboardChartTask)
        dashboardChartHandler.postDelayed(dashboardChartTask, 650L)
    }

    private fun renderDashboardChartsNow() {
        if (!::dashboardView.isInitialized || dashboardView.visibility != View.VISIBLE) return
        val container = dashboardChartsContainer ?: return
        container.removeAllViews()
        addDividendRecordsTable(container, currentDividends, 6, "Son temettü ödemeleri")
        if (currentAssets.isEmpty()) return
        val requiredCurrencies = currentAssets.map { it.currency } + currentTrades.map { it.currency } + currentDividends.map { it.currency }
        val missingFx = requiredCurrencies.distinct().filter { convertCurrency(1.0, it, selectedSummaryCurrency) == null }
        if (missingFx.isNotEmpty()) {
            container.addView(TextView(this).apply {
                text = "Dönüşüm kuru bulunamadı: " + missingFx.joinToString(", ") + ". Eksik toplam göstermemek için bu grafikler bekletildi."
                textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(12), 0, dp(12))
            })
            return
        }
        fun convert(value: Double, code: String): Double? = convertCurrency(value, code, selectedSummaryCurrency)
        val categories = currentAssets.groupBy { categoryLabel(it.category) }.mapNotNull { (name, rows) ->
            val value = rows.sumOf { asset ->
                convert(asset.quantity * (asset.lastPrice ?: asset.costPrice), asset.currency) ?: 0.0
            }
            if (value > 0.0) name to value else null
        }.sortedByDescending { it.second }
        addPortfolioChart(container, "Varlık dağılımı", "Kategori • ${if (selectedSummaryCurrency == "TRY") "₺" else "$"} görünümü",
            com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT, categories.map { it.second },
            categories.map { it.first }, 220, categories.sumOf { it.second }.let { currency(it, selectedSummaryCurrency) })
        val accounts = currentAssets.groupBy { it.broker.ifBlank { "Belirtilmedi" } }.mapNotNull { (name, rows) ->
            val value = rows.sumOf { asset -> convert(asset.quantity * (asset.lastPrice ?: asset.costPrice), asset.currency) ?: 0.0 }
            if (value > 0.0) name to value else null
        }.sortedByDescending { it.second }
        addPortfolioChart(container, "Aracı kurum dağılımı", "Piyasa değerine göre • ${selectedSummaryCurrency}",
            com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR,
            accounts.map { it.second }, accounts.map { it.first }, maxOf(150, accounts.size * 38 + 20),
            suffix = if (selectedSummaryCurrency == "TRY") " ₺" else " $")
        val monthlyLabels = (0..5).map { offset ->
            val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, offset - 5) }
            String.format(Locale("tr", "TR"), "%02d/%02d", cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.YEAR) % 100)
        }
        val monthly = (0..5).map { offset ->
            val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, offset - 5) }
            val m = cal.get(java.util.Calendar.MONTH); val y = cal.get(java.util.Calendar.YEAR)
            val sells = currentTrades.filter { trade ->
                val date = java.util.Calendar.getInstance().apply { timeInMillis = trade.executedAt }
                trade.action == "SELL" && date.get(java.util.Calendar.MONTH) == m && date.get(java.util.Calendar.YEAR) == y
            }.sumOf { trade -> convert(trade.realizedProfit, trade.currency) ?: 0.0 }
            val dividends = currentDividends.filter { dividend ->
                val date = java.util.Calendar.getInstance().apply { timeInMillis = dividend.paymentDate }
                date.get(java.util.Calendar.MONTH) == m && date.get(java.util.Calendar.YEAR) == y
            }.sumOf { dividend -> convert(dividend.netAmount, dividend.currency) ?: 0.0 }
            sells + dividends
        }
        if (monthly.any { it != 0.0 }) addPortfolioChart(container, "Aylık gerçekleşmiş gelir", "Satış kâr/zararı + net temettü",
            com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, monthly, monthlyLabels, 220,
            suffix = if (selectedSummaryCurrency == "TRY") " ₺" else " $")
    }

    private fun renderMarketAssets(pageId: Int) {
        val list = pageLists[pageId] ?: return
        list.removeAllViews()
        val chartAssets = if (pageId == NAV_BIST) currentAssets.filter {
            it.category.uppercase() in listOf("STOCK", "BIST", "HISSE", "US_STOCK")
        } else currentAssets.filter { it.category.equals("CRYPTO", true) }
        listOf("TRY", "USD").forEach { code ->
            val currencyAssets = chartAssets.filter { it.currency.equals(code, true) && it.quantity > 0.0 }
            if (currencyAssets.isNotEmpty()) {
                val marketValues = currencyAssets.map { it.quantity * (it.lastPrice ?: it.costPrice) }
                val invested = currencyAssets.sumOf { it.quantity * it.costPrice }
                val marketTotal = marketValues.sum()
                val pnlTotal = marketTotal - invested
                val returnPct = if (invested > 0.0) pnlTotal / invested * 100.0 else 0.0
                val summaryCard = com.google.android.material.card.MaterialCardView(this).apply {
                    radius = dp(14).toFloat()
                    setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                    strokeWidth = dp(1)
                    setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
                }
                summaryCard.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(13), dp(16), dp(13))
                    addView(TextView(this@MainActivity).apply {
                        text = "${currencyAssets.size} varlık • ${code} portföy özeti"
                        textSize = 13f; typeface = Typeface.DEFAULT_BOLD
                        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "Piyasa değeri: ${currency(marketTotal, code)}\nYatırım maliyeti: ${currency(invested, code)}\nToplam K/Z: ${currency(pnlTotal, code)} (${String.format(Locale("tr", "TR"), "%+.2f%%", returnPct)})"
                        textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                        setTextColor(ContextCompat.getColor(this@MainActivity, if (pnlTotal < 0.0) R.color.portfolio_orange else R.color.portfolio_green))
                        setPadding(0, dp(6), 0, 0)
                    })
                })
                list.addView(summaryCard)
                addPortfolioChart(list, "Piyasa değeri dağılımı", "Varlık bazında • $code",
                    com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT, marketValues,
                    currencyAssets.map { it.ticker }, 210, currency(marketValues.sum(), code))
                val pnlValues = currencyAssets.map { ((it.lastPrice ?: it.costPrice) - it.costPrice) * it.quantity }
                addPortfolioChart(list, "Varlık bazında kâr / zarar", "Pozisyon bazında • $code",
                    com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, pnlValues,
                    currencyAssets.map { it.ticker }, maxOf(150, currencyAssets.size * 36 + 20),
                    suffix = if (code == "TRY") " ₺" else " $")
            }
        }
        chartAssets.take(6).forEach { asset ->
            val history = currentPriceSnapshots.filter { it.assetId == asset.id }.sortedBy { it.snapshotDate }.takeLast(30)
            if (history.size >= 2) addPortfolioChart(list, "${asset.ticker} fiyat trendi", "Son ${history.size} kayıt",
                com.portfolio.app.ui.chart.PortfolioChartView.Type.SPARK, history.map { it.price },
                history.map { SimpleDateFormat("dd.MM", Locale("tr", "TR")).format(Date(it.snapshotDate)) }, 54)
        }
        if (pageId == NAV_BIST) {
            val groups = listOf(
                "BIST Hisseleri" to currentAssets.filter { it.category.uppercase() in listOf("STOCK", "BIST", "HISSE") },
                "Amerikan Borsaları" to currentAssets.filter { it.category.uppercase() == "US_STOCK" }
            )
            groups.forEach { (heading, assets) ->
                list.addView(TextView(this).apply {
                    text = heading; textSize = 17f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green))
                    setPadding(0, dp(12), 0, dp(8))
                })
                if (assets.isEmpty()) list.addView(TextView(this).apply {
                    text = "Bu bölümde henüz varlık yok."; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                    setPadding(0, 0, 0, dp(12))
                }) else assets.forEach { addMarketAssetCard(list, it) }
            }
        } else {
            val assets = currentAssets.filter { it.category.equals("CRYPTO", true) }
            if (assets.isEmpty()) list.addView(TextView(this).apply {
                text = "Henüz kripto varlık eklenmedi."; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            }) else assets.forEach { addMarketAssetCard(list, it) }
        }
    }

    private fun addMarketAssetCard(list: LinearLayout, asset: AssetEntity) {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
            setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val price = asset.lastPrice ?: asset.costPrice
        val value = price * asset.quantity
        val pnl = (price - asset.costPrice) * asset.quantity
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        column.addView(TextView(this).apply {
            text = "${asset.ticker} • ${asset.name}"; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
        })
        column.addView(TextView(this).apply {
            text = "${formatNumber(asset.quantity)} adet • Son fiyat ${currency(price, asset.currency)}\nPiyasa değeri ${currency(value, asset.currency)} • K/Z ${currency(pnl, asset.currency)}\nKaynak: ${sourceLabel(asset.priceSource)} • ${asset.broker}"
            textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(6), 0, dp(8))
        })
        val history = currentPriceSnapshots.filter { it.assetId == asset.id }.sortedBy { it.snapshotDate }.takeLast(30)
        if (history.size >= 2) column.addView(com.portfolio.app.ui.chart.PortfolioChartView(this).apply {
            type = com.portfolio.app.ui.chart.PortfolioChartView.Type.SPARK
            values = history.map { it.price }
            layoutParams = LinearLayout.LayoutParams(-1, dp(42))
        })
        column.addView(actionButton("Varlığı düzenle", R.color.portfolio_blue) { showEditAssetDialog(asset) })
        card.addView(column); list.addView(card)
    }


    private fun renderTopRates() {
        val rows = listOf(binding.topRatesRowOne, binding.topRatesRowTwo)
        rows.forEach { it.removeAllViews() }
        val definitions = listOf("Dolar / TL", "Euro / TL", "Gram Altın", "Gram Gümüş")
        val latestTime = currentRates.maxOfOrNull { it.updatedAt }
        val timeText = latestTime?.let {
            SimpleDateFormat("HH:mm", Locale("tr", "TR")).format(Date(it))
        } ?: "Henüz veri yok"
        binding.tvTopRatesStatus.text = when {
            ratesSyncing && latestTime != null -> "⟳ Güncelleniyor • Son: $timeText"
            ratesSyncing -> "⟳ Kurlar alınıyor..."
            latestTime != null -> "Son: $timeText • Yenile"
            else -> "Kur verisi bekleniyor • Yenile"
        }
        binding.tvTopRatesStatus.setTextColor(ContextCompat.getColor(
            this, if (ratesSyncing) R.color.portfolio_blue else R.color.portfolio_muted
        ))

        definitions.forEachIndexed { index, title ->
            val rate = currentRates.firstOrNull { it.title.equals(title, true) }
            val card = com.google.android.material.card.MaterialCardView(this).apply {
                radius = dp(15).toFloat()
                setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
                strokeWidth = dp(1)
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(0, dp(102), 1f).apply {
                    if (index % 2 == 0) marginEnd = dp(5) else marginStart = dp(5)
                    if (index >= 2) topMargin = dp(8)
                }
            }
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(10), dp(8))
            }
            column.addView(TextView(this).apply {
                text = when (index) { 0 -> "USD/TRY"; 1 -> "EUR/TRY"; 2 -> "ALTIN (GR)"; else -> "GÜMÜŞ (GR)" }
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            })
            column.addView(TextView(this).apply {
                text = rate?.let { currency(it.value, it.currency) } ?: "—"
                textSize = 19f
                typeface = Typeface.DEFAULT_BOLD
                fontFeatureSettings = "tnum"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                setPadding(0, dp(5), 0, dp(2))
            })
            val change = rate?.dailyChangePercent
            column.addView(TextView(this).apply {
                text = change?.let { String.format(Locale("tr", "TR"), "%+.2f%%", it) } ?: "Günlük değişim —"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(
                    this@MainActivity,
                    if ((change ?: 0.0) < 0.0) R.color.portfolio_orange else R.color.portfolio_green
                ))
            })
            card.addView(column)
            rows[index / 2].addView(card)
        }
    }

    private fun renderMarketRates() {
        val container = ratesContainer ?: return
        container.removeAllViews()
        val status = currentPriceSyncStatus
        priceSyncStatusView?.text = buildString {
            append("FİYAT SAĞLIĞI  •  ")
            append(status.message)
            if (status.totalAutomatic > 0) append("\n" + status.received + "/" + status.totalAutomatic + " fiyat alındı • " + status.failed + " başarısız • " + status.updated + " kayıt güncellendi")
            if (status.sources.isNotBlank()) append("\nKaynaklar: " + status.sources)
            if (status.lastUpdatedAt > 0L) append("\nSon kontrol: " + SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("tr", "TR")).format(Date(status.lastUpdatedAt)))
        }
        if (currentRates.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "Piyasa verileri yükleniyor. Yahoo Finance üzerinden USD, EUR, JPY, RUB, GBP kurları ve altın/gümüş fiyatları sorgulanıyor; JPY/RUB/GBP için ExchangeRate-API günlük referans yedeği de kullanılabilir."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(16), 0, dp(16))
            })
            return
        }
        currentRates.forEach { rate ->
            val card = com.google.android.material.card.MaterialCardView(this).apply {
                radius = dp(16).toFloat()
                setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
                strokeWidth = dp(1)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
            }
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16)) }
            column.addView(TextView(this).apply {
                text = rate.title; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            })
            column.addView(TextView(this).apply {
                text = currency(rate.value, rate.currency); textSize = 26f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text)); setPadding(0, dp(5), 0, dp(3))
            })
            val change = rate.dailyChangePercent
            column.addView(TextView(this).apply {
                text = change?.let { String.format(Locale("tr", "TR"), "Günlük değişim  %+.2f%%", it) } ?: "Günlük değişim hesaplanamadı"
                setTextColor(ContextCompat.getColor(this@MainActivity, if ((change ?: 0.0) >= 0.0) R.color.portfolio_green else R.color.portfolio_orange))
                textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            })
            column.addView(TextView(this).apply {
                text = "${rate.source} • ${SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date(rate.updatedAt))}"
                textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(6), 0, 0)
            })
            card.addView(column); container.addView(card)
        }
        container.addView(TextView(this).apply {
            text = "Döviz kurlarında Yahoo Finance önceliklidir; JPY, RUB ve GBP için ExchangeRate-API günlük referans kuru yedek kaynak olarak kullanılır. Bu kaynak anlık işlem fiyatı değildir. Gram altın ve gram gümüş, ons vadeli işlem fiyatı × USD/TRY ÷ 31,1034768 formülüyle hesaplanır."
            textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(10), 0, dp(4))
        })
        container.addView(TextView(this).apply {
            text = "Rates By Exchange Rate API"
            textSize = 11f
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue))
            setPadding(0, dp(4), 0, dp(18))
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.exchangerate-api.com"))) }
        })
    }

    private fun addPortfolioChart(
        container: LinearLayout, title: String, subtitle: String,
        type: com.portfolio.app.ui.chart.PortfolioChartView.Type,
        values: List<Double>, labels: List<String>, height: Int = 220,
        center: String = "", suffix: String = ""
    ) {
        if (values.isEmpty()) return
        container.addView(TextView(this).apply {
            text = title
            textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            setPadding(0, dp(18), 0, dp(3))
        })
        if (subtitle.isNotBlank()) container.addView(TextView(this).apply {
            text = subtitle; textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(0, 0, 0, dp(6))
        })
        val chart = com.portfolio.app.ui.chart.PortfolioChartView(this).apply {
            this.type = type; this.values = values; this.labels = labels
            centerValue = center; this.suffix = suffix
            val chartHeight = when (type) {
                com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT ->
                    maxOf(height, labels.size.coerceAtMost(8) * 30 + 28)
                // Horizontal bars use 36dp per row; reserve enough room for the final
                // label and value instead of clipping the lower rows.
                com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR ->
                    maxOf(height, labels.size * 36 + 18)
                else -> height
            }
            layoutParams = LinearLayout.LayoutParams(-1, dp(chartHeight))
        }
        container.addView(chart)
    }

    private fun renderBreakdownPages() {
        val categoryContainer = breakdownContainers[NAV_CATEGORIES]
        categoryContainer?.removeAllViews()
        if (categoryContainer != null) {
            if (currentAssets.isEmpty()) {
                categoryContainer.addView(TextView(this).apply {
                    text = "Kategori grafikleri için portföye varlık ekleyin."
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                })
            } else listOf("TRY", "USD").forEach { code ->
                val rows = currentAssets.filter { it.currency.equals(code, true) && it.quantity > 0.0 }
                if (rows.isNotEmpty()) {
                    val grouped = rows.groupBy { categoryLabel(it.category) }.mapValues { (_, items) ->
                        items.sumOf { it.quantity * (it.lastPrice ?: it.costPrice) }
                    }.entries.sortedByDescending { it.value }
                    addPortfolioChart(categoryContainer, "Kategori dağılımı", "Piyasa değeri • $code",
                        com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT,
                        grouped.map { it.value }, grouped.map { it.key }, 210,
                        currency(grouped.sumOf { it.value }, code))
                    addPortfolioChart(categoryContainer, "Kategori bazında piyasa değeri", "Yatay karşılaştırma • $code",
                        com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR,
                        grouped.map { it.value }, grouped.map { it.key },
                        maxOf(150, grouped.size * 38 + 20), suffix = if (code == "TRY") " ₺" else " $")
                }
            }
        }

        val brokerContainer = breakdownContainers[NAV_BROKERS]
        brokerContainer?.removeAllViews()
        if (brokerContainer != null) {
            val brokers = currentAssets.groupBy { it.broker.ifBlank { "Belirtilmedi" } }
            if (brokers.isEmpty()) {
                brokerContainer.addView(TextView(this).apply {
                    text = "Aracı kurum analizi için portföye varlık ekleyin."
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                })
            } else listOf("TRY", "USD").forEach { code ->
                val data = brokers.mapNotNull { (broker, rows) ->
                    val matching = rows.filter { it.currency.equals(code, true) && it.quantity > 0.0 }
                    if (matching.isEmpty()) null else broker to matching.sumOf { it.quantity * (it.lastPrice ?: it.costPrice) }
                }.sortedByDescending { it.second }
                if (data.isNotEmpty()) {
                    addPortfolioChart(brokerContainer, "Aracı kurumlara göre portföy", "Piyasa değeri • $code",
                        com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT,
                        data.map { it.second }, data.map { it.first }, 210,
                        currency(data.sumOf { it.second }, code))
                    addPortfolioChart(brokerContainer, "Aracı kurum karşılaştırması", "Yatay piyasa değeri • $code",
                        com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR,
                        data.map { it.second }, data.map { it.first },
                        maxOf(150, data.size * 38 + 20), suffix = if (code == "TRY") " ₺" else " $")
                    data.forEach { (broker, _) ->
                        val ids = brokers[broker].orEmpty().map { it.id }.toSet()
                        val assets = currentAssets.filter { it.id in ids && it.currency.equals(code, true) }
                        val market = assets.sumOf { it.quantity * (it.lastPrice ?: it.costPrice) }
                        val unrealized = assets.sumOf { it.quantity * ((it.lastPrice ?: it.costPrice) - it.costPrice) }
                        val realized = currentTrades.filter { it.assetId in ids && it.action == "SELL" && it.currency.equals(code, true) }.sumOf { it.realizedProfit }
                        val dividend = currentDividends.filter { it.assetId in ids && it.currency.equals(code, true) }.sumOf { it.netAmount }
                        val capital = assets.sumOf { it.openingQuantity * it.openingCostPrice } +
                            currentTrades.filter { it.assetId in ids && it.action == "BUY" && it.currency.equals(code, true) }.sumOf { it.quantity * it.unitPrice + it.fee }
                        val pnl = unrealized + realized + dividend
                        val pct = if (capital > 0.0) pnl / capital * 100.0 else 0.0
                        val card = com.google.android.material.card.MaterialCardView(this).apply {
                            radius = dp(14).toFloat()
                            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                            strokeWidth = dp(1)
                            setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
                            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                        }
                        card.addView(LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(12), dp(15), dp(12))
                            addView(TextView(this@MainActivity).apply {
                                text = "$broker • ${assets.size} varlık"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
                            })
                            addView(TextView(this@MainActivity).apply {
                                text = "Piyasa değeri: ${currency(market, code)}\nGerçekleşmemiş K/Z: ${currency(unrealized, code)}\nGerçekleşmiş K/Z: ${currency(realized, code)}\nNet temettü: ${currency(dividend, code)}\nToplam getiri: ${currency(pnl, code)} (${String.format(Locale("tr", "TR"), "%+.2f%%", pct)})"
                                textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                                setPadding(0, dp(5), 0, 0)
                            })
                        })
                        brokerContainer.addView(card)
                    }
                }
            }
        }
    }

    private fun addAnalyticsSection(container: LinearLayout, title: String, subtitle: String, accent: Int): LinearLayout {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(20).toFloat(); cardElevation = dp(3).toFloat()
            setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
            strokeWidth = dp(1); setStrokeColor(ColorStateList.valueOf(0x554C78A8))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(4) }
        }
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(13), dp(13), dp(13)) }
        outer.addView(TextView(this).apply {
            text = title.uppercase(Locale("tr", "TR")); textSize = 12f; letterSpacing = 0.09f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, accent))
        })
        outer.addView(TextView(this).apply {
            text = subtitle; textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(0, dp(3), 0, dp(9))
        })
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
        }
        outer.addView(body); card.addView(outer); container.addView(card)
        analyticsSectionCards += title to card
        return body
    }

    private fun addAnalyticsChart(
        container: LinearLayout, title: String, subtitle: String,
        type: com.portfolio.app.ui.chart.PortfolioChartView.Type,
        values: List<Double>, labels: List<String>, height: Int = 210,
        center: String = "", suffix: String = ""
    ) {
        if (values.isEmpty()) return
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(15).toFloat(); setCardBackgroundColor(0xFF101827.toInt())
            strokeWidth = dp(1); setStrokeColor(ColorStateList.valueOf(0x223F5878))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(10) }
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), dp(8), dp(11), dp(7)) }
        addPortfolioChart(content, title, subtitle, type, values, labels, height, center, suffix)
        card.addView(content); container.addView(card)
    }

    private fun addAnalyticsTable(container: LinearLayout, title: String, headers: List<String>, rows: List<List<String>>) {
        val card = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(15).toFloat()
            setCardBackgroundColor(0xFF101827.toInt())
            strokeWidth = dp(1)
            setStrokeColor(ColorStateList.valueOf(0x334C78A8))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(12), dp(13), dp(12))
        }
        column.addView(TextView(this).apply {
            text = title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            setPadding(0, 0, 0, dp(8))
        })
        fun addRow(values: List<String>, header: Boolean) {
            val line = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            headers.forEachIndexed { index, _ ->
                val value = values.getOrNull(index).orEmpty()
                line.addView(TextView(this@MainActivity).apply {
                    text = value
                    textSize = if (header) 10f else 11f
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = if (index == headers.lastIndex) Gravity.END or Gravity.CENTER_VERTICAL else Gravity.START or Gravity.CENTER_VERTICAL
                    typeface = if (header) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(ContextCompat.getColor(this@MainActivity,
                        if (header) R.color.portfolio_green else R.color.portfolio_muted))
                }, LinearLayout.LayoutParams(0, -2, if (index == headers.lastIndex) 1.05f else 1f))
            }
            column.addView(line)
            if (!header) column.addView(View(this@MainActivity).apply {
                setBackgroundColor(0x223F5878)
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            })
        }
        addRow(headers, true)
        rows.forEach { addRow(it, false) }
        if (rows.isEmpty()) column.addView(TextView(this).apply {
            text = "Henüz kayıt yok"
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(0, dp(7), 0, dp(7))
        })
        card.addView(column)
        container.addView(card)
    }

    private fun renderAnalytics() {
        if (pageViews[NAV_ANALYTICS]?.visibility != View.VISIBLE) return
        analyticsRenderHandler.removeCallbacks(analyticsRenderTask)
        analyticsRenderHandler.postDelayed(analyticsRenderTask, 500L)
    }

    private fun finishAnalyticsTabs(tabs: android.widget.GridLayout) {
        tabs.removeAllViews()
        analyticsSectionCards.forEachIndexed { index, entry ->
            val selected = index == selectedAnalyticsSection.coerceIn(0, analyticsSectionCards.lastIndex.coerceAtLeast(0))
            val button = com.google.android.material.button.MaterialButton(this).apply {
                text = entry.first.substringAfter("•").trim().replaceFirstChar { it.uppercase() }
                isAllCaps = false
                textSize = 11f
                cornerRadius = dp(18)
                setPadding(dp(12), 0, dp(12), 0)
                backgroundTintList = ColorStateList.valueOf(if (selected) 0xFF236B65.toInt() else 0xFF1A2739.toInt())
                setTextColor(if (selected) Color.WHITE else ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                strokeWidth = dp(1)
                strokeColor = ColorStateList.valueOf(if (selected) 0xFF31D0AA.toInt() else 0x334C78A8)
                setOnClickListener {
                    selectedAnalyticsSection = index
                    analyticsSectionCards.forEachIndexed { i, pair -> pair.second.visibility = if (i == index) View.VISIBLE else View.GONE }
                    finishAnalyticsTabs(tabs)
                    (tabs.parent?.parent as? ScrollView)?.smoothScrollTo(0, 0)
                }
            }
            val tabParams = android.widget.GridLayout.LayoutParams(
                android.widget.GridLayout.spec(index / 2),
                android.widget.GridLayout.spec(index % 2, 1f)
            ).apply {
                width = 0
                height = dp(40)
                setMargins(0, dp(3), dp(6), dp(3))
            }
            tabs.addView(button, tabParams)
            entry.second.visibility = if (selected) View.VISIBLE else View.GONE
        }
    }

    private fun renderAnalyticsNow() {
        val container = analyticsContainer ?: return
        container.removeAllViews()
        analyticsSectionCards.clear()
        val tabs = android.widget.GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
            alignmentMode = android.widget.GridLayout.ALIGN_BOUNDS
        }
        container.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val active = currentAssets.filter { it.quantity > 0.0 }
        val snapshotsByAsset = currentPriceSnapshots.groupBy { it.assetId }
        val usdTry = currentRates.firstOrNull { it.title.equals("Dolar / TL", true) }?.value
        fun toTry(value: Double, code: String): Double? = convertCurrency(value, code, "TRY")
        fun symbol(a: AssetEntity) = a.ticker.trim().ifBlank { a.name.trim() }.uppercase(Locale.ROOT)
        fun groupName(a: AssetEntity): String {
            val c = a.category.trim().uppercase(Locale.ROOT)
            val t = symbol(a)
            return when {
                t == "USDT" || c in setOf("CRYPTO", "KRIPTO", "KRİPTO") -> "Kripto"
                t == "USD" || c in setOf("FOREX", "CURRENCY", "DÖVİZ", "DOVIZ") -> "Döviz"
                c in setOf("GOLD", "SILVER", "METAL", "KIYMETLI_MADEN", "KIYMETLIMADEN", "COMMODITY") || t in setOf("AU", "AG", "XAU", "XAG") -> "Altın / Emtia"
                c in setOf("STOCK", "BIST", "HISSE", "US_STOCK", "USA_STOCK", "NASDAQ", "NYSE") -> "Hisse senedi"
                else -> categoryLabel(a.category)
            }
        }
        fun marketTry(a: AssetEntity) = toTry(a.quantity * (a.lastPrice ?: a.costPrice), a.currency)
        fun pnlTry(a: AssetEntity) = toTry(((a.lastPrice ?: a.costPrice) - a.costPrice) * a.quantity, a.currency)
        fun realizedTry(t: TradeEntity) = if (t.currency.equals("TRY", true)) t.realizedProfit else
            t.realizedProfitTry.takeIf { it != 0.0 } ?: (toTry(t.realizedProfit, t.currency) ?: 0.0)
        fun dividendTry(d: DividendEntity) = toTry(d.netAmount, d.currency) ?: 0.0
        fun dayLabel(ts: Long) = SimpleDateFormat("dd.MM", Locale("tr", "TR")).format(Date(ts))
        fun ema(data: List<Double>, period: Int): List<Double> {
            if (data.isEmpty()) return emptyList()
            val alpha = 2.0 / (period + 1.0)
            val out = mutableListOf(data.first())
            for (i in 1 until data.size) out.add(data[i] * alpha + out.last() * (1.0 - alpha))
            return out
        }
        fun rsi(data: List<Double>, period: Int = 14): List<Double> {
            if (data.size <= period) return emptyList()
            return (period until data.size).map { index ->
                var up = 0.0; var down = 0.0
                for (i in index - period + 1..index) {
                    val delta = data[i] - data[i - 1]
                    if (delta >= 0) up += delta else down -= delta
                }
                val loss = down / period
                if (loss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + (up / period) / loss)
            }
        }
        if (active.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "Analiz Merkezi\n\nGrafikleri görmek için portföyüne varlık ekle."
                textSize = 15f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(dp(16), dp(22), dp(16), dp(22))
            })
            return
        }

        val totalTry = active.mapNotNull { marketTry(it) }.sum()
        val openPnl = active.mapNotNull { pnlTry(it) }.sum()
        val realized = currentTrades.filter { it.action == "SELL" }.sumOf { realizedTry(it) }
        val dividendTotal = currentDividends.sumOf { dividendTry(it) }
        val invested = active.mapNotNull { toTry(it.quantity * it.costPrice, it.currency) }.sum()
        val totalReturn = openPnl + realized + dividendTotal
        val returnPct = if (invested > 0.0) totalReturn / invested * 100.0 else 0.0

        val hero = com.google.android.material.card.MaterialCardView(this).apply {
            radius = dp(22).toFloat(); setCardBackgroundColor(0xFF14243A.toInt())
            strokeWidth = dp(1); setStrokeColor(ColorStateList.valueOf(0x554C78A8))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
        val heroBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(17), dp(16), dp(17), dp(15)) }
        heroBody.addView(TextView(this).apply {
            text = "PORTFÖY ANALİZ MERKEZİ"; textSize = 11f; letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green))
        })
        heroBody.addView(TextView(this).apply {
            text = currency(totalTry, "TRY"); textSize = 27f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text)); setPadding(0, dp(5), 0, dp(2))
        })
        heroBody.addView(TextView(this).apply {
            text = "Toplam getiri  " + String.format(Locale("tr", "TR"), "%+.2f%%", returnPct) + "  •  " + currency(totalReturn, "TRY")
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, if (totalReturn >= 0) R.color.portfolio_green else R.color.portfolio_orange))
        })
        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, 0) }
        listOf("VARLIK" to active.size.toString(), "KAZANÇ" to active.count { (pnlTry(it) ?: 0.0) > 0 }.toString(),
            "KAYIP" to active.count { (pnlTry(it) ?: 0.0) < 0 }.toString()).forEachIndexed { i, item ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f); if (i > 0) setPadding(dp(10), 0, 0, 0) }
            cell.addView(TextView(this).apply { text = item.first; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF91A4BC.toInt()) })
            cell.addView(TextView(this).apply { text = item.second; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text)); setPadding(0, dp(2), 0, 0) })
            metrics.addView(cell)
        }
        heroBody.addView(metrics); hero.addView(heroBody); container.addView(hero)

        // 1. Portfolio performance and risk
        val history = currentSnapshots.sortedBy { it.snapshotDate }.takeLast(90)
        val historyLabels = history.map { dayLabel(it.snapshotDate) }
        val performance = addAnalyticsSection(container, "01 • Portföy performansı", "Değer gelişimi, dönemsel getiri ve risk ölçümleri", R.color.portfolio_green)
        if (history.size >= 2) {
            addAnalyticsChart(performance, "Portföy değer geçmişi", "Son " + history.size + " kayıt • TRY", com.portfolio.app.ui.chart.PortfolioChartView.Type.AREA, history.map { it.marketValue }, historyLabels, 225, suffix = " ₺")
            val dailyPct = history.zipWithNext().map { (a, b) -> if (a.marketValue > 0) (b.marketValue / a.marketValue - 1) * 100 else 0.0 }
            val dailyDelta = history.zipWithNext().map { (a, b) -> b.marketValue - a.marketValue }
            val dailyLabels = history.drop(1).map { dayLabel(it.snapshotDate) }
            addAnalyticsChart(performance, "Günlük portföy değişimi", "Günlük piyasa değeri farkı • dış para giriş/çıkışları da değişime dahildir", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, dailyDelta, dailyLabels, 195, suffix = " ₺")
            addAnalyticsChart(performance, "Günlük değişim yüzdesi", "Bir önceki günlük portföy kaydına göre yüzde değişim", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, dailyPct, dailyLabels, 185, suffix = "%")
            val periodReturns = listOf(7, 30, 90).mapNotNull { days ->
                val cutoff = history.last().snapshotDate - days.toLong() * 86_400_000L
                val base = history.lastOrNull { it.snapshotDate <= cutoff }
                if (base != null && base.marketValue > 0.0) {
                    "${days} gün" to ((history.last().marketValue / base.marketValue) - 1.0) * 100.0
                } else null
            }
            if (periodReturns.isNotEmpty()) addAnalyticsChart(performance, "Dönemsel portföy getirisi", "Son kayıt ile 7 / 30 / 90 gün önceki kayıt karşılaştırması", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, periodReturns.map { it.second }, periodReturns.map { it.first }, 165, suffix = "%")

            val indexed = history.map { if (history.first().marketValue > 0) it.marketValue / history.first().marketValue * 100 else 100.0 }
            addAnalyticsChart(performance, "Büyüme endeksi", "İlk kayıt = 100 • zaman içindeki büyüme", com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, indexed, historyLabels, 185)
            val drawdown = history.map { row ->
                val peak = history.takeWhile { it.snapshotDate <= row.snapshotDate }.maxOf { it.marketValue }
                if (peak > 0) (row.marketValue / peak - 1) * 100 else 0.0
            }
            addAnalyticsChart(performance, "Zirveden düşüş (drawdown)", "Önceki en yüksek portföy değerine göre", com.portfolio.app.ui.chart.PortfolioChartView.Type.AREA, drawdown, historyLabels, 180, suffix = "%")
        } else {
            performance.addView(TextView(this).apply { text = "Portföy geçmişi için farklı günlerde en az iki snapshot gerekir."; textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, dp(10)) })
        }
        val returns = history.zipWithNext().mapNotNull { (a, b) -> if (a.marketValue > 0) b.marketValue / a.marketValue - 1 else null }.filter { it.isFinite() }
        val avg = returns.takeIf { it.size > 1 }?.average()
        val variance = if (avg != null) returns.sumOf { (it - avg) * (it - avg) } / (returns.size - 1) else 0.0
        val sharpe = if (avg != null && variance > 0) avg / kotlin.math.sqrt(variance) * kotlin.math.sqrt(252.0) else null
        performance.addView(TextView(this).apply {
            text = "RİSK / GETİRİ     SHARPE  " + (sharpe?.let { String.format(Locale("tr", "TR"), "%.2f", it) } ?: "—") +
                "\nGünlük snapshot verisi • yıllıklandırma 252 gün • risksiz faiz %0 varsayımı"
            textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            setPadding(dp(12), dp(14), dp(12), dp(14))
        })

        // 2. Asset allocation
        val allocation = addAnalyticsSection(container, "02 • Varlık dağılımı", "Birleşik grafikler TRY bazında • USD ve USDT güncel kurla çevrilir", R.color.portfolio_blue)
        val symbolGroups = active.groupBy { groupName(it) to if (groupName(it) == "Döviz") "USD" else symbol(it) }.mapNotNull { (key, rows) ->
            val values = rows.mapNotNull { marketTry(it) }; if (values.size == rows.size) key to values.sum() else null
        }.filter { it.second > 0 }.sortedByDescending { it.second }
        if (symbolGroups.isNotEmpty()) addAnalyticsChart(allocation, "Sembol + kategori dağılımı", "Aynı sembol ve kategori kayıtları birleştirilir", com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT, symbolGroups.map { it.second }, symbolGroups.map { it.first.second + " • " + it.first.first }, 240, currency(symbolGroups.sumOf { it.second }, "TRY"), " ₺")
        val categories = active.groupBy { groupName(it) }.mapNotNull { (name, rows) ->
            val values = rows.mapNotNull { marketTry(it) }; if (values.size == rows.size) name to values.sum() else null
        }.sortedByDescending { it.second }
        if (categories.isNotEmpty()) addAnalyticsChart(allocation, "Kategori dağılımı", "Hisse, kripto, döviz ve emtia", com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT, categories.map { it.second }, categories.map { it.first }, 220, suffix = " ₺")
        val currencies = active.groupBy { if (it.currency.equals("TRY", true)) "TRY" else if (it.currency.equals("USD", true) || it.currency.equals("USDT", true)) "USD / USDT" else it.currency }.mapNotNull { (name, rows) ->
            val values = rows.mapNotNull { marketTry(it) }; if (values.size == rows.size) name to values.sum() else null
        }
        if (currencies.isNotEmpty()) addAnalyticsChart(allocation, "Para birimi dağılımı", "Kur etkisi giderilmiş ortak TRY değeri", com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT, currencies.map { it.second }, currencies.map { it.first }, 205, suffix = " ₺")
        val equities = active.filter { groupName(it) == "Hisse senedi" }.groupBy { symbol(it) }.mapNotNull { (name, rows) ->
            val values = rows.mapNotNull { marketTry(it) }; if (values.size == rows.size) name to values.sum() else null
        }.sortedByDescending { it.second }
        if (equities.isNotEmpty()) addAnalyticsChart(allocation, "BIST + ABD hisseleri", "Sembol bazında toplam piyasa değeri • TRY", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, equities.map { it.second }, equities.map { it.first }, maxOf(180, equities.size * 34 + 24), suffix = " ₺")
        val cryptos = active.filter { groupName(it) == "Kripto" }.groupBy { symbol(it) }.mapNotNull { (name, rows) ->
            val values = rows.mapNotNull { marketTry(it) }; if (values.size == rows.size) name to values.sum() else null
        }.sortedByDescending { it.second }
        if (cryptos.isNotEmpty()) addAnalyticsChart(allocation, "Kripto varlıklar", "USDT diğer kripto varlıklarla aynı grupta • TRY", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, cryptos.map { it.second }, cryptos.map { it.first }, maxOf(180, cryptos.size * 34 + 24), suffix = " ₺")
        val topHoldings = active.mapNotNull { asset -> marketTry(asset)?.let { symbol(asset) to it } }
            .filter { it.second > 0.0 }.sortedByDescending { it.second }.take(10)
        if (topHoldings.isNotEmpty()) addAnalyticsChart(allocation, "En büyük 10 pozisyon", "Portföy içindeki piyasa değeri • TRY", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, topHoldings.map { it.second }, topHoldings.map { it.first }, maxOf(180, topHoldings.size * 33 + 24), suffix = " ₺")
        addAnalyticsTable(allocation, "Kategori dağılımı tablosu", listOf("Kategori", "Piyasa değeri", "Pay"), categories.map { row ->
            listOf(row.first, currency(row.second, "TRY"), String.format(Locale("tr", "TR"), "%.1f%%", if (totalTry > 0) row.second / totalTry * 100 else 0.0))
        })
        addAnalyticsTable(allocation, "En büyük pozisyonlar", listOf("Sembol", "Değer"), topHoldings.map { listOf(it.first, currency(it.second, "TRY")) })


        // 3. Profit and loss
        val pnlSection = addAnalyticsSection(container, "03 • Kâr / zarar analizi", "Pozisyon performansı, gerçekleşen sonuç ve kazananlar", R.color.portfolio_green)
        val pnlRows = active.mapNotNull { a ->
            val open = pnlTry(a) ?: return@mapNotNull null
            val closed = currentTrades.filter { it.assetId == a.id && it.action == "SELL" }.sumOf { realizedTry(it) }
            val cost = toTry(a.quantity * a.costPrice, a.currency) ?: 0.0
            Triple(symbol(a), open + closed, if (cost > 0) (open + closed) / cost * 100 else 0.0)
        }
        if (pnlRows.isNotEmpty()) {
            val byPnl = pnlRows.sortedByDescending { it.second }
            addAnalyticsChart(pnlSection, "Varlık bazında toplam K/Z", "Gerçekleşmiş + açık pozisyon • TRY", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, byPnl.map { it.second }, byPnl.map { it.first }, maxOf(185, byPnl.size * 33 + 24), suffix = " ₺")
            val best = pnlRows.sortedByDescending { it.third }.take(10)
            val worst = pnlRows.sortedBy { it.third }.take(10)
            addAnalyticsChart(pnlSection, "En iyi 10 performans", "Maliyet bazında getiri yüzdesi", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, best.map { it.third }, best.map { it.first }, maxOf(180, best.size * 32 + 24), suffix = "%")
            addAnalyticsChart(pnlSection, "En zayıf 10 performans", "Maliyet bazında getiri yüzdesi", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, worst.map { it.third }, worst.map { it.first }, maxOf(180, worst.size * 32 + 24), suffix = "%")
            addAnalyticsTable(pnlSection, "Kâr / zarar detay tablosu", listOf("Sembol", "Net K/Z", "Getiri"), byPnl.take(15).map { row ->
                listOf(row.first, currency(row.second, "TRY"), String.format(Locale("tr", "TR"), "%.2f%%", row.third))
            })
            addAnalyticsChart(pnlSection, "Getiri kaynakları", "Açık pozisyon, satış ve temettü katkısı", com.portfolio.app.ui.chart.PortfolioChartView.Type.DONUT,
                listOf(kotlin.math.abs(openPnl), kotlin.math.abs(realized), kotlin.math.abs(dividendTotal)), listOf("Açık pozisyon", "Satış", "Temettü"), 205, suffix = " ₺")
            val months = (0..11).map { offset -> java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, offset - 11) } }
            val monthly = months.map { month ->
                val sells = currentTrades.filter { t ->
                    val date = java.util.Calendar.getInstance().apply { timeInMillis = t.executedAt }
                    t.action == "SELL" && date.get(java.util.Calendar.MONTH) == month.get(java.util.Calendar.MONTH) && date.get(java.util.Calendar.YEAR) == month.get(java.util.Calendar.YEAR)
                }.sumOf { realizedTry(it) }
                val divs = currentDividends.filter { d ->
                    val date = java.util.Calendar.getInstance().apply { timeInMillis = d.paymentDate }
                    date.get(java.util.Calendar.MONTH) == month.get(java.util.Calendar.MONTH) && date.get(java.util.Calendar.YEAR) == month.get(java.util.Calendar.YEAR)
                }.sumOf { dividendTry(it) }
                sells + divs
            }
            if (monthly.any { it != 0.0 }) addAnalyticsChart(pnlSection, "Aylık gerçekleşen gelir", "Satış K/Z + net temettü • 12 ay", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, monthly,
                months.map { String.format(Locale("tr", "TR"), "%02d/%02d", it.get(java.util.Calendar.MONTH) + 1, it.get(java.util.Calendar.YEAR) % 100) }, 190, suffix = " ₺")
        }

        // 4. Dividend analysis — yield is meaningful for dividendEquities only.
        val dividendSection = addAnalyticsSection(container, "04 • Temettü", "Yalnızca BIST ve ABD hisse senetleri • son 12 ay net temettü / güncel piyasa değeri", R.color.portfolio_orange)
        fun isBistStock(a: AssetEntity): Boolean = a.category.trim().uppercase(Locale.ROOT) in setOf("STOCK", "BIST", "HISSE", "HISSE SENEDI", "HİSSE SENEDİ")
        fun isUsStock(a: AssetEntity): Boolean = a.category.trim().uppercase(Locale.ROOT) in setOf("US_STOCK", "USA_STOCK", "NASDAQ", "NYSE", "US STOCK", "AMERICAN_STOCK")
        fun isEquity(a: AssetEntity) = isBistStock(a) || isUsStock(a)
        val dividendEquities = active.filter(::isEquity)
        val trailingStart = System.currentTimeMillis() - 365L * 24L * 60L * 60L * 1000L
        val equityDividends12m = currentDividends.filter { it.paymentDate in trailingStart..System.currentTimeMillis() && dividendEquities.any { a -> a.id == it.assetId } }
        val dividendsByAsset12m = equityDividends12m.groupBy { it.assetId }.mapValues { (_, rows) -> rows.sumOf { dividendTry(it) } }
        val marketGroups = listOf("BIST" to dividendEquities.filter(::isBistStock), "ABD" to dividendEquities.filter(::isUsStock))
        val marketStats = marketGroups.map { (market, rows) ->
            val marketValue = rows.sumOf { marketTry(it) ?: 0.0 }
            val netDividend = rows.sumOf { dividendsByAsset12m[it.id] ?: 0.0 }
            val yieldPct = if (marketValue > 0.0) netDividend / marketValue * 100.0 else 0.0
            Triple(market, netDividend, yieldPct)
        }
        if (dividendEquities.isEmpty()) {
            dividendSection.addView(TextView(this).apply {
                text = "Temettü verimi için BIST veya ABD kategorisinde hisse senedi ekleyin."
                textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(10), 0, dp(10))
            })
        } else {
            addAnalyticsChart(dividendSection, "BIST / ABD temettü verimi", "Son 12 ay net temettü / ilgili piyasanın güncel hisse değeri", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR,
                marketStats.map { it.third }, marketStats.map { it.first }, 190, suffix = "%")
            addAnalyticsChart(dividendSection, "BIST / ABD net temettü", "Stopaj sonrası net nakit akışı • TRY karşılığı", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR,
                marketStats.map { it.second }, marketStats.map { it.first }, 190, suffix = " ₺")
            val symbolRows = dividendEquities.map { asset ->
                val value = marketTry(asset) ?: 0.0
                val net = dividendsByAsset12m[asset.id] ?: 0.0
                val yieldPct = if (value > 0.0) net / value * 100.0 else 0.0
                Triple((if (isBistStock(asset)) "BIST" else "ABD") + " • " + symbol(asset), net, yieldPct)
            }.filter { it.second > 0.0 }.sortedByDescending { it.third }
            if (symbolRows.isNotEmpty()) {
                addAnalyticsChart(dividendSection, "Hisse bazında temettü verimi", "Son 12 ay • en yüksek 12 hisse", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR,
                    symbolRows.take(12).map { it.third }, symbolRows.take(12).map { it.first }, maxOf(190, symbolRows.take(12).size * 36 + 20), suffix = "%")
                addAnalyticsChart(dividendSection, "Hisse bazında net temettü", "Son 12 ay • en yüksek 12 hisse", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR,
                    symbolRows.take(12).map { it.second }, symbolRows.take(12).map { it.first }, maxOf(190, symbolRows.take(12).size * 36 + 20), suffix = " ₺")
            }
            val months = (0..11).map { offset -> java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, offset - 11) } }
            val monthlyBist = months.map { month -> equityDividends12m.filter { d -> dividendEquities.firstOrNull { it.id == d.assetId }?.let(::isBistStock) == true && java.util.Calendar.getInstance().apply { timeInMillis = d.paymentDate }.let { it.get(java.util.Calendar.MONTH) == month.get(java.util.Calendar.MONTH) && it.get(java.util.Calendar.YEAR) == month.get(java.util.Calendar.YEAR) } }.sumOf { dividendTry(it) } }
            val monthlyUs = months.map { month -> equityDividends12m.filter { d -> dividendEquities.firstOrNull { it.id == d.assetId }?.let(::isUsStock) == true && java.util.Calendar.getInstance().apply { timeInMillis = d.paymentDate }.let { it.get(java.util.Calendar.MONTH) == month.get(java.util.Calendar.MONTH) && it.get(java.util.Calendar.YEAR) == month.get(java.util.Calendar.YEAR) } }.sumOf { dividendTry(it) } }
            addAnalyticsChart(dividendSection, "Aylık BIST temettü akışı", "Son 12 ay • TRY karşılığı", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, monthlyBist, months.map { String.format(Locale("tr", "TR"), "%02d/%02d", it.get(java.util.Calendar.MONTH) + 1, it.get(java.util.Calendar.YEAR) % 100) }, 190, suffix = " ₺")
            addAnalyticsChart(dividendSection, "Aylık ABD temettü akışı", "Son 12 ay • USD temettüler TRY'ye çevrildi", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, monthlyUs, months.map { String.format(Locale("tr", "TR"), "%02d/%02d", it.get(java.util.Calendar.MONTH) + 1, it.get(java.util.Calendar.YEAR) % 100) }, 190, suffix = " ₺")
            addAnalyticsTable(dividendSection, "BIST / ABD temettü özeti", listOf("Piyasa", "Net temettü", "Verim"), marketStats.map { listOf(it.first, currency(it.second, "TRY"), String.format(Locale("tr", "TR"), "%.2f%%", it.third)) })
            addAnalyticsTable(dividendSection, "Temettü ödeyen hisseler", listOf("Piyasa / sembol", "Net temettü", "Verim"), symbolRows.take(15).map { listOf(it.first, currency(it.second, "TRY"), String.format(Locale("tr", "TR"), "%.2f%%", it.third)) })
        }

        // 5. Technical analysis
        val technical = addAnalyticsSection(container, "05 • Teknik analiz ve fiyat trendleri", "Cihazda biriken fiyat geçmişi • teknik göstergeler", R.color.portfolio_purple)
        val assetsWithHistory = active.mapNotNull { a ->
            val rows = snapshotsByAsset[a.id].orEmpty().sortedBy { it.snapshotDate }.takeLast(90)
            if (rows.size >= 2) a to rows else null
        }.sortedByDescending { it.first.quantity * (it.first.lastPrice ?: it.first.costPrice) }.take(5)
        if (assetsWithHistory.isEmpty()) {
            technical.addView(TextView(this).apply {
                text = "Teknik analiz için farklı tarihlerde fiyat kaydı gerekir. RSI 14 ve MACD için daha uzun geçmiş gerekir."
                textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, dp(8))
            })
        } else assetsWithHistory.forEach { pair ->
            val asset = pair.first; val rows = pair.second
            val prices = rows.map { it.price }; val labels = rows.map { dayLabel(it.snapshotDate) }
            addAnalyticsChart(technical, symbol(asset) + " • fiyat trendi", "Son " + rows.size + " kayıt • " + asset.currency,
                com.portfolio.app.ui.chart.PortfolioChartView.Type.AREA, prices, labels, 185, suffix = if (asset.currency == "TRY") " ₺" else " $")
            addAnalyticsChart(technical, symbol(asset) + " • EMA 20", "20 dönem üssel hareketli ortalama",
                com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, ema(prices, 20), labels, 165, suffix = if (asset.currency == "TRY") " ₺" else " $")
            if (prices.size >= 50) addAnalyticsChart(technical, symbol(asset) + " • EMA 50", "50 dönem üssel hareketli ortalama",
                com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, ema(prices, 50), labels, 165, suffix = if (asset.currency == "TRY") " ₺" else " $")
            if (prices.size >= 20) {
                val bands = prices.indices.mapNotNull { index ->
                    if (index < 19) null else {
                        val window = prices.subList(index - 19, index + 1)
                        val mean = window.average()
                        val deviation = kotlin.math.sqrt(window.sumOf { (it - mean) * (it - mean) } / window.size)
                        Triple(index, mean + 2.0 * deviation, mean - 2.0 * deviation)
                    }
                }
                addAnalyticsChart(technical, symbol(asset) + " • Bollinger üst bandı", "20 dönem ortalama + 2 standart sapma",
                    com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, bands.map { it.second }, bands.map { labels[it.first] }, 155, suffix = if (asset.currency == "TRY") " ₺" else " $")
                addAnalyticsChart(technical, symbol(asset) + " • Bollinger alt bandı", "20 dönem ortalama − 2 standart sapma",
                    com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, bands.map { it.third }, bands.map { labels[it.first] }, 155, suffix = if (asset.currency == "TRY") " ₺" else " $")
            }
            val rsiValues = rsi(prices)
            if (rsiValues.size >= 2) addAnalyticsChart(technical, symbol(asset) + " • RSI 14", "30 altı aşırı satım • 70 üstü aşırı alım",
                com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, rsiValues, labels.takeLast(rsiValues.size), 160)
            if (prices.size >= 26) {
                val macd = ema(prices, 12).zip(ema(prices, 26)).map { it.first - it.second }
                addAnalyticsChart(technical, symbol(asset) + " • MACD", "EMA 12 − EMA 26 momentum göstergesi",
                    com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, macd, labels, 160)
            }
        }
        // 6. Daily market movers
        val todayStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dailyAssetMoves = active.mapNotNull { asset ->
            val previous = snapshotsByAsset[asset.id].orEmpty()
                .filter { it.snapshotDate < todayStart }
                .maxByOrNull { it.snapshotDate } ?: return@mapNotNull null
            val currentPrice = asset.lastPrice ?: return@mapNotNull null
            val nativeChange = (currentPrice - previous.price) * asset.quantity
            val tryChange = toTry(nativeChange, asset.currency) ?: return@mapNotNull null
            if (!tryChange.isFinite()) null else symbol(asset) to tryChange
        }.sortedByDescending { it.second }
        if (dailyAssetMoves.isNotEmpty()) {
            val movers = addAnalyticsSection(container, "06 • Günlük piyasa hareketleri", "Önceki günlük fiyat kaydına göre fiyat kaynaklı K/Z • TRY", R.color.portfolio_orange)
            val winners = dailyAssetMoves.filter { it.second > 0.0 }.take(10)
            val losers = dailyAssetMoves.filter { it.second < 0.0 }.sortedBy { it.second }.take(10)
            if (winners.isNotEmpty()) addAnalyticsChart(movers, "Günlük en çok yükselen 10", "Pozisyon miktarıyla ağırlıklandırılmış katkı", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, winners.map { it.second }, winners.map { it.first }, maxOf(175, winners.size * 33 + 24), suffix = " ₺")
            if (losers.isNotEmpty()) addAnalyticsChart(movers, "Günlük en çok düşen 10", "Pozisyon miktarıyla ağırlıklandırılmış katkı", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, losers.map { it.second }, losers.map { it.first }, maxOf(175, losers.size * 33 + 24), suffix = " ₺")
        }



        // 7. Period performance and risk
        val periodSection = addAnalyticsSection(container, "07 • Dönemsel performans ve risk", "Aylık getiri, oynaklık ve varlıkların portföye katkısı", R.color.portfolio_orange)
        val monthlyEnds = history.groupBy { SimpleDateFormat("yyyy-MM", Locale.ROOT).format(Date(it.snapshotDate)) }
            .values.mapNotNull { rows -> rows.maxByOrNull { it.snapshotDate } }.sortedBy { it.snapshotDate }
        val monthlyReturns = monthlyEnds.zipWithNext().mapNotNull { (a, b) ->
            if (a.marketValue > 0.0) dayLabel(b.snapshotDate) to ((b.marketValue / a.marketValue) - 1.0) * 100.0 else null
        }
        if (monthlyReturns.isNotEmpty()) addAnalyticsChart(periodSection, "Aylık portföy değişimi", "Ay sonu snapshot değerlerine göre • nakit akışları dahil", com.portfolio.app.ui.chart.PortfolioChartView.Type.BAR, monthlyReturns.map { it.second }, monthlyReturns.map { it.first }, 190, suffix = "%")
        val rollingVolatility = returns.windowed(14, 1).map { window ->
            val mean = window.average()
            val variance14 = if (window.size > 1) window.sumOf { (it - mean) * (it - mean) } / (window.size - 1) else 0.0
            kotlin.math.sqrt(variance14) * kotlin.math.sqrt(252.0) * 100.0
        }
        if (rollingVolatility.size >= 2) addAnalyticsChart(periodSection, "14 günlük hareketli volatilite", "Günlük getirilerin örnek standart sapması • yıllıklandırılmış", com.portfolio.app.ui.chart.PortfolioChartView.Type.LINE, rollingVolatility, historyLabels.takeLast(rollingVolatility.size), 175, suffix = "%")
        val assetPeriodReturns = active.mapNotNull { asset ->
            val rows = snapshotsByAsset[asset.id].orEmpty().sortedBy { it.snapshotDate }
            val first = rows.firstOrNull() ?: return@mapNotNull null
            val last = rows.lastOrNull() ?: return@mapNotNull null
            if (first.price <= 0.0 || rows.size < 2) null else symbol(asset) to ((last.price / first.price) - 1.0) * 100.0
        }.sortedByDescending { it.second }
        if (assetPeriodReturns.isNotEmpty()) {
            val winners = assetPeriodReturns.take(10)
            val losers = assetPeriodReturns.sortedBy { it.second }.take(10)
            addAnalyticsChart(periodSection, "Kayıtlı dönemde en iyi 10 varlık", "İlk ve son fiyat snapshot'ı arasındaki değişim", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, winners.map { it.second }, winners.map { it.first }, maxOf(175, winners.size * 33 + 24), suffix = "%")
            addAnalyticsChart(periodSection, "Kayıtlı dönemde en zayıf 10 varlık", "İlk ve son fiyat snapshot'ı arasındaki değişim", com.portfolio.app.ui.chart.PortfolioChartView.Type.HORIZONTAL_BAR, losers.map { it.second }, losers.map { it.first }, maxOf(175, losers.size * 33 + 24), suffix = "%")
        }

        container.addView(TextView(this).apply {
            text = "Not: Birleşik grafiklerde USD ve USDT güncel USD/TRY ile TRY'ye çevrilir. Teknik göstergeler yalnızca cihazda kayıtlı fiyat geçmişinden hesaplanır; geçmiş veri tahmin edilmez."
            textSize = 11f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(dp(4), dp(14), dp(4), dp(24))
        })
        finishAnalyticsTabs(tabs)

    }

    private fun writeExcel(uri: Uri?) {
        if (uri == null) return
        val assets = currentAssets.toList()
        val trades = currentTrades.toList()
        val dividends = currentDividends.toList()
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { output -> ExcelExporter.write(output, assets, trades, dividends) }
                        ?: error("Dosya yazma akışı açılamadı.")
                }
            }
            result.onSuccess { Toast.makeText(this@MainActivity, "Excel yedeği kaydedildi (${assets.size} varlık, ${trades.size} işlem).", Toast.LENGTH_LONG).show() }
                .onFailure { error -> Toast.makeText(this@MainActivity, "Excel oluşturulamadı: ${error.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun writePdf(uri: Uri?) {
        if (uri == null) return
        val assets = currentAssets.toList()
        val trades = currentTrades.toList()
        val dividends = currentDividends.toList()
        val usdTry = currentRates.firstOrNull { it.title.equals("Dolar / TL", true) }?.value
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { output -> PdfExporter.write(output, assets, trades, dividends, usdTry) }
                        ?: error("PDF dosya akışı açılamadı.")
                }
            }
            result.onSuccess { Toast.makeText(this@MainActivity, "PDF portföy raporu kaydedildi.", Toast.LENGTH_LONG).show() }
                .onFailure { error -> Toast.makeText(this@MainActivity, "PDF oluşturulamadı: ${error.message}", Toast.LENGTH_LONG).show() }
        }
    }

    override fun onDestroy() {
        analyticsRenderHandler.removeCallbacks(analyticsRenderTask)
        dashboardChartHandler.removeCallbacks(dashboardChartTask)
        clockHandler.removeCallbacks(clockUpdate)
        super.onDestroy()
    }

    private fun pageTitle(id: Int) = when (id) {
        NAV_ASSETS -> "Portföyüm"
        NAV_TRADES -> "İşlem geçmişi"
        NAV_DIVIDENDS -> "Temettüler"
        NAV_ANALYTICS -> "Portföy analizi"
        NAV_MORE -> "Diğer sayfalar"
        NAV_CATEGORIES -> "Kategori dağılımı"
        NAV_BROKERS -> "Aracı kurum dağılımı"
        NAV_IMPORT -> "Excel içe aktarma"
        NAV_BIST -> "Borsa • BIST ve ABD"
        NAV_CRYPTO -> "Kripto varlıklar"
        NAV_RATES -> "Güncel kurlar"
        else -> "Raporlar ve dışa aktarma"
    }

    private fun actionButton(label: String, colorRes: Int, onClick: () -> Unit) =
        MaterialButton(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.rgb(8, 17, 31))
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, colorRes))
            cornerRadius = dp(14)
            minHeight = dp(52)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply {
                bottomMargin = dp(10)
            }
        }

    private fun tradeTypeLabel(action: String) = when(action) {
        "BUY" -> "ALIŞ"
        "SELL" -> "SATIŞ"
        "CASH_IN" -> "PARA GİRİŞİ"
        "CASH_OUT" -> "PARA ÇIKIŞI"
        "TRANSFER" -> "TRANSFER"
        "DIVIDEND" -> "TEMETTÜ"
        else -> action
    }

    private fun categoryLabel(value: String) = when (value.uppercase(Locale.ROOT)) {
        "STOCK", "BIST", "HISSE" -> "Hisse (BIST)"
        "US_STOCK" -> "Amerikan Borsaları"
        "FUND" -> "Yatırım Fonu"
        "CRYPTO" -> "Kripto"
        "FX" -> "Döviz"
        "GOLD" -> "Altın"
        "COMMODITY" -> "Emtia"
        "BOND" -> "Tahvil / Bono"
        "BANK" -> "Banka"
        "CASH" -> "Nakit"
        else -> "Diğer"
    }

    private fun showClassificationDialog() {
        if (currentAssets.isEmpty()) {
            Toast.makeText(this, "Önce portföye varlık ekleyin.", Toast.LENGTH_LONG).show()
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        fun label(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            textSize = 12f
            setPadding(0, dp(8), 0, dp(4))
        }
        val assetSpinner = android.widget.Spinner(this)
        assetSpinner.adapter = android.widget.ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            currentAssets.map { "${it.ticker} — ${it.name}" }
        )
        val categoryCodes = listOf("STOCK", "US_STOCK", "FUND", "CRYPTO", "FX", "GOLD", "COMMODITY", "BOND", "BANK", "CASH", "OTHER")
        val categoryLabels = listOf("Hisse (BIST)", "Amerikan Borsaları", "Yatırım Fonu", "Kripto Para", "Döviz", "Altın", "Emtia", "Tahvil / Bono", "Banka", "Nakit", "Diğer")
        val categorySpinner = android.widget.Spinner(this)
        categorySpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, categoryLabels)
        val brokerNames = listOf("Belirtilmedi", "İş Yatırım", "Garanti BBVA Yatırım", "Yapı Kredi Yatırım", "Ak Yatırım", "Ziraat Yatırım", "QNB Invest", "Midas", "PhillipCapital", "A1 Capital", "Diğer")
        val brokerSpinner = android.widget.Spinner(this)
        brokerSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, brokerNames)
        val customBroker = android.widget.EditText(this).apply { hint = "Diğer aracı kurum adı" }
        box.addView(label("Varlık"))
        box.addView(assetSpinner)
        box.addView(label("Kategori"))
        box.addView(categorySpinner)
        box.addView(label("Aracı kurum"))
        box.addView(brokerSpinner)
        box.addView(customBroker)
        fun syncSelection() {
            val selected = currentAssets[assetSpinner.selectedItemPosition.coerceIn(0, currentAssets.lastIndex)]
            categorySpinner.setSelection(categoryCodes.indexOf(selected.category).coerceAtLeast(0))
            val brokerIndex = brokerNames.indexOf(selected.broker)
            brokerSpinner.setSelection(if (brokerIndex >= 0) brokerIndex else brokerNames.lastIndex)
            customBroker.setText(if (brokerIndex < 0) selected.broker else "")
        }
        assetSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = syncSelection()
        }
        syncSelection()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Varlık sınıflandırma")
            .setView(box)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val asset = currentAssets[assetSpinner.selectedItemPosition.coerceIn(0, currentAssets.lastIndex)]
                val brokerChoice = brokerNames[brokerSpinner.selectedItemPosition.coerceIn(0, brokerNames.lastIndex)]
                val broker = if (brokerChoice == "Diğer") customBroker.text.toString().trim().ifBlank { "Belirtilmedi" } else brokerChoice
                viewModel.classifyAsset(asset.id, categoryCodes[categorySpinner.selectedItemPosition], broker) { result ->
                    runOnUiThread {
                        result.onSuccess { Toast.makeText(this, "Kategori ve aracı kurum güncellendi.", Toast.LENGTH_LONG).show() }
                            .onFailure { Toast.makeText(this, "Güncelleme başarısız: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }.show()
    }

    private fun showAddTransactionDialog() {
        if (currentAssets.isEmpty()) {
            Toast.makeText(this, "İşlem eklemeden önce bir varlık oluşturun.", Toast.LENGTH_LONG).show()
            showAddAssetDialog()
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val actionCodes = listOf("BUY", "SELL", "CASH_IN", "CASH_OUT", "TRANSFER", "DIVIDEND")
        val actionLabels = listOf("Alış", "Satış", "Para Girişi", "Para Çıkışı", "Transfer", "Temettü")
        val typeSpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, actionLabels)
        }
        var selectableAssets = currentAssets
        val assetSpinner = android.widget.Spinner(this)
        fun refreshAssets(items: List<AssetEntity>) {
            selectableAssets = items
            assetSpinner.adapter = android.widget.ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                items.map { "${it.ticker} — ${it.name} (${it.currency} • ${it.broker})" }
            )
        }
        refreshAssets(currentAssets)
        fun field(hintText: String) = android.widget.EditText(this).apply {
            hint = hintText
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val quantity = field("Miktar / tutar")
        val price = field("Birim fiyat")
        val fee = field("Komisyon / stopaj")
        val destination = android.widget.EditText(this).apply {
            hint = "Hedef hesap / aracı kurum"
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        val note = android.widget.EditText(this).apply {
            hint = "Açıklama / not (isteğe bağlı)"
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        fun label(value: String) = TextView(this).apply {
            text = value
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(0, dp(8), 0, dp(2))
        }
        box.addView(label("İşlem türü"))
        box.addView(typeSpinner)
        box.addView(label("Varlık / hesap"))
        box.addView(assetSpinner)
        box.addView(quantity)
        box.addView(price)
        box.addView(fee)
        box.addView(destination)
        box.addView(note)

        fun updateFields() {
            val action = actionCodes[typeSpinner.selectedItemPosition.coerceIn(0, actionCodes.lastIndex)]
            val cashAction = action == "CASH_IN" || action == "CASH_OUT"
            val eligible = if (cashAction) currentAssets.filter {
                it.category.equals("CASH", true) || it.category.equals("BANK", true) || it.ticker.equals("TRY", true) || it.ticker.equals("USD", true)
            } else currentAssets
            refreshAssets(eligible.ifEmpty { currentAssets })
            quantity.visibility = if (action == "TRANSFER") View.GONE else View.VISIBLE
            price.visibility = if (action in setOf("BUY", "SELL")) View.VISIBLE else View.GONE
            fee.visibility = if (action in setOf("BUY", "SELL", "DIVIDEND")) View.VISIBLE else View.GONE
            destination.visibility = if (action == "TRANSFER") View.VISIBLE else View.GONE
            quantity.hint = when (action) {
                "CASH_IN", "CASH_OUT" -> "Tutar (${selectableAssets.firstOrNull()?.currency ?: "TRY"})"
                "DIVIDEND" -> "Brüt temettü tutarı"
                else -> "Miktar"
            }
            price.hint = "Birim fiyat (${selectableAssets.firstOrNull()?.currency ?: "TRY"})"
            fee.hint = if (action == "DIVIDEND") "Stopaj oranı (%)" else "Komisyon / masraf"
            if (action == "DIVIDEND" && fee.text.isNullOrBlank()) fee.setText("0")
            if (action == "BUY" || action == "SELL") {
                quantity.hint = if (action == "BUY") "Alınacak miktar" else "Satılacak miktar"
            }
        }
        typeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = updateFields()
        }
        updateFields()

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Yeni işlem")
            .setView(box)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val action = actionCodes[typeSpinner.selectedItemPosition.coerceIn(0, actionCodes.lastIndex)]
                val asset = selectableAssets.getOrNull(assetSpinner.selectedItemPosition)
                if (asset == null) {
                    Toast.makeText(this, "İşlem için uygun varlık seçin.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val qtyOrAmount = parseNumber(quantity.text.toString())
                val unitPrice = parseNumber(price.text.toString())
                val commission = parseNumber(fee.text.toString()) ?: 0.0
                val memo = note.text.toString().trim()
                when (action) {
                    "BUY" -> {
                        if (qtyOrAmount == null || qtyOrAmount <= 0.0 || unitPrice == null || unitPrice < 0.0 || commission < 0.0) {
                            Toast.makeText(this, "Alış miktarı, birim fiyat ve komisyonu kontrol edin.", Toast.LENGTH_LONG).show()
                        } else viewModel.buyAsset(asset, qtyOrAmount, unitPrice, commission, memo) { result ->
                            runOnUiThread {
                                result.onSuccess { Toast.makeText(this, "Alış işlemi kaydedildi.", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(this, it.message ?: "Alış kaydedilemedi.", Toast.LENGTH_LONG).show() }
                            }
                        }
                    }
                    "SELL" -> {
                        if (qtyOrAmount == null || qtyOrAmount <= 0.0 || unitPrice == null || unitPrice < 0.0 || commission < 0.0) {
                            Toast.makeText(this, "Satış miktarı, birim fiyat ve komisyonu kontrol edin.", Toast.LENGTH_LONG).show()
                        } else viewModel.sellAsset(asset.id, qtyOrAmount, unitPrice, commission, memo.ifBlank { "Satış işlemi" }) { result ->
                            runOnUiThread {
                                result.onSuccess { Toast.makeText(this, "Satış işlemi kaydedildi.", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(this, it.message ?: "Satış kaydedilemedi.", Toast.LENGTH_LONG).show() }
                            }
                        }
                    }
                    "CASH_IN", "CASH_OUT" -> {
                        if (qtyOrAmount == null || qtyOrAmount <= 0.0) {
                            Toast.makeText(this, "Pozitif bir tutar girin.", Toast.LENGTH_LONG).show()
                        } else viewModel.addCashFlow(asset.id, action, qtyOrAmount, memo) { result ->
                            runOnUiThread {
                                result.onSuccess { Toast.makeText(this, if (action == "CASH_IN") "Para girişi kaydedildi." else "Para çıkışı kaydedildi.", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(this, it.message ?: "Para hareketi kaydedilemedi.", Toast.LENGTH_LONG).show() }
                            }
                        }
                    }
                    "TRANSFER" -> {
                        val target = destination.text.toString().trim()
                        if (target.isBlank()) {
                            Toast.makeText(this, "Hedef hesap / aracı kurum girin.", Toast.LENGTH_LONG).show()
                        } else viewModel.transferAsset(asset.id, target, memo) { result ->
                            runOnUiThread {
                                result.onSuccess { Toast.makeText(this, "Transfer kaydedildi.", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(this, it.message ?: "Transfer kaydedilemedi.", Toast.LENGTH_LONG).show() }
                            }
                        }
                    }
                    "DIVIDEND" -> {
                        val gross = qtyOrAmount
                        if (gross == null || gross <= 0.0 || commission !in 0.0..100.0) {
                            Toast.makeText(this, "Pozitif brüt temettü ve %0–100 stopaj oranı girin.", Toast.LENGTH_LONG).show()
                        } else {
                            viewModel.addDividend(asset.ticker, gross, commission, asset.currency, memo, asset.broker)
                            Toast.makeText(this, "Temettü işlemi kaydediliyor.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }.show()
    }

    private fun renderTrades(trades: List<TradeEntity>, assets: List<AssetEntity>) {
        if (trades.isEmpty()) { binding.tvTradeHistory.text = "Henüz işlem bulunmuyor."; return }
        val symbols = assets.associateBy { it.id }
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        binding.tvTradeHistory.text = trades.take(12).joinToString("\n\n") { trade ->
            val symbol = symbols[trade.assetId]?.ticker ?: "Varlık #${trade.assetId}"
            val type = tradeTypeLabel(trade.action)
            val amount = trade.quantity * trade.unitPrice
            val result = if (trade.action == "SELL") "\nGerçekleşen K/Z: ${currency(trade.realizedProfit, trade.currency)}" else if (trade.action == "DIVIDEND") "\nNet temettü: ${currency(trade.quantity * trade.unitPrice - trade.fee, trade.currency)}" else ""
            "${dateFormat.format(Date(trade.executedAt))}  •  $type $symbol\n${formatNumber(trade.quantity)} × ${currency(trade.unitPrice, trade.currency)} = ${currency(amount, trade.currency)}\n${if (trade.action == "DIVIDEND") "Stopaj" else "Komisyon"}: ${currency(trade.fee, trade.currency)}$result"
        }
    }

    private fun renderAssetManagement() {
        val list = pageLists[NAV_ASSETS] ?: return
        list.removeAllViews()
        if (currentAssets.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Henüz varlık yok. Üstteki Varlık ekle butonunu kullanın."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(12), 0, dp(12))
            })
            return
        }
        val filteredAssets = currentAssets.filter { asset ->
            val query = assetSearchQuery.trim()
            val matchesQuery = query.isBlank() ||
                asset.ticker.contains(query, true) ||
                asset.name.contains(query, true) ||
                asset.notes.contains(query, true) ||
                asset.marketSymbol.contains(query, true)
            val brokerQuery = assetBrokerQuery.trim()
            val matchesBroker = brokerQuery.isBlank() ||
                asset.broker.contains(brokerQuery, true) ||
                asset.portfolioName.contains(brokerQuery, true)
            val matchesCategory = assetCategoryFilter == "Tümü" || categoryLabel(asset.category) == assetCategoryFilter
            val matchesCurrency = assetCurrencyFilter == "Tümü" || asset.currency.equals(assetCurrencyFilter, true)
            val currentPrice = asset.lastPrice
            val pnl = ((currentPrice ?: asset.costPrice) - asset.costPrice) * asset.quantity
            val matchesPerformance = when (assetPerformanceFilter) {
                "Kârda" -> asset.quantity > 0.0 && pnl > 1e-8
                "Zararda" -> asset.quantity > 0.0 && pnl < -1e-8
                "Fiyatı yok" -> currentPrice == null || currentPrice <= 0.0
                "Sıfır bakiye" -> asset.quantity <= 0.0
                else -> true
            }
            matchesQuery && matchesBroker && matchesCategory && matchesCurrency && matchesPerformance
        }
        list.addView(TextView(this).apply {
            text = "${filteredAssets.size} / ${currentAssets.size} varlık gösteriliyor"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_green))
            setPadding(0, dp(8), 0, dp(10))
        })
        if (filteredAssets.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Seçili filtrelerle eşleşen varlık bulunamadı. Filtreleri 'Tümü' konumuna getirin veya arama alanlarını temizleyin."
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(12), 0, dp(16))
            })
            return
        }
        filteredAssets.forEach { asset ->
            val card = com.google.android.material.card.MaterialCardView(this).apply {
                radius = dp(16).toFloat()
                setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.portfolio_blue)))
                strokeWidth = dp(1)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
            val price = asset.lastPrice ?: asset.costPrice
            val value = asset.quantity * price
            val pnl = (price - asset.costPrice) * asset.quantity
            val pnlPercent = if (asset.costPrice > 0.0) (price / asset.costPrice - 1.0) * 100.0 else 0.0
            column.addView(TextView(this).apply {
                text = "${asset.ticker} — ${asset.name}"
                textSize = 16f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_text))
            })
            column.addView(TextView(this).apply {
                text = "${categoryLabel(asset.category)} • ${asset.broker}\nMiktar: ${formatNumber(asset.quantity)} • Ort. maliyet: ${currency(asset.costPrice, asset.currency)}\nSon fiyat: ${currency(price, asset.currency)} • Piyasa değeri: ${currency(value, asset.currency)}\nK/Z: ${currency(pnl, asset.currency)} (${String.format(Locale("tr", "TR"), "%+.2f%%", pnlPercent)})\nKaynak: ${sourceLabel(asset.priceSource)}"
                textSize = 12.5f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
                setPadding(0, dp(6), 0, dp(10))
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(actionButton("Düzenle", R.color.portfolio_blue) { showEditAssetDialog(asset) }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
            actions.addView(actionButton("Sil", R.color.portfolio_orange) {
                androidx.appcompat.app.AlertDialog.Builder(this@MainActivity).setTitle("Varlığı sil")
                    .setMessage("${asset.ticker} varlığı ve ilişkili işlem/temettü kayıtları silinecek. Devam edilsin mi?")
                    .setNegativeButton("Vazgeç", null).setPositiveButton("Sil") { _, _ -> viewModel.deleteAsset(asset) }.show()
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
            column.addView(actions); card.addView(column); list.addView(card)
        }
    }

    private fun renderTradeManagement() {
        val list = pageLists[NAV_TRADES] ?: return
        list.removeAllViews()
        if (currentTrades.isEmpty()) {
            list.addView(TextView(this).apply { text = "Henüz işlem yok. Alış, satış veya temettü kaydı ekleyebilirsiniz."; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(12), 0, dp(12)) })
            return
        }
        val assets = currentAssets.associateBy { it.id }
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val filteredTrades = currentTrades.filter { trade ->
            val asset = assets[trade.assetId]
            val symbol = asset?.ticker ?: "Varlık #${trade.assetId}"
            val actionLabel = when (trade.action) {
                "BUY" -> "Alış"; "SELL" -> "Satış"; "CASH_IN" -> "Para Girişi"
                "CASH_OUT" -> "Para Çıkışı"; "TRANSFER" -> "Transfer"; "DIVIDEND" -> "Temettü"
                else -> trade.action
            }
            val matchesAction = tradeActionFilter == "Tümü" || actionLabel == tradeActionFilter
            val matchesCurrency = tradeCurrencyFilter == "Tümü" || trade.currency.equals(tradeCurrencyFilter, true)
            val query = tradeSearchQuery.trim()
            val matchesQuery = query.isBlank() || symbol.contains(query, true) || asset?.name.orEmpty().contains(query, true) || asset?.broker.orEmpty().contains(query, true) || trade.note.contains(query, true)
            val now = System.currentTimeMillis()
            val dateCutoff = when (tradeDateFilter) { "7 gün" -> now - 7L * 86_400_000L; "30 gün" -> now - 30L * 86_400_000L; "90 gün" -> now - 90L * 86_400_000L; "Bu yıl" -> java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_YEAR, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis; else -> Long.MIN_VALUE }
            val matchesDate = trade.executedAt >= dateCutoff
            matchesAction && matchesCurrency && matchesQuery && matchesDate
        }
        if (filteredTrades.isEmpty()) list.addView(TextView(this).apply { text = "Seçili filtrelerle eşleşen işlem bulunamadı."; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(12), 0, dp(12)) })
        filteredTrades.forEach { trade ->
            val symbol = assets[trade.assetId]?.ticker ?: "Varlık #${trade.assetId}"
            val card = com.google.android.material.card.MaterialCardView(this).apply {
                radius = dp(16).toFloat(); setCardBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_surface))
                setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, if (trade.action == "SELL") R.color.portfolio_orange else if (trade.action == "DIVIDEND") R.color.portfolio_purple else R.color.portfolio_green)))
                strokeWidth = dp(1); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
            column.addView(TextView(this).apply {
                text = "${tradeTypeLabel(trade.action)} • $symbol"
                textSize = 16f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(ContextCompat.getColor(this@MainActivity, if (trade.action == "SELL") R.color.portfolio_orange else if (trade.action == "DIVIDEND") R.color.portfolio_purple else R.color.portfolio_green))
            })
            column.addView(TextView(this).apply {
                text = "${dateFormat.format(Date(trade.executedAt))}\nMiktar: ${formatNumber(trade.quantity)} × ${currency(trade.unitPrice, trade.currency)}\n${if (trade.action == "DIVIDEND") "Stopaj" else "Komisyon"}: ${currency(trade.fee, trade.currency)}" +
                    if (trade.action == "SELL") "\nGerçekleşen K/Z: ${currency(trade.realizedProfit, trade.currency)}" else if (trade.action == "DIVIDEND") "\nNet temettü: ${currency(trade.quantity * trade.unitPrice - trade.fee, trade.currency)}" else ""
                textSize = 13f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(6), 0, dp(10))
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(actionButton("İşlemi düzenle", R.color.portfolio_blue) { showEditTradeDialog(trade) }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) })
            actions.addView(actionButton("Sil", R.color.portfolio_orange) {
                androidx.appcompat.app.AlertDialog.Builder(this@MainActivity).setTitle("İşlemi sil")
                    .setMessage("Bu işlem silinince varlık miktarı, ortalama maliyet ve gerçekleşen kâr/zarar yeniden hesaplanacak.")
                    .setNegativeButton("Vazgeç", null).setPositiveButton("Sil") { _, _ ->
                        viewModel.deleteTrade(trade.id) { result -> runOnUiThread {
                            result.onSuccess { Toast.makeText(this@MainActivity, "İşlem silindi ve portföy yeniden hesaplandı.", Toast.LENGTH_LONG).show() }
                                .onFailure { Toast.makeText(this@MainActivity, it.message ?: "İşlem silinemedi.", Toast.LENGTH_LONG).show() }
                        } }
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(6) })
            column.addView(actions); card.addView(column); list.addView(card)
        }
    }

    private fun showEditAssetDialog(asset: AssetEntity) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
        fun field(hint: String, value: String) = android.widget.EditText(this).apply { this.hint = hint; setText(value); isSingleLine = true }
        val metaDate = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val metadata = TextView(this).apply {
            text = "Varlık ID: ${asset.id}  •  Oluşturma: ${asset.createdAt?.let { metaDate.format(Date(it)) } ?: "—"}  •  Güncelleme: ${asset.updatedAt?.let { metaDate.format(Date(it)) } ?: "—"}"
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
        }
        box.addView(metadata)
        val name = field("Varlık adı", asset.name)
        val ticker = field("Görünen sembol", asset.ticker)
        val categories = listOf("STOCK", "US_STOCK", "FUND", "CRYPTO", "FX", "GOLD", "COMMODITY", "BOND", "BANK", "CASH", "OTHER")
        val labels = listOf("Hisse (BIST)", "Amerikan Borsaları", "Yatırım Fonu", "Kripto", "Döviz", "Altın", "Emtia", "Tahvil / Bono", "Banka", "Nakit", "Diğer")
        val category = android.widget.Spinner(this).apply { adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels); setSelection(categories.indexOf(asset.category).coerceAtLeast(0)) }
        val portfolioName = field("Hesap / aracı kurum (Excel: account)", asset.portfolioName.ifBlank { asset.broker })
        val marketSymbol = field("Veri sağlayıcı sembolü / sorgu terimi", asset.marketSymbol)
        val notes = field("Notlar", asset.notes)
        val currencyCodes = listOf("TRY", "USD", "USDT", "EUR", "GBP", "JPY", "RUB")
        val currencyLabels = listOf("Türk Lirası (TRY)", "ABD Doları (USD)", "Tether (USDT)", "Euro (EUR)", "İngiliz Sterlini (GBP)", "Japon Yeni (JPY)", "Rus Rublesi (RUB)")
        val currencySpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, currencyLabels)
            setSelection(currencyCodes.indexOf(asset.currency.uppercase()).coerceAtLeast(0))
            isEnabled = currentTrades.none { it.assetId == asset.id }
        }
        val sourceCodes = listOf("AUTO", "YAHOO_FINANCE", "COINGECKO", "FRANKFURTER", "BINANCE", "MANUAL")
        val sourceSpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Otomatik", "Yahoo Finance", "CoinGecko", "Frankfurter", "Binance Spot", "Elle giriş"))
            setSelection(sourceCodes.indexOf(asset.priceSource).coerceAtLeast(0))
        }
        val manualPrice = field("Güncel fiyat (elle kaynak seçilirse düzenlenir)", (asset.lastPrice ?: asset.costPrice).toString()).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            isEnabled = asset.priceSource == "MANUAL"
        }
        sourceSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                manualPrice.isEnabled = sourceCodes[position] == "MANUAL"
            }
        }
        val hasTrades = currentTrades.any { it.assetId == asset.id && it.applied }
        val quantity = field("Miktar", asset.quantity.toString()).apply { isEnabled = !hasTrades }
        val cost = field("Ortalama maliyet", asset.costPrice.toString()).apply { isEnabled = !hasTrades }
        box.addView(name); box.addView(ticker); box.addView(marketSymbol)
        box.addView(portfolioName); box.addView(notes)
        box.addView(TextView(this).apply { text = "Kategori"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, 0) })
        box.addView(category)
        box.addView(TextView(this).apply { text = "Para birimi"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, 0) })
        box.addView(currencySpinner)
        box.addView(TextView(this).apply { text = "Fiyat veri kaynağı"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, 0) })
        box.addView(sourceSpinner); box.addView(manualPrice)
        box.addView(quantity); box.addView(cost)
        if (hasTrades) {
            box.addView(TextView(this).apply {
                text = "İşlem geçmişi bulunduğu için miktar ve ortalama maliyet otomatik hesaplanır; bu alanlar yalnızca görüntülenir. Değişiklik için ilgili alış/satış işlemini düzenleyin."
                textSize = 12f; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(10), 0, 0)
            })
        }
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Varlığı düzenle").setView(box)
            .setNegativeButton("İptal", null).setPositiveButton("Kaydet") { _, _ ->
                val newName = name.text.toString().trim(); val newTicker = ticker.text.toString().trim().uppercase(Locale.ROOT)
                val newBroker = portfolioName.text.toString().trim().ifBlank { "Belirtilmedi" }
                if (newName.isBlank()) Toast.makeText(this, "Varlık adı boş olamaz.", Toast.LENGTH_LONG).show()
                else {
                    val newQuantity = if (hasTrades) null else parseNumber(quantity.text.toString())
                    val newCost = if (hasTrades) null else parseNumber(cost.text.toString())
                    if (!hasTrades && (newQuantity == null || newQuantity < 0.0 || newCost == null || newCost < 0.0)) {
                        Toast.makeText(this, "Miktar ve ortalama maliyeti kontrol edin.", Toast.LENGTH_LONG).show()
                        return@setPositiveButton
                    }
                    val currencyCode = currencyCodes[currencySpinner.selectedItemPosition]
                    val provider = sourceCodes[sourceSpinner.selectedItemPosition]
                    val manual = if (provider == "MANUAL") parseNumber(manualPrice.text.toString()) else null
                    if (provider == "MANUAL" && (manual == null || manual < 0.0)) {
                        Toast.makeText(this, "Elle giriş için geçerli güncel fiyat girin.", Toast.LENGTH_LONG).show()
                        return@setPositiveButton
                    }
                    viewModel.updateAssetDetails(asset.id, newName, newTicker, categories[category.selectedItemPosition], newBroker, newBroker, marketSymbol.text.toString(), notes.text.toString(), newQuantity, newCost, currencyCode, provider, manual) { result -> runOnUiThread {
                    result.onSuccess { Toast.makeText(this, "Varlık bilgileri güncellendi.", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(this, it.message ?: "Varlık güncellenemedi.", Toast.LENGTH_LONG).show() }
                } }
                }
            }.show()
    }

    private fun showEditTradeDialog(trade: TradeEntity) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0) }
        val tradeMetaDate = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        box.addView(TextView(this).apply {
            text = "İşlem ID: ${trade.id}  •  Varlık ID: ${trade.assetId}  •  Para birimi: ${trade.currency}\nKayıt tarihi: ${trade.createdAt?.let { tradeMetaDate.format(Date(it)) } ?: "—"}  •  Bakiye durumu: ${if (trade.applied) "Uygulandı" else "Yalnızca geçmiş kaydı"}\nGerçekleşen K/Z: ${currency(trade.realizedProfit, trade.currency)}  •  TRY karşılığı: ${currency(trade.realizedProfitTry, "TRY")}"
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted))
            setPadding(0, 0, 0, dp(8))
        })
        val actionCodes = listOf("BUY", "SELL", "CASH_IN", "CASH_OUT", "TRANSFER", "DIVIDEND")
        val action = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Alış", "Satış", "Para Girişi", "Para Çıkışı", "Transfer", "Temettü"))
            setSelection(actionCodes.indexOf(trade.action).coerceAtLeast(0))
        }
        val selectableAssets = currentAssets
        val assetSpinner = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                selectableAssets.map { "${it.ticker} — ${it.name} (${it.currency} • ${it.broker})" })
            setSelection(selectableAssets.indexOfFirst { it.id == trade.assetId }.coerceAtLeast(0))
        }
        fun field(hint: String, value: String) = android.widget.EditText(this).apply {
            this.hint = hint; setText(value); isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        var executedAt = trade.executedAt
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val dateButton = MaterialButton(this)
        dateButton.text = dateFormat.format(Date(executedAt))
        dateButton.isAllCaps = false
        dateButton.setTextColor(ContextCompat.getColor(this, R.color.portfolio_text))
        dateButton.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.portfolio_surface_alt))
        dateButton.setOnClickListener {
            val initial = java.util.Calendar.getInstance().apply { timeInMillis = executedAt }
            android.app.DatePickerDialog(this@MainActivity, { _, year, month, day ->
                android.app.TimePickerDialog(this@MainActivity, { _, hour, minute ->
                    executedAt = java.util.Calendar.getInstance().apply { set(year, month, day, hour, minute, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
                    dateButton.text = dateFormat.format(Date(executedAt))
                }, initial.get(java.util.Calendar.HOUR_OF_DAY), initial.get(java.util.Calendar.MINUTE), true).show()
            }, initial.get(java.util.Calendar.YEAR), initial.get(java.util.Calendar.MONTH), initial.get(java.util.Calendar.DAY_OF_MONTH)).show()
        }
        val quantity = field(if (trade.action == "DIVIDEND") "Adet / hisse başı temettü" else "Miktar", trade.quantity.toString())
        val price = field(if (trade.action == "DIVIDEND") "Hisse başı temettü" else "Birim fiyat", trade.unitPrice.toString())
        val fee = field(if (trade.action == "DIVIDEND") "Toplam stopaj tutarı" else "Komisyon", trade.fee.toString())
        val note = android.widget.EditText(this).apply { hint = "Not"; setText(trade.note); isSingleLine = true; inputType = android.text.InputType.TYPE_CLASS_TEXT }
        box.addView(TextView(this).apply { text = "İşlem türü"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)) })
        box.addView(action)
        box.addView(TextView(this).apply { text = "Varlık / hesap"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, dp(2)) })
        box.addView(assetSpinner)
        box.addView(TextView(this).apply { text = "İşlem tarihi ve saati"; setTextColor(ContextCompat.getColor(this@MainActivity, R.color.portfolio_muted)); setPadding(0, dp(8), 0, dp(2)) }); box.addView(dateButton); box.addView(quantity); box.addView(price); box.addView(fee); box.addView(note)
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("İşlemi düzenle").setView(box)
            .setNegativeButton("İptal", null).setPositiveButton("Kaydet") { _, _ ->
                val qty = parseNumber(quantity.text.toString()); val unitPrice = parseNumber(price.text.toString()); val commission = parseNumber(fee.text.toString()) ?: 0.0
                if (qty == null || qty <= 0.0 || unitPrice == null || unitPrice < 0.0 || commission < 0.0) Toast.makeText(this, "Miktar, fiyat ve komisyon değerlerini kontrol edin.", Toast.LENGTH_LONG).show()
                else if (actionCodes[action.selectedItemPosition] == "DIVIDEND" && commission > qty * unitPrice) Toast.makeText(this, "Stopaj brüt temettü tutarından yüksek olamaz.", Toast.LENGTH_LONG).show()
                else {
                    val selectedAsset = selectableAssets.getOrNull(assetSpinner.selectedItemPosition)
                    if (selectedAsset == null) {
                        Toast.makeText(this, "Bir varlık seçin.", Toast.LENGTH_LONG).show()
                        return@setPositiveButton
                    }
                    viewModel.editTrade(trade.id, selectedAsset.id, actionCodes[action.selectedItemPosition], qty, unitPrice, commission, note.text.toString(), executedAt) { result ->
                        runOnUiThread {
                            result.onSuccess { Toast.makeText(this, "İşlem güncellendi; portföy ve kâr/zarar yeniden hesaplandı.", Toast.LENGTH_LONG).show() }
                                .onFailure { Toast.makeText(this, it.message ?: "İşlem güncellenemedi.", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            }.show()
    }

    private fun setupRecyclerView() {
        assetAdapter = AssetAdapter({ asset -> viewModel.deleteAsset(asset) }, { asset -> showEditAssetDialog(asset) })
        binding.recyclerViewAssets.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = assetAdapter
            isNestedScrollingEnabled = false
        }
    }

    private fun parseNumber(raw: String) = raw.trim().replace(" ", "").replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() }
    private fun formatNumber(value: Double) = NumberFormat.getNumberInstance(Locale("tr", "TR")).format(value)
    private fun currency(value: Double, code: String = "TRY"): String {
        val normalized = code.uppercase(Locale.ROOT)
        val currencyUnit = runCatching { java.util.Currency.getInstance(normalized) }.getOrNull()
        return if (currencyUnit != null) {
            NumberFormat.getCurrencyInstance(Locale("tr", "TR")).apply { currency = currencyUnit }.format(value)
        } else {
            "$normalized " + NumberFormat.getNumberInstance(Locale("tr", "TR")).format(value)
        }
    }
    private fun sourceLabel(source: String) = when(source.uppercase()) { "YAHOO_FINANCE" -> "Yahoo Finance"; "COINGECKO" -> "CoinGecko"; "BINANCE" -> "Binance"; "FRANKFURTER" -> "Frankfurter"; "MANUAL" -> "Elle giriş"; else -> "Otomatik" }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val NAV_HOME = 1
        private const val NAV_ASSETS = 2
        private const val NAV_TRADES = 3
        private const val NAV_DIVIDENDS = 4
        private const val NAV_ANALYTICS = 5
        private const val NAV_EXPORT = 6
        private const val NAV_MORE = 7
        private const val NAV_CATEGORIES = 8
        private const val NAV_BROKERS = 9
        private const val NAV_IMPORT = 10
        private const val NAV_BIST = 11
        private const val NAV_CRYPTO = 12
        private const val NAV_RATES = 13
    }
}

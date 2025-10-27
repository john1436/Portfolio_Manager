package com.example.portfoliomanager

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import kotlin.math.abs

// Data Models
data class Stock(
    val id: String = System.currentTimeMillis().toString(),
    var companyName: String,
    var ticker: String,
    var quantity: Double,
    var avgBuyPrice: Double,
    var currentPrice: Double,
    var sector: String
) {
    val investedAmount: Double get() = quantity * avgBuyPrice
    val currentValue: Double get() = quantity * currentPrice
    val gainLoss: Double get() = currentValue - investedAmount
    val gainLossPercent: Double get() = if (investedAmount > 0) (gainLoss / investedAmount) * 100 else 0.0

    fun toJSON(): JSONObject = JSONObject().apply {
        put("id", id)
        put("companyName", companyName)
        put("ticker", ticker)
        put("quantity", quantity)
        put("avgBuyPrice", avgBuyPrice)
        put("currentPrice", currentPrice)
        put("sector", sector)
    }

    companion object {
        fun fromJSON(json: JSONObject): Stock = Stock(
            id = json.getString("id"),
            companyName = json.getString("companyName"),
            ticker = json.getString("ticker"),
            quantity = json.getDouble("quantity"),
            avgBuyPrice = json.getDouble("avgBuyPrice"),
            currentPrice = json.getDouble("currentPrice"),
            sector = json.getString("sector")
        )
    }
}

data class SectorTarget(
    var sectorName: String,
    var targetPercent: Double = 0.0
) {
    fun toJSON(): JSONObject = JSONObject().apply {
        put("sectorName", sectorName)
        put("targetPercent", targetPercent)
    }

    companion object {
        fun fromJSON(json: JSONObject): SectorTarget = SectorTarget(
            sectorName = json.getString("sectorName"),
            targetPercent = json.getDouble("targetPercent")
        )
    }
}

// Main Activity
class MainActivity : AppCompatActivity() {
    private val stocks = mutableListOf<Stock>()
    private val sectorTargets = mutableMapOf<String, Double>()
    private val df = DecimalFormat("#,##0.00")
    private val dfPercent = DecimalFormat("#,##0.0")

    private lateinit var tabLayout: TabLayout
    private lateinit var portfolioView: View
    private lateinit var stocksView: View
    private lateinit var fab: FloatingActionButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadData()
        setupUI()
    }

    private fun setupUI() {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Tab Layout
        tabLayout = TabLayout(this).apply {
            addTab(newTab().setText("📊 Portfolio"))
            addTab(newTab().setText("💼 Stocks"))
            tabGravity = TabLayout.GRAVITY_FILL
        }

        // Portfolio View
        portfolioView = createPortfolioView()

        // Stocks View
        stocksView = createStocksView()
        stocksView.visibility = View.GONE

        // FAB
        fab = FloatingActionButton(this).apply {
            setImageResource(android.R.drawable.ic_input_add)
            visibility = View.GONE
            setOnClickListener { showAddStockDialog() }
        }

        val contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(portfolioView)
            addView(stocksView)

            val fabParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
                setMargins(16.dp, 16.dp, 16.dp, 16.dp)
            }
            addView(fab, fabParams)
        }

        mainLayout.addView(tabLayout)
        mainLayout.addView(contentFrame)

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                when (tab.position) {
                    0 -> {
                        portfolioView.visibility = View.VISIBLE
                        stocksView.visibility = View.GONE
                        fab.visibility = View.GONE
                        refreshPortfolioView()
                    }
                    1 -> {
                        portfolioView.visibility = View.GONE
                        stocksView.visibility = View.VISIBLE
                        fab.visibility = View.VISIBLE
                        refreshStocksView()
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        setContentView(mainLayout)
    }

    private fun createPortfolioView(): View {
        val scrollView = ScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 16.dp, 16.dp, 16.dp)
        }

        // Summary Cards Container
        val summaryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            id = View.generateViewId()
        }
        container.addView(summaryContainer)

        // Pie Chart
        val pieChart = PieChart(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                300.dp
            ).apply { setMargins(0, 16.dp, 0, 16.dp) }
            id = View.generateViewId()
            setUsePercentValues(true)
            description.isEnabled = false
            setDrawEntryLabels(true)
            legend.isEnabled = true
        }
        container.addView(pieChart)

        // Sector & Stock List
        val sectorStockList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            id = View.generateViewId()
        }
        container.addView(sectorStockList)

        // Recommendations
        val recommendationsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            id = View.generateViewId()
        }
        container.addView(recommendationsContainer)

        scrollView.addView(container)
        return scrollView
    }

    private fun createStocksView(): View {
        val container = FrameLayout(this)

        val recyclerView = RecyclerView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = LinearLayoutManager(this@MainActivity)
            id = View.generateViewId()
        }

        container.addView(recyclerView)
        return container
    }

    private fun refreshPortfolioView() {
        val container = (portfolioView as ScrollView).getChildAt(0) as LinearLayout

        // Update Summary Cards
        val summaryContainer = container.getChildAt(0) as LinearLayout
        summaryContainer.removeAllViews()

        val totalInvested = stocks.sumOf { it.investedAmount }
        val totalCurrent = stocks.sumOf { it.currentValue }
        val totalGainLoss = totalCurrent - totalInvested
        val totalGainLossPercent = if (totalInvested > 0) (totalGainLoss / totalInvested) * 100 else 0.0
        val numHoldings = stocks.size
        val numSectors = stocks.map { it.sector }.distinct().size

        summaryContainer.addView(createSummaryCard("Total Invested", "₹${df.format(totalInvested)}", Color.parseColor("#2196F3")))
        summaryContainer.addView(createSummaryCard("Current Value", "₹${df.format(totalCurrent)}", Color.parseColor("#4CAF50")))
        summaryContainer.addView(createSummaryCard("Gain/Loss",
            "₹${df.format(totalGainLoss)} (${dfPercent.format(totalGainLossPercent)}%)",
            if (totalGainLoss >= 0) Color.parseColor("#4CAF50") else Color.parseColor("#F44336")
        ))
        summaryContainer.addView(createSummaryCard("Holdings & Sectors", "$numHoldings stocks • $numSectors sectors", Color.parseColor("#9C27B0")))

        // Update Pie Chart
        val pieChart = container.getChildAt(1) as PieChart
        updatePieChart(pieChart)

        // Update Sector & Stock List
        val sectorStockList = container.getChildAt(2) as LinearLayout
        sectorStockList.removeAllViews()
        updateSectorStockList(sectorStockList)

        // Update Recommendations
        val recommendationsContainer = container.getChildAt(3) as LinearLayout
        recommendationsContainer.removeAllViews()
        updateRecommendations(recommendationsContainer)
    }

    private fun createSummaryCard(title: String, value: String, color: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 16.dp, 16.dp, 16.dp)
            setBackgroundColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 8.dp) }
            elevation = 4f

            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 14f
                setTextColor(Color.GRAY)
            })

            addView(TextView(this@MainActivity).apply {
                text = value
                textSize = 20f
                setTextColor(color)
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
        }
    }

    private fun updatePieChart(chart: PieChart) {
        if (stocks.isEmpty()) {
            chart.visibility = View.GONE
            return
        }
        chart.visibility = View.VISIBLE

        val sectorValues = stocks.groupBy { it.sector }
            .mapValues { it.value.sumOf { stock -> stock.currentValue } }

        val entries = sectorValues.map { PieEntry(it.value.toFloat(), it.key) }

        val colors = listOf(
            Color.parseColor("#2196F3"),
            Color.parseColor("#4CAF50"),
            Color.parseColor("#FFC107"),
            Color.parseColor("#F44336"),
            Color.parseColor("#9C27B0"),
            Color.parseColor("#FF5722"),
            Color.parseColor("#00BCD4"),
            Color.parseColor("#8BC34A")
        )

        val dataSet = PieDataSet(entries, "Portfolio Allocation").apply {
            setColors(colors)
            valueTextSize = 12f
            valueTextColor = Color.WHITE
        }

        chart.data = PieData(dataSet).apply {
            setValueFormatter(PercentFormatter(chart))
        }
        chart.invalidate()
    }

    private fun updateSectorStockList(container: LinearLayout) {
        if (stocks.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "No stocks added yet. Go to Stocks tab to add holdings."
                textSize = 16f
                setTextColor(Color.GRAY)
                setPadding(16.dp, 32.dp, 16.dp, 32.dp)
            })
            return
        }

        val totalPortfolioValue = stocks.sumOf { it.currentValue }
        val sectorGroups = stocks.groupBy { it.sector }

        sectorGroups.forEach { (sector, sectorStocks) ->
            val sectorValue = sectorStocks.sumOf { it.currentValue }
            val sectorPercent = if (totalPortfolioValue > 0) (sectorValue / totalPortfolioValue) * 100 else 0.0
            val targetPercent = sectorTargets[sector] ?: 0.0
            val deviation = sectorPercent - targetPercent

            // Sector Header
            container.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(16.dp, 16.dp, 16.dp, 8.dp)
                setBackgroundColor(Color.parseColor("#F5F5F5"))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 8.dp, 0, 0) }

                addView(TextView(this@MainActivity).apply {
                    text = "$sector - ${dfPercent.format(sectorPercent)}%"
                    textSize = 16f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })

                if (targetPercent > 0) {
                    addView(TextView(this@MainActivity).apply {
                        text = "Target: ${dfPercent.format(targetPercent)}%"
                        textSize = 12f
                        setTextColor(Color.GRAY)
                    })
                }
            })

            // Stocks in Sector
            sectorStocks.forEach { stock ->
                val stockPercent = if (totalPortfolioValue > 0) (stock.currentValue / totalPortfolioValue) * 100 else 0.0

                container.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(32.dp, 8.dp, 16.dp, 8.dp)
                    setBackgroundColor(Color.WHITE)

                    addView(LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL

                        addView(TextView(this@MainActivity).apply {
                            text = "${stock.companyName} (${stock.ticker})"
                            textSize = 14f
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })

                        addView(TextView(this@MainActivity).apply {
                            text = "${dfPercent.format(stockPercent)}%"
                            textSize = 14f
                            setTextColor(if (stockPercent > 30) Color.RED else Color.GRAY)
                            setTypeface(null, if (stockPercent > 30) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                        })
                    })

                    addView(TextView(this@MainActivity).apply {
                        text = "₹${df.format(stock.currentValue)} • Gain: ₹${df.format(stock.gainLoss)} (${dfPercent.format(stock.gainLossPercent)}%)"
                        textSize = 12f
                        setTextColor(if (stock.gainLoss >= 0) Color.parseColor("#4CAF50") else Color.parseColor("#F44336"))
                    })
                })
            }
        }
    }

    private fun updateRecommendations(container: LinearLayout) {
        container.addView(TextView(this).apply {
            text = "💡 Rebalancing Recommendations"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 16.dp, 0, 8.dp)
        })

        if (stocks.isEmpty()) return

        val totalPortfolioValue = stocks.sumOf { it.currentValue }
        val sectorGroups = stocks.groupBy { it.sector }
        var hasRecommendations = false

        sectorGroups.forEach { (sector, sectorStocks) ->
            val sectorValue = sectorStocks.sumOf { it.currentValue }
            val sectorPercent = if (totalPortfolioValue > 0) (sectorValue / totalPortfolioValue) * 100 else 0.0
            val targetPercent = sectorTargets[sector] ?: 0.0

            if (targetPercent > 0) {
                val deviation = sectorPercent - targetPercent
                if (abs(deviation) > 2) {
                    hasRecommendations = true
                    val bgColor = if (deviation > 0) Color.parseColor("#FFEBEE") else Color.parseColor("#FFF9C4")
                    val icon = if (deviation > 0) "⚠️" else "💡"
                    val message = if (deviation > 0)
                        "$icon $sector is ${dfPercent.format(abs(deviation))}% above target, consider reducing exposure."
                    else
                        "$icon Add more to $sector to reach target ${dfPercent.format(targetPercent)}%."

                    container.addView(TextView(this).apply {
                        text = message
                        textSize = 14f
                        setPadding(16.dp, 12.dp, 16.dp, 12.dp)
                        setBackgroundColor(bgColor)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 4.dp, 0, 4.dp) }
                    })
                }
            }
        }

        // Check for over-concentrated stocks
        stocks.forEach { stock ->
            val stockPercent = if (totalPortfolioValue > 0) (stock.currentValue / totalPortfolioValue) * 100 else 0.0
            if (stockPercent > 30) {
                hasRecommendations = true
                container.addView(TextView(this).apply {
                    text = "🚨 ${stock.companyName} represents ${dfPercent.format(stockPercent)}% of your portfolio. Consider diversifying."
                    textSize = 14f
                    setPadding(16.dp, 12.dp, 16.dp, 12.dp)
                    setBackgroundColor(Color.parseColor("#FFEBEE"))
                    setTextColor(Color.parseColor("#D32F2F"))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 4.dp, 0, 4.dp) }
                })
            }
        }

        if (!hasRecommendations) {
            container.addView(TextView(this).apply {
                text = "✅ Your portfolio is well balanced!"
                textSize = 14f
                setTextColor(Color.parseColor("#4CAF50"))
                setPadding(16.dp, 12.dp, 16.dp, 12.dp)
            })
        }
    }

    private fun refreshStocksView() {
        val recyclerView = (stocksView as FrameLayout).getChildAt(0) as RecyclerView
        recyclerView.adapter = StockAdapter(stocks) { action, stock ->
            when (action) {
                "edit" -> showEditStockDialog(stock)
                "delete" -> deleteStock(stock)
            }
        }
    }

    private fun showAddStockDialog() {
        val dialogView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp, 16.dp, 24.dp, 16.dp)
        }

        val companyNameInput = EditText(this).apply { hint = "Company Name" }
        val tickerInput = EditText(this).apply { hint = "Ticker" }
        val quantityInput = EditText(this).apply {
            hint = "Quantity"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val buyPriceInput = EditText(this).apply {
            hint = "Average Buy Price"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val currentPriceInput = EditText(this).apply {
            hint = "Current Market Price"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        val sectorSpinner = Spinner(this).apply {
            val sectors = stocks.map { it.sector }.distinct().toMutableList()
            if (!sectors.contains("Equity")) sectors.add(0, "Equity")
            if (!sectors.contains("Gold")) sectors.add("Gold")
            if (!sectors.contains("Debt")) sectors.add("Debt")
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, sectors)
        }

        dialogView.addView(companyNameInput)
        dialogView.addView(tickerInput)
        dialogView.addView(quantityInput)
        dialogView.addView(buyPriceInput)
        dialogView.addView(currentPriceInput)
        dialogView.addView(TextView(this).apply {
            text = "Sector"
            setPadding(0, 8.dp, 0, 4.dp)
        })
        dialogView.addView(sectorSpinner)

        AlertDialog.Builder(this)
            .setTitle("Add Stock")
            .setView(dialogView)
            .setPositiveButton("Add") { _, _ ->
                val company = companyNameInput.text.toString()
                val ticker = tickerInput.text.toString()
                val qty = quantityInput.text.toString().toDoubleOrNull() ?: 0.0
                val buyPrice = buyPriceInput.text.toString().toDoubleOrNull() ?: 0.0
                val currentPrice = currentPriceInput.text.toString().toDoubleOrNull() ?: 0.0
                val sector = sectorSpinner.selectedItem.toString()

                if (company.isNotEmpty() && ticker.isNotEmpty() && qty > 0) {
                    addOrAverageStock(company, ticker, qty, buyPrice, currentPrice, sector)
                    saveData()
                    refreshStocksView()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addOrAverageStock(company: String, ticker: String, qty: Double, buyPrice: Double, currentPrice: Double, sector: String) {
        val existing = stocks.find { it.ticker.equals(ticker, ignoreCase = true) }

        if (existing != null) {
            // Perform averaging
            val newTotalQty = existing.quantity + qty
            val newAvgPrice = ((existing.quantity * existing.avgBuyPrice) + (qty * buyPrice)) / newTotalQty

            existing.quantity = newTotalQty
            existing.avgBuyPrice = newAvgPrice
            existing.currentPrice = currentPrice

            Toast.makeText(this, "Stock averaged: ${existing.companyName}", Toast.LENGTH_SHORT).show()
        } else {
            stocks.add(Stock(
                companyName = company,
                ticker = ticker,
                quantity = qty,
                avgBuyPrice = buyPrice,
                currentPrice = currentPrice,
                sector = sector
            ))
        }
    }

    private fun showEditStockDialog(stock: Stock) {
        val dialogView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp, 16.dp, 24.dp, 16.dp)
        }

        val companyNameInput = EditText(this).apply {
            hint = "Company Name"
            setText(stock.companyName)
        }
        val tickerInput = EditText(this).apply {
            hint = "Ticker"
            setText(stock.ticker)
        }
        val quantityInput = EditText(this).apply {
            hint = "Quantity"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(stock.quantity.toString())
        }
        val buyPriceInput = EditText(this).apply {
            hint = "Average Buy Price"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(stock.avgBuyPrice.toString())
        }
        val currentPriceInput = EditText(this).apply {
            hint = "Current Market Price"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(stock.currentPrice.toString())
        }

        dialogView.addView(companyNameInput)
        dialogView.addView(tickerInput)
        dialogView.addView(quantityInput)
        dialogView.addView(buyPriceInput)
        dialogView.addView(currentPriceInput)

        AlertDialog.Builder(this)
            .setTitle("Edit Stock")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                stock.companyName = companyNameInput.text.toString()
                stock.ticker = tickerInput.text.toString()
                stock.quantity = quantityInput.text.toString().toDoubleOrNull() ?: stock.quantity
                stock.avgBuyPrice = buyPriceInput.text.toString().toDoubleOrNull() ?: stock.avgBuyPrice
                stock.currentPrice = currentPriceInput.text.toString().toDoubleOrNull() ?: stock.currentPrice

                saveData()
                refreshStocksView()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteStock(stock: Stock) {
        AlertDialog.Builder(this)
            .setTitle("Delete Stock")
            .setMessage("Are you sure you want to delete ${stock.companyName}?")
            .setPositiveButton("Delete") { _, _ ->
                stocks.remove(stock)
                saveData()
                refreshStocksView()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveData() {
        val prefs = getSharedPreferences("PortfolioData", MODE_PRIVATE)
        val editor = prefs.edit()

        val stocksArray = JSONArray()
        stocks.forEach { stocksArray.put(it.toJSON()) }
        editor.putString("stocks", stocksArray.toString())

        val targetsObj = JSONObject()
        sectorTargets.forEach { targetsObj.put(it.key, it.value) }
        editor.putString("targets", targetsObj.toString())

        editor.apply()
    }

    private fun loadData() {
        val prefs = getSharedPreferences("PortfolioData", MODE_PRIVATE)

        val stocksJson = prefs.getString("stocks", "[]") ?: "[]"
        val stocksArray = JSONArray(stocksJson)
        stocks.clear()
        for (i in 0 until stocksArray.length()) {
            stocks.add(Stock.fromJSON(stocksArray.getJSONObject(i)))
        }

        val targetsJson = prefs.getString("targets", "{}") ?: "{}"
        val targetsObj = JSONObject(targetsJson)
        sectorTargets.clear()
        targetsObj.keys().forEach { key ->
            sectorTargets[key] = targetsObj.getDouble(key)
        }

        // Default targets
        if (sectorTargets.isEmpty()) {
            sectorTargets["Equity"] = 60.0
            sectorTargets["Gold"] = 20.0
            sectorTargets["Debt"] = 20.0
        }
    }

    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()

    // Stock Adapter
    inner class StockAdapter(
        private val stocks: List<Stock>,
        private val onAction: (String, Stock) -> Unit
    ) : RecyclerView.Adapter<StockAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val container: LinearLayout = view.findViewById(android.R.id.content)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LinearLayout(parent.context).apply {
                id = android.R.id.content
                orientation = LinearLayout.VERTICAL
                setPadding(16.dp, 16.dp, 16.dp, 16.dp)
                setBackgroundColor(Color.WHITE)
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, 8.dp) }
                elevation = 2f
            }
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val stock = stocks[position]
            holder.container.removeAllViews()

            holder.container.addView(LinearLayout(holder.itemView.context).apply {
                orientation = LinearLayout.HORIZONTAL

                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

                    addView(TextView(this@MainActivity).apply {
                        text = "${stock.companyName} (${stock.ticker})"
                        textSize = 16f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })

                    addView(TextView(this@MainActivity).apply {
                        text = "Sector: ${stock.sector}"
                        textSize = 12f
                        setTextColor(Color.GRAY)
                    })

                    addView(TextView(this@MainActivity).apply {
                        text = "Qty: ${df.format(stock.quantity)} • Avg: ₹${df.format(stock.avgBuyPrice)} • Current: ₹${df.format(stock.currentPrice)}"
                        textSize = 12f
                        setTextColor(Color.GRAY)
                    })

                    addView(TextView(this@MainActivity).apply {
                        text = "Value: ₹${df.format(stock.currentValue)} • P&L: ₹${df.format(stock.gainLoss)} (${dfPercent.format(stock.gainLossPercent)}%)"
                        textSize = 13f
                        setTextColor(if (stock.gainLoss >= 0) Color.parseColor("#4CAF50") else Color.parseColor("#F44336"))
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })
                })

                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL

                    addView(Button(this@MainActivity).apply {
                        text = "Edit"
                        setOnClickListener { onAction("edit", stock) }
                        layoutParams = LinearLayout.LayoutParams(100.dp, ViewGroup.LayoutParams.WRAP_CONTENT)
                    })

                    addView(Button(this@MainActivity).apply {
                        text = "Delete"
                        setTextColor(Color.RED)
                        setOnClickListener { onAction("delete", stock) }
                        layoutParams = LinearLayout.LayoutParams(100.dp, ViewGroup.LayoutParams.WRAP_CONTENT)
                    })
                })
            })

            holder.itemView.setOnClickListener {
                onAction("edit", stock)
            }
        }

        override fun getItemCount() = stocks.size
    }
}
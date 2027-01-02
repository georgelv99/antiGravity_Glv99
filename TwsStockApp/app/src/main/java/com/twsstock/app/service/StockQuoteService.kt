package com.twsstock.app.service

import com.twsstock.app.data.StockQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Dual-Source Real-Time Intraday Taiwan Stock Quote Service.
 *
 * Queries BOTH Official TWSE/TPEX MIS real-time feed AND Yahoo Taiwan Stock real-time feed in parallel
 * with strict no-cache headers and freshness arbitration:
 * - Fixes classic intraday TWSE MIS issues where `z` (last trade) temporarily becomes "-" during 5-sec ticks
 *   or where GAS / GOOGLEFINANCE lags 15-20 minutes behind the live market.
 * - Compares quote timestamps and picks the freshest valid live traded price.
 * - Supports both TSE (上市) and TPEX/OTC (上櫃) stocks & ETFs automatically without needing .TW/.TWO suffixes.
 */
object StockQuoteService {

    private val TAIPEI_ZONE: ZoneId = ZoneId.of("Asia/Taipei")
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val MIS_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun isTaiwanMarketHours(now: ZonedDateTime = ZonedDateTime.now(TAIPEI_ZONE)): Boolean {
        val day = now.dayOfWeek
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return false
        val t = now.toLocalTime()
        return !t.isBefore(LocalTime.of(8, 55)) && !t.isAfter(LocalTime.of(13, 35))
    }

    suspend fun fetchRealTimeQuotes(rawCodes: List<String>): Map<String, StockQuote> = withContext(Dispatchers.IO) {
        val codes = rawCodes
            .map { it.trim().uppercase().removeSuffix(".TW").removeSuffix(".TWO") }
            .filter { it.isNotEmpty() }
            .distinct()
        if (codes.isEmpty()) return@withContext emptyMap()

        coroutineScope {
            val yahooDeferred = async { runCatching { fetchFromYahooTaiwan(codes) }.getOrDefault(emptyMap()) }
            val misDeferred = async { runCatching { fetchFromTwseMis(codes) }.getOrDefault(emptyMap()) }

            val yahooMap = yahooDeferred.await()
            val misMap = misDeferred.await()

            val merged = LinkedHashMap<String, StockQuote>()
            val missingCodes = mutableListOf<String>()

            for (code in codes) {
                val y = yahooMap[code]
                val m = misMap[code]
                val best = selectFreshestQuote(m, y)
                if (best != null) {
                    merged[code] = best
                } else {
                    missingCodes.add(code)
                }
            }

            // Fallback to Yahoo Chart v8 API for any symbol missed by both batch endpoints
            for (code in missingCodes) {
                val chartQuote = runCatching { fetchFromYahooChartFallback(code) }.getOrNull()
                if (chartQuote != null) {
                    merged[code] = chartQuote
                }
            }

            merged
        }
    }

    internal fun selectFreshestQuote(mis: StockQuote?, yahoo: StockQuote?): StockQuote? {
        if (mis == null && yahoo == null) return null
        if (mis == null) return yahoo
        if (yahoo == null) return mis

        // If TWSE MIS has no live trade (e.g. z == "-" during intraday tick matching), Yahoo live trade wins
        if (!mis.isLiveTrade && yahoo.isLiveTrade) {
            return yahoo.copy(
                name = mis.name.ifBlank { yahoo.name },
                bid = if (yahoo.bid > 0.0) yahoo.bid else mis.bid,
                ask = if (yahoo.ask > 0.0) yahoo.ask else mis.ask
            )
        }
        if (mis.isLiveTrade && !yahoo.isLiveTrade) {
            return mis.copy(name = mis.name.ifBlank { yahoo.name })
        }

        // Both have live traded prices: compare timestamps (prefer fresher tick, tie -> official TWSE MIS)
        return if (yahoo.quoteEpochMillis > mis.quoteEpochMillis + 2000L) {
            yahoo.copy(
                name = mis.name.ifBlank { yahoo.name },
                bid = if (yahoo.bid > 0.0) yahoo.bid else mis.bid,
                ask = if (yahoo.ask > 0.0) yahoo.ask else mis.ask
            )
        } else {
            mis.copy(
                name = mis.name.ifBlank { yahoo.name },
                volume = if (mis.volume > 0L) mis.volume else yahoo.volume
            )
        }
    }

    /**
     * Source 1: Yahoo Taiwan Stock live quote API (powers tw.stock.yahoo.com intraday quotes).
     */
    private fun fetchFromYahooTaiwan(codes: List<String>): Map<String, StockQuote> {
        val result = LinkedHashMap<String, StockQuote>()
        val nowMs = System.currentTimeMillis()
        // Batch up to 15 codes per request (30 symbols with .TW + .TWO)
        codes.chunked(15).forEach { chunk ->
            val symbolsParam = chunk.flatMap { listOf("$it.TW", "$it.TWO") }.joinToString(",")
            val url = "https://tw.stock.yahoo.com/_td-stock/api/resource/StockServices.stockList;" +
                "autoRefresh=$nowMs;fields=avgPrice,orderbook;symbols=$symbolsParam"

            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use
                parseYahooTaiwanJson(body).forEach { (code, quote) ->
                    // Keep the valid entry with positive price
                    val existing = result[code]
                    if (existing == null || (quote.price > 0.0 && quote.quoteEpochMillis >= existing.quoteEpochMillis)) {
                        result[code] = quote
                    }
                }
            }
        }
        return result
    }

    internal fun parseYahooTaiwanJson(jsonText: String): Map<String, StockQuote> {
        val map = LinkedHashMap<String, StockQuote>()
        val trimmed = jsonText.trim()
        if (!trimmed.startsWith("[")) return map
        val arr = JSONArray(trimmed)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val symbol = obj.optString("symbol", "").trim().uppercase()
            if (symbol.isEmpty()) continue
            val code = symbol.substringBefore('.')
            val name = obj.optString("symbolName", "").trim()

            val price = extractYahooNumber(obj, "price") ?: continue
            if (price <= 0.0) continue

            val prevClose = extractYahooNumber(obj, "regularMarketPreviousClose")
                ?: extractYahooNumber(obj, "previousClose")
                ?: price
            val change = extractYahooNumber(obj, "change") ?: (price - prevClose)
            val changePctStr = obj.optString("changePercent", "").replace("%", "").replace("+", "").trim()
            val changePct = changePctStr.toDoubleOrNull()
                ?: if (prevClose > 0.0) (change / prevClose) * 100.0 else 0.0

            // Yahoo returns volume in shares (股); convert to Taiwan lots (張 = 1000 shares)
            val rawVolumeShares = obj.optString("volume", "").replace(",", "").toLongOrNull()
                ?: obj.optLong("volume", 0L)
            val volumeLots = if (rawVolumeShares >= 1000L) rawVolumeShares / 1000L else rawVolumeShares

            val bid = extractYahooNumber(obj, "bid") ?: 0.0
            val ask = extractYahooNumber(obj, "ask") ?: 0.0

            val timeIso = obj.optString("regularMarketTime", "").trim()
            val (epochMs, hhmmss) = parseIsoToTaipei(timeIso)

            map[code] = StockQuote(
                code = code,
                name = name.ifEmpty { code },
                price = price,
                prevClose = prevClose,
                change = change,
                changePct = changePct,
                volume = volumeLots,
                bid = bid,
                ask = ask,
                quoteTime = hhmmss,
                quoteEpochMillis = epochMs,
                source = "Yahoo即時",
                isLiveTrade = true
            )
        }
        return map
    }

    private fun extractYahooNumber(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val nested = obj.optJSONObject(key)
        if (nested != null) {
            nested.optString("raw", "").replace(",", "").toDoubleOrNull()?.let { return it }
            if (nested.has("sort") && !nested.isNull("sort")) {
                val s = nested.optDouble("sort")
                if (!s.isNaN()) return s
            }
            nested.optString("fmt", "").replace(",", "").toDoubleOrNull()?.let { return it }
        }
        return obj.optString(key, "").replace(",", "").toDoubleOrNull()
    }

    /**
     * Source 2: Official TWSE / TPEX MIS Real-Time Stock Info API.
     */
    private fun fetchFromTwseMis(codes: List<String>): Map<String, StockQuote> {
        val result = LinkedHashMap<String, StockQuote>()
        val nowMs = System.currentTimeMillis()
        codes.chunked(20).forEach { chunk ->
            val exCh = chunk.flatMap { listOf("tse_${it}.tw", "otc_${it}.tw") }.joinToString("|")
            val url = "https://mis.twse.com.tw/stock/api/getStockInfo.jsp?ex_ch=$exCh&json=1&delay=0&_=$nowMs"

            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
                .header("Referer", "https://mis.twse.com.tw/stock/fibest.jsp")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use
                parseTwseMisJson(body).forEach { (code, quote) ->
                    val existing = result[code]
                    if (existing == null || (quote.isLiveTrade && !existing.isLiveTrade) || quote.price > 0.0) {
                        result[code] = quote
                    }
                }
            }
        }
        return result
    }

    internal fun parseTwseMisJson(jsonText: String): Map<String, StockQuote> {
        val map = LinkedHashMap<String, StockQuote>()
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("msgArray") ?: return map
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val code = m.optString("c", "").trim().uppercase()
            if (code.isEmpty()) continue
            val name = m.optString("n", "").trim()
            val prevClose = m.optString("y", "").toDoubleOrNull() ?: 0.0
            val lastTrade = m.optString("z", "").toDoubleOrNull()
            val simPrice = m.optString("pz", "").toDoubleOrNull()
            val bestBid = m.optString("b", "").split('_').firstOrNull()?.toDoubleOrNull() ?: 0.0
            val bestAsk = m.optString("a", "").split('_').firstOrNull()?.toDoubleOrNull() ?: 0.0

            val isLiveTrade: Boolean
            val price: Double
            when {
                lastTrade != null && lastTrade > 0.0 -> {
                    price = lastTrade
                    isLiveTrade = true
                }
                simPrice != null && simPrice > 0.0 -> {
                    price = simPrice
                    isLiveTrade = false
                }
                bestBid > 0.0 && bestAsk > 0.0 -> {
                    price = bestBid
                    isLiveTrade = false
                }
                bestBid > 0.0 -> {
                    price = bestBid
                    isLiveTrade = false
                }
                bestAsk > 0.0 -> {
                    price = bestAsk
                    isLiveTrade = false
                }
                prevClose > 0.0 -> {
                    price = prevClose
                    isLiveTrade = false
                }
                else -> continue
            }

            val change = if (prevClose > 0.0) price - prevClose else 0.0
            val changePct = if (prevClose > 0.0) (change / prevClose) * 100.0 else 0.0
            val volumeLots = m.optString("v", "").replace(",", "").toLongOrNull() ?: 0L

            val dateStr = m.optString("d", "").trim()
            val timeStr = m.optString("t", "").trim()
            val epochMs = parseMisDateTimeToEpoch(dateStr, timeStr)

            map[code] = StockQuote(
                code = code,
                name = name.ifEmpty { code },
                price = price,
                prevClose = prevClose,
                change = change,
                changePct = changePct,
                volume = volumeLots,
                bid = bestBid,
                ask = bestAsk,
                quoteTime = timeStr,
                quoteEpochMillis = epochMs,
                source = if (isLiveTrade) "證交所即時" else "證交所試撮",
                isLiveTrade = isLiveTrade
            )
        }
        return map
    }

    /**
     * Fallback Source 3: Yahoo Finance Chart v8 API (tries .TW then .TWO).
     */
    private fun fetchFromYahooChartFallback(code: String): StockQuote? {
        val nowMs = System.currentTimeMillis()
        for (suffix in listOf("TW", "TWO")) {
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/$code.$suffix?interval=1m&range=1d&_=$nowMs"
            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val quote = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val resArr = root.optJSONObject("chart")?.optJSONArray("result") ?: return@use null
                    if (resArr.length() == 0) return@use null
                    val meta = resArr.getJSONObject(0).optJSONObject("meta") ?: return@use null
                    val price = meta.optDouble("regularMarketPrice").takeIf { !it.isNaN() && it > 0.0 } ?: return@use null
                    val prevClose = meta.optDouble("chartPreviousClose").takeIf { !it.isNaN() && it > 0.0 } ?: price
                    val change = price - prevClose
                    val changePct = if (prevClose > 0.0) (change / prevClose) * 100.0 else 0.0
                    val volShares = meta.optLong("regularMarketVolume", 0L)
                    val volLots = if (volShares >= 1000L) volShares / 1000L else volShares
                    val epochSec = meta.optLong("regularMarketTime", 0L)
                    val epochMs = epochSec * 1000L
                    val hhmmss = if (epochSec > 0L) {
                        Instant.ofEpochSecond(epochSec).atZone(TAIPEI_ZONE).format(TIME_FMT)
                    } else ""
                    val name = meta.optString("shortName", code).ifBlank { code }

                    StockQuote(
                        code = code,
                        name = name,
                        price = price,
                        prevClose = prevClose,
                        change = change,
                        changePct = changePct,
                        volume = volLots,
                        quoteTime = hhmmss,
                        quoteEpochMillis = epochMs,
                        source = "Yahoo備援",
                        isLiveTrade = true
                    )
                }
            }.getOrNull()
            if (quote != null) return quote
        }
        return null
    }

    private fun parseIsoToTaipei(iso: String): Pair<Long, String> {
        if (iso.isBlank()) return Pair(0L, "")
        return runCatching {
            val instant = Instant.parse(iso)
            val zdt = instant.atZone(TAIPEI_ZONE)
            Pair(instant.toEpochMilli(), zdt.format(TIME_FMT))
        }.getOrDefault(Pair(0L, ""))
    }

    private fun parseMisDateTimeToEpoch(dateStr: String, timeStr: String): Long {
        if (dateStr.length != 8 || timeStr.isBlank()) return 0L
        return runCatching {
            val d = LocalDate.parse(dateStr, MIS_DATE_FMT)
            val t = LocalTime.parse(timeStr, TIME_FMT)
            LocalDateTime.of(d, t).atZone(TAIPEI_ZONE).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }
}

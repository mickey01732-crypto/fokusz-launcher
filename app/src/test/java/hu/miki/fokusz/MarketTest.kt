package hu.miki.fokusz

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class MarketTest {
    private fun prev(s: String) = JSONObject(s).let { Market.previousClose(it, it.getJSONObject("meta")) }

    @Test fun tobb_napos_adatbol_az_elozo_nap() = assertEquals(104.0, prev("""{"meta":{"gmtoffset":3600,"regularMarketTime":1797847200,"chartPreviousClose":90},
        "timestamp":[1797465600,1797552000,1797811200],"indicators":{"quote":[{"close":[102,104,105]}]}}"""), 0.0)

    @Test fun bux_egyetlen_nappal() = assertEquals(144757.94, prev("""{"meta":{"gmtoffset":3600,"regularMarketTime":1797956400,"chartPreviousClose":144757.94},
        "timestamp":[1797956400],"indicators":{"quote":[{"close":[144580.8]}]}}"""), 0.0)
}

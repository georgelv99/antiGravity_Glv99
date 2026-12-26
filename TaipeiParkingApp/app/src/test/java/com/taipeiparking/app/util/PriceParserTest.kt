package com.taipeiparking.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PriceParserTest {

    @Test
    fun excludesMotorcycleAndBusPrices() {
        val tpe1 = PriceParser.parse("計時：小型車150元/時，機車30元/時，停車全程以半小時計。月租：小型車全日20,000元/月，機車全日3,000元/月。")
        assertEquals("汽車：150元/時", tpe1.headline)
        assertNotNull(tpe1.detail)

        val tpe2 = PriceParser.parse("汽車30元/時、機車20元/時")
        assertEquals("汽車：30元/時", tpe2.headline)
        assertNotNull(tpe2.detail)

        val tpe3 = PriceParser.parse("計時：小型車(含大型重型機車)100元/時，大客車300元/時，停車未滿1小時以1小時計算。")
        assertEquals("汽車：100元/時", tpe3.headline)

        val tpe4 = PriceParser.parse("小型車、大型重型機車：計時40元/時(週一至週四)，50元/時(週五至週日)，全程以半小時計；小型車全日4,800元/月。機車10元/時，月租300元/月。")
        assertEquals("汽車：40~50元/時", tpe4.headline)

        val ntpc1 = PriceParser.parse("機車計時10元;小型車計時30元;")
        assertEquals("汽車：30元/時", ntpc1.headline)
        assertNotNull(ntpc1.detail)

        val ntpc2 = PriceParser.parse("小型車免費;大型車免費;")
        assertEquals("汽車：免費", ntpc2.headline)

        val ntpcLive = PriceParser.parse("臨停費率:30/時.(平假日12小時最高150元)月租費率:全日\$3300")
        assertEquals("汽車：30元/時", ntpcLive.headline)
    }
}

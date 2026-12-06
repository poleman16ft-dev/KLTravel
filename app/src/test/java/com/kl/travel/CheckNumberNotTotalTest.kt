package com.kl.travel

import com.kl.travel.data.ReceiptParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 5.13.1 (King Louie, scanning a Luchini Italian check at MGM Grand: "The app grab the check number and not the total cost"). */
class CheckNumberNotTotalTest {
    // How phone OCR reads this check: the labels as one column, then the values as another.
    private val columns = """
        Thank You For Choosing
        11/26/26
        20:38
        Luchini Italian
        MGM GRAND
        (702)891-1111
        CHECK:
        TABLE:
        CASHIER:
        NAME:
        ROOM NUMBER:11503
        AMOUNT:
        TOTAL:
        3861329
        15
        ARTURO V.
        MGM Room
        Oliver, Luis
        214.58
        214.58
        GRATUITY
        TOTAL
        ROOM NUMBER
        HOTEL
        SIGNATURE
        ${'$'} 40.00
        ${'$'} 254.58
        11503
        MGM Grand
        *****GRATUITY/TIP Not Included*****
        This tip/gratuity guide is provided for
        your convenience.
        18%-35.64
        20%-39.60
        22%-43.56
    """.trimIndent()

    @Test fun columnOcrTakesTheMoneyNotTheCheckNumber() {
        val r = ReceiptParser.parse(columns)
        assertNotEquals(3861329.0, r.total!!, 0.0)
        assertEquals("the total with the tip (largest bill amount)", 254.58, r.total!!, 0.0)
        assertEquals("Luchini Italian", r.merchant)
        assertEquals(LocalDate.of(2026, 11, 26), r.date)
        assertEquals("USD", r.currency)
        assertEquals("a restaurant check at a hotel is Food", "Food", r.category)
    }

    @Test fun columnOcrWithoutTheHandwritingStillGetsThePrintedTotal() {
        val r = ReceiptParser.parse(columns.lines().filterNot { "254.58" in it || "40.00" in it }.joinToString("\n"))
        assertEquals(214.58, r.total!!, 0.0)
    }

    @Test fun lineByLineOcrTakesTheHandwrittenTotal() {
        val r = ReceiptParser.parse("""
            11/26/26 20:38
            Luchini Italian
            MGM GRAND
            CHECK: 3861329
            TABLE: 15
            ROOM NUMBER:11503
            AMOUNT: 214.58
            TOTAL: 214.58
            GRATUITY ${'$'} 40.00
            TOTAL ${'$'} 254.58
            ROOM NUMBER 11503
            HOTEL MGM Grand
        """.trimIndent())
        assertEquals(254.58, r.total!!, 0.0)
        assertEquals("Food", r.category)
    }

    @Test fun yenReceiptsWithoutCentsStillWork() {
        val r = ReceiptParser.parse("Ichiran Shibuya\n2027/02/24\nOrder 1182\nRamen ¥1,180\nTotal\n¥2,360")
        assertEquals(2360.0, r.total!!, 0.0)
        assertEquals("JPY", r.currency)
    }

    @Test fun hotelFolioStaysLodging() {
        assertEquals("Lodging", ReceiptParser.parse("MGM Grand Hotel\nRoom charge\nRoom 11503\nTotal 412.80").category)
    }

    // 5.13.2 (King Louie: what does the app get from a Luchini Speakeasy check -- $50.94 + $15.00 tip = $65.94).
    private val speakeasy = """
        11/26/26
        21:29
        Luchini- Speakeasy
        MGM GRAND
        (702)891-1111
        CHECK:
        TABLE:
        CASHIER:
        NAME:
        NUMBER:
        EXPIRE:
        AUTH:
        AMOUNT:
        TOTAL:
        3853948
        306
        Steve
        Visa EMV
        CARDHOLDER/VISA
        XXXXXXXXXXXX2403
        XX/XX
        08350I
        50.94
        50.94
        GRATUITY:
        TOTAL:
        15.00
        65.94
        I agree to pay above total
        amount according to my card
        issuer agreement.
    """.trimIndent()

    @Test fun theTipIsNeverTheTotal() {
        assertEquals(65.94, ReceiptParser.parse(speakeasy).total!!, 0.0)
        val noHandwrittenTotal = speakeasy.lines().filterNot { it.trim() == "65.94" }.joinToString("\n")
        assertEquals("tip read but not the handwritten total: still not the tip", 50.94, ReceiptParser.parse(noHandwrittenTotal).total!!, 0.0)
        assertEquals(50.94, ReceiptParser.parse(speakeasy.lines().filterNot { it.trim() == "65.94" || it.trim() == "15.00" }.joinToString("\n")).total!!, 0.0)
    }

    @Test fun lineByLineTipIsAddedToTheBill() {
        val r = ReceiptParser.parse("Luchini- Speakeasy\n11/26/26\nCHECK: 3853948\nTABLE: 306\nAMOUNT: 50.94\nTOTAL: 50.94\nGRATUITY: 15.00\nTOTAL:\nSIGNATURE")
        assertEquals(65.94, r.total!!, 0.001)
        assertEquals(65.94, ReceiptParser.parse("Luchini- Speakeasy\nAMOUNT: 50.94\nTOTAL: 50.94\nGRATUITY: 15.00\nTOTAL: 65.94").total!!, 0.0)
    }

    @Test fun cashAndChangeAreNotATip() {
        // 99 + 45 = 144 and 144 + 56 = 200 add up too, but there's no tip line, so the total stays 144.
        assertEquals(144.0, ReceiptParser.parse("JOLLIBEE\n1 Chickenjoy 99.00\n1 Pie 45.00\nTOTAL ₱ 144.00\nCASH 200.00\nCHANGE 56.00").total!!, 0.0)
    }
}

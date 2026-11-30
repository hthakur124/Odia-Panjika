package com.example

import com.example.data.CalendarDate
import com.example.data.CsvCalendarParser
import com.example.data.OdiaFormatting
import com.example.data.SolarCalculator
import com.example.ui.theme.OdiaTextSizeOption
import com.example.ui.theme.OdiaThemePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OdiaCalendarUnitTest {

    @Test
    fun bundled2027SheetParsesAll365DaysWithHolidayAndFestivalFlags() {
        val csvFile = File("src/main/assets/odia_calendar_2027.csv")
        assertTrue("Bundled CSV must exist at ${csvFile.absolutePath}", csvFile.exists())

        val entries = CsvCalendarParser.parse(csvFile.readText(Charsets.UTF_8))
        assertEquals(365, entries.size)

        // Makar Sankranti (14-Jan-2027): Full Maroon Holiday with White text
        val makar = entries.first { it.date == CalendarDate(2027, 1, 14) }
        assertTrue(makar.isFullMaroonHoliday)
        assertFalse(makar.isFullSaffronFestival)
        assertEquals("ଷଷ୍ଠୀ", makar.tithi)
        assertEquals("ଉତ୍ତରଭାଦ୍ରପଦ", makar.nakshatra)
        assertEquals("ମୀନ", makar.rashi)
        assertTrue(makar.festival.contains("ମକର ସଂକ୍ରାନ୍ତି"))
        assertFalse(makar.hasShubhaDin)

        // Bakula Amavasya (07-Jan-2027): Full Saffron Festival
        val bakula = entries.first { it.date == CalendarDate(2027, 1, 7) }
        assertFalse(bakula.isFullMaroonHoliday)
        assertTrue(bakula.isFullSaffronFestival)
        assertEquals("ବକୁଳ ଅମାବାସ୍ୟା", bakula.festival)

        // Quoted CSV value with embedded comma: Akshaya Tritiya (09-May-2027)
        val akshaya = entries.first { it.date == CalendarDate(2027, 5, 9) }
        assertTrue(akshaya.isSunday)
        assertTrue(akshaya.isFullSaffronFestival)
        assertEquals("ଅକ୍ଷୟ ତୃତୀୟା, ଚନ୍ଦନ ଯାତ୍ରା ଆରମ୍ଭ ଓ ପରଶୁରାମ ଜୟନ୍ତୀ", akshaya.festival)
    }

    @Test
    fun odiaFormattingAndSolarCalculationsWorkProperly() {
        assertEquals("୨୦୨୭", OdiaFormatting.toOdiaDigits(2027))
        assertEquals("ଶକାବ୍ଦ ୧୯୪୮ • ସମ୍ବତ ୨୦୮୩", OdiaFormatting.sakabdaSamvatLine(2027, 1))
        assertEquals("୦୭:୦୦ AM", OdiaFormatting.formatTime12HourOdia(7, 0))
        assertEquals("୦୬:୩୦ PM", OdiaFormatting.formatTime12HourOdia(18, 30))

        val winterSolar = SolarCalculator.calculateForDate(CalendarDate(2027, 1, 14))
        assertTrue(winterSolar.sunriseEn.endsWith("AM"))
        assertTrue(winterSolar.sunsetEn.endsWith("PM"))
        assertTrue(winterSolar.sunriseOdia.startsWith("୦୬:"))
    }

    @Test
    fun appearanceSettingsOptionsResolveSafely() {
        assertEquals(OdiaTextSizeOption.NORMAL, OdiaTextSizeOption.fromKey(null))
        assertEquals(OdiaTextSizeOption.LARGE, OdiaTextSizeOption.fromKey("LARGE"))
        assertEquals(OdiaTextSizeOption.EXTRA_LARGE, OdiaTextSizeOption.fromKey("extra_large"))
        assertEquals(OdiaThemePalette.VERMILION_HERITAGE, OdiaThemePalette.fromKey("unknown"))
        assertEquals(OdiaThemePalette.TEMPLE_TEAL, OdiaThemePalette.fromKey("TEMPLE_TEAL"))
        assertTrue(OdiaTextSizeOption.EXTRA_LARGE.fontScaleMultiplier > OdiaTextSizeOption.LARGE.fontScaleMultiplier)
    }

    @Test
    fun googleSheetUrlNormalizationSupportsAllShareFormats() {
        val standardEdit = "https://docs.google.com/spreadsheets/d/1AbCdEf12345/edit?usp=sharing#gid=98765"
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1AbCdEf12345/export?format=csv&gid=98765",
            com.example.data.GoogleSheetSyncService.normalizeToCsvUrl(standardEdit)
        )

        val publishedHtml = "https://docs.google.com/spreadsheets/d/e/2PACX-1vTestPubId/pubhtml?gid=111&single=true"
        assertEquals(
            "https://docs.google.com/spreadsheets/d/e/2PACX-1vTestPubId/pub?output=csv&gid=111&single=true",
            com.example.data.GoogleSheetSyncService.normalizeToCsvUrl(publishedHtml)
        )

        val directCsv = "https://docs.google.com/spreadsheets/d/1AbCdEf12345/export?format=csv"
        assertEquals(
            "https://docs.google.com/spreadsheets/d/1AbCdEf12345/export?format=csv",
            com.example.data.GoogleSheetSyncService.normalizeToCsvUrl(directCsv)
        )

        assertEquals(null, com.example.data.GoogleSheetSyncService.normalizeToCsvUrl("   "))
        assertEquals(null, com.example.data.GoogleSheetSyncService.normalizeToCsvUrl("file:///etc/passwd"))
    }

    @Test
    fun csvParserDeduplicatesEditedRowsAndSupportsSpaceDates() {
        val sampleCsv = """
            Date,Weekday,ବାର,Chuti (Holiday),Red in print,Tithi (ତିଥି),Nakshatra (ନକ୍ଷତ୍ର),Rashi (ରାଶି),Parba / Festival (ପର୍ବ),Shubha Din (ଶୁଭ ଦିନ)
            14 Jan 2027,Thursday,ଗୁରୁ,Yes,Y,ଷଷ୍ଠୀ,ଉତ୍ତରଭାଦ୍ରପଦ,ମୀନ,ମକର ସଂକ୍ରାନ୍ତି,
            14-Jan-2027,Thursday,ଗୁରୁ,Yes,Y,ଷଷ୍ଠୀ,ଉତ୍ତରଭାଦ୍ରପଦ,ମୀନ,ଉତ୍ତରାୟଣ ମକର ସଂକ୍ରାନ୍ତି,ବିବାହ ଶୁଭ
        """.trimIndent()
        val parsed = CsvCalendarParser.parse(sampleCsv)
        assertEquals(1, parsed.size)
        assertEquals("ଉତ୍ତରାୟଣ ମକର ସଂକ୍ରାନ୍ତି", parsed.first().festival)
        assertEquals("ବିବାହ ଶୁଭ", parsed.first().shubhaDin)
    }

    @Test
    fun optionalSheetMarkerColumnsAreParsedProperly() {
        val sampleCsv = """
            Date,Weekday,ବାର,Chuti (Holiday),Red in print,Tithi (ତିଥି),Nakshatra (ନକ୍ଷତ୍ର),Rashi (ରାଶି),Parba / Festival (ପର୍ବ),Shubha Din (ଶୁଭ ଦିନ),Green,Amabasya,Purnima,Ekadashi
            05-Nov-2026,Thursday,ଗୁରୁ,No,,ଏକାଦଶୀ,ଉତ୍ତରଫାଲ୍ଗୁନୀ,ସିଂହ,ରମା ଏକାଦଶୀ,,No,No,No,Y
            09-Nov-2026,Monday,ସୋମ,No,,ଅମାବାସ୍ୟା,ସ୍ୱାତୀ,ତୁଳା,କାର୍ତ୍ତିକ ଅମାବାସ୍ୟା,,No,Y,No,No
            16-Nov-2026,Monday,ସୋମ,No,,ସପ୍ତମୀ,ଶ୍ରବଣା,ମକର,ବିଛା ସଂକ୍ରାନ୍ତି,,Y,No,No,No
            24-Nov-2026,Tuesday,ମଙ୍ଗଳ,No,,ପୂର୍ଣ୍ଣିମା,କୃତ୍ତିକା,ମେଷ,ରାସ ପୂର୍ଣ୍ଣିମା,,No,No,Y,No
        """.trimIndent()
        val entries = CsvCalendarParser.parse(sampleCsv).associateBy { it.date.isoKey }

        assertTrue(entries["2026-11-05"]!!.isEkadashi)
        assertTrue(entries["2026-11-09"]!!.isAmavasya)
        assertTrue(entries["2026-11-16"]!!.isSankranti)
        assertTrue(entries["2026-11-16"]!!.isGreenMark)
        assertTrue(entries["2026-11-24"]!!.isPurnima)
    }
}


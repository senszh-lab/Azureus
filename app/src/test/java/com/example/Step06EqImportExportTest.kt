package com.example

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.eq.EqParsingUtils
import com.example.data.eq.EqPresetRepository
import com.example.data.eq.UniversalEqExporter
import com.example.data.eq.UniversalEqImporter
import com.example.data.local.AzureusDatabase
import com.example.domain.eq.FrequencyMapper
import com.example.domain.model.BuiltInEqPresets
import com.example.domain.model.EqCompatibilityStatus
import com.example.domain.model.EqExportFormat
import com.example.domain.model.EqFilterType
import com.example.domain.model.EqImportResult
import com.example.domain.model.EqMode
import com.example.domain.model.EqPreset
import com.example.domain.model.EqPresetCategory
import com.example.domain.model.EqSourceFormat
import com.example.domain.model.EqualizerState
import com.example.domain.model.ParametricFilter
import com.example.playback.AzureusEqualizerProcessor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step06EqImportExportTest {

    private lateinit var database: AzureusDatabase
    private lateinit var repository: EqPresetRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = EqPresetRepository(database.eqPresetDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    // --- 1. Equalizer APO GraphicEQ TXT (5, 10, 15, 31, 64 bands) ---

    @Test
    fun parseEqualizerApoGraphicEq10Band() {
        val fixture = """
            # Azureus 10-band studio curve
            Preamp: -3.5 dB
            GraphicEQ: 31.25 4.0; 62.5 3.0; 125 1.5; 250 0.0; 500 -0.5; 1000 0.0; 2000 1.5; 4000 2.5; 8000 2.0; 16000 1.0
        """.trimIndent()

        val result = UniversalEqImporter.importText(fixture, "studio_apo.txt")
        assertTrue(result is EqImportResult.Success)
        val preview = (result as EqImportResult.Success).preview

        assertEquals(EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ, preview.sourceFormat)
        assertEquals("Equalizer APO", preview.sourceApp)
        assertEquals(EqMode.GRAPHIC, preview.detectedMode)
        assertEquals(10, preview.detectedBandCount)
        assertEquals(-3.5f, preview.preampDb, 0.05f)
        assertEquals(4.0f, preview.preset.normalizedBands10[0], 0.05f)
        assertEquals(2.5f, preview.preset.normalizedBands10[7], 0.05f)
        assertTrue(preview.responseCurve.isNotEmpty())
        assertEquals(EqCompatibilityStatus.FULL, preview.compatibilityStatus)
    }

    @Test
    fun parseEqualizerApoMultiBandCountsAndInterpolates() {
        val fiveBand = "GraphicEQ: 60 5.0; 230 1.0; 910 -1.0; 3600 2.0; 14000 3.0"
        val fifteenBand = "GraphicEQ: " + listOf(
            25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000
        ).mapIndexed { i, f -> "$f ${if (i < 3) 4.0 else 0.0}" }.joinToString("; ")
        val thirtyOneBand = "GraphicEQ: " + (0 until 31).joinToString("; ") { i ->
            val hz = 20.0 * (20000.0 / 20.0).pow(i / 30.0)
            "%.1f %.2f".format(java.util.Locale.US, hz, if (hz < 100) 3.0 else -1.0)
        }
        val sixtyFourBand = "GraphicEQ: " + (0 until 64).joinToString("; ") { i ->
            val hz = 20.0 * (20000.0 / 20.0).pow(i / 63.0)
            "%.1f %.2f".format(java.util.Locale.US, hz, if (i % 2 == 0) 2.0 else 1.0)
        }

        listOf(5 to fiveBand, 15 to fifteenBand, 31 to thirtyOneBand, 64 to sixtyFourBand).forEach { (count, txt) ->
            val res = UniversalEqImporter.importText(txt, "eq_${count}.txt")
            assertTrue("Expected success for $count-band APO", res is EqImportResult.Success)
            val preview = (res as EqImportResult.Success).preview
            assertEquals(count, preview.detectedBandCount)
            assertEquals(10, preview.preset.normalizedBands10.size)
            assertEquals(EqCompatibilityStatus.MAPPED_TO_GRAPHIC, preview.compatibilityStatus)
            assertTrue(preview.warnings.isNotEmpty())
        }
    }

    // --- 2. Peace Equalizer APO Configuration (Parametric preserved) ---

    @Test
    fun parsePeaceConfigPreservesParametricFilters() {
        val fixture = """
            [General]
            Name=HD 650 Warm Vocal
            PreAmp=-4.2
            [Speakers]
            Speaker=All
            [Filters]
            Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.71
            Filter 2: ON PK Fc 1000 Hz Gain -1.5 dB Q 1.40
            Filter 3: OFF PK Fc 2500 Hz Gain 2.0 dB Q 2.00
            Filter 4: ON HSC Fc 8000 Hz Gain 3.0 dB Q 0.70
            Filter 5: ON HP Fc 25 Hz
            Filter 6: ON LP Fc 19000 Hz
        """.trimIndent()

        val result = UniversalEqImporter.importText(fixture, "hd650.peace")
        assertTrue(result is EqImportResult.Success)
        val preview = (result as EqImportResult.Success).preview

        assertEquals(EqSourceFormat.PEACE_APO, preview.sourceFormat)
        assertEquals("Peace EQ", preview.sourceApp)
        assertEquals("HD 650 Warm Vocal", preview.preset.name)
        assertEquals(EqMode.PARAMETRIC, preview.detectedMode)
        assertEquals(-4.2f, preview.preampDb, 0.05f)
        assertEquals(6, preview.originalFilters.size)
        assertTrue(preview.canConvertParametricToGraphic)
        assertTrue(preview.detectedFilterTypes.contains(EqFilterType.LOW_SHELF))
        assertTrue(preview.detectedFilterTypes.contains(EqFilterType.PEAKING))
        assertTrue(preview.detectedFilterTypes.contains(EqFilterType.HIGH_SHELF))
        assertTrue(preview.detectedFilterTypes.contains(EqFilterType.HIGH_PASS))
        assertTrue(preview.detectedFilterTypes.contains(EqFilterType.LOW_PASS))
        assertFalse(preview.originalFilters[2].enabled)

        // Ensure explicit conversion works when requested by user
        val converted = FrequencyMapper.convertParametricToGraphic10(preview.originalFilters)
        assertEquals(10, converted.size)
        assertTrue("Bass shelf should boost 31–62 Hz bands", converted[0] > 0.5f && converted[1] > 0.5f)
    }

    // --- 3. Poweramp EQ JSON (Parametric & Graphic) ---

    @Test
    fun parsePowerampParametricJsonPreservesFilters() {
        val fixture = """
            [
              {
                "name": "IEM Harman Target",
                "preamp": -5.1,
                "parametric": true,
                "bands": [
                  { "type": 4, "channels": 0, "frequency": 95, "q": 0.70, "gain": 5.5, "color": -16711936 },
                  { "type": 3, "channels": 0, "frequency": 3100, "q": 1.85, "gain": -2.4, "color": -16711936 },
                  { "type": 5, "channels": 0, "frequency": 11000, "q": 0.71, "gain": 2.1, "color": -16711936 }
                ]
              }
            ]
        """.trimIndent()

        val result = UniversalEqImporter.importText(fixture, "harman_poweramp.json")
        assertTrue(result is EqImportResult.Success)
        val preview = (result as EqImportResult.Success).preview

        assertEquals(EqSourceFormat.POWERAMP_EQ, preview.sourceFormat)
        assertEquals("Poweramp EQ", preview.sourceApp)
        assertEquals("IEM Harman Target", preview.preset.name)
        assertEquals(EqMode.PARAMETRIC, preview.detectedMode)
        assertEquals(-5.1f, preview.preampDb, 0.05f)
        assertEquals(3, preview.originalFilters.size)
        assertEquals(EqFilterType.LOW_SHELF, preview.originalFilters[0].type)
        assertEquals(EqFilterType.PEAKING, preview.originalFilters[1].type)
        assertEquals(EqFilterType.HIGH_SHELF, preview.originalFilters[2].type)
    }

    @Test
    fun parsePowerampGraphicJsonMapsBands() {
        val fixture = """
            {
              "name": "Poweramp Club",
              "preamp": -2.0,
              "parametric": false,
              "bands": [
                { "frequency": 31.25, "gain": 4.0 },
                { "frequency": 62.5, "gain": 3.5 },
                { "frequency": 125, "gain": 1.0 },
                { "frequency": 250, "gain": -1.0 },
                { "frequency": 500, "gain": -1.5 },
                { "frequency": 1000, "gain": 0.0 },
                { "frequency": 2000, "gain": 1.5 },
                { "frequency": 4000, "gain": 2.5 },
                { "frequency": 8000, "gain": 3.0 },
                { "frequency": 16000, "gain": 2.0 }
              ]
            }
        """.trimIndent()

        val result = UniversalEqImporter.importText(fixture, "club.json")
        assertTrue(result is EqImportResult.Success)
        val preview = (result as EqImportResult.Success).preview

        assertEquals(EqSourceFormat.POWERAMP_EQ, preview.sourceFormat)
        assertEquals(EqMode.GRAPHIC, preview.detectedMode)
        assertEquals(4.0f, preview.preset.normalizedBands10[0], 0.1f)
        assertEquals(-2.0f, preview.preampDb, 0.05f)
    }

    // --- 4. Wavelet AutoEq GraphicEQ TXT ---

    @Test
    fun parseWavelet127BandAutoEqFile() {
        val bands = (0 until 127).map { i ->
            val hz = 20.0 * (20000.0 / 20.0).pow(i / 126.0)
            val gain = 3.0 * sin(i / 12.0)
            "%.1f %.2f".format(java.util.Locale.US, hz, gain)
        }
        val fixture = """
            # AutoEq / Wavelet GraphicEQ for Sony WH-1000XM5
            GraphicEQ: ${bands.joinToString("; ")}
        """.trimIndent()

        val result = UniversalEqImporter.importText(fixture, "Sony_WH-1000XM5_GraphicEQ.txt")
        assertTrue(result is EqImportResult.Success)
        val preview = (result as EqImportResult.Success).preview

        assertEquals(EqSourceFormat.WAVELET_EQ, preview.sourceFormat)
        assertEquals("Wavelet", preview.sourceApp)
        assertEquals(127, preview.detectedBandCount)
        assertEquals(10, preview.preset.normalizedBands10.size)
        assertEquals(EqCompatibilityStatus.MAPPED_TO_GRAPHIC, preview.compatibilityStatus)
        assertTrue(preview.warnings.any { it.contains("127") })
    }

    // --- 5. Azureus JSON Round-Trip (Graphic & Parametric) ---

    @Test
    fun azureusJsonRoundTripPreservesGraphicAndParametricPresets() {
        val graphicPreset = BuiltInEqPresets.all.first { it.id == "builtin_bass_boost" }
        val graphicJson = UniversalEqExporter.export(graphicPreset, EqExportFormat.AZUREUS_JSON)
        val graphicImport = UniversalEqImporter.importText(graphicJson, "bass.json")
        assertTrue(graphicImport is EqImportResult.Success)
        val gOut = (graphicImport as EqImportResult.Success).preview.preset
        assertEquals(EqSourceFormat.AZUREUS_JSON, graphicImport.preview.sourceFormat)
        assertEquals(graphicPreset.name, gOut.name)
        assertEquals(graphicPreset.preampDb, gOut.preampDb, 0.02f)
        graphicPreset.normalizedBands10.forEachIndexed { idx, expected ->
            assertEquals(expected, gOut.normalizedBands10[idx], 0.02f)
        }

        val parametricPreset = BuiltInEqPresets.all.first { it.id == "builtin_studio_ref" }
        val paramJson = UniversalEqExporter.export(parametricPreset, EqExportFormat.AZUREUS_JSON)
        val paramImport = UniversalEqImporter.importText(paramJson, "studio.json")
        assertTrue(paramImport is EqImportResult.Success)
        val pOut = (paramImport as EqImportResult.Success).preview.preset
        assertEquals(EqMode.PARAMETRIC, pOut.mode)
        assertEquals(parametricPreset.parametricFilters.size, pOut.parametricFilters.size)
        assertEquals(parametricPreset.parametricFilters[0].frequencyHz, pOut.parametricFilters[0].frequencyHz, 0.1f)
        assertEquals(parametricPreset.parametricFilters[0].qFactor, pOut.parametricFilters[0].qFactor, 0.01f)
        assertEquals(parametricPreset.parametricFilters[0].type, pOut.parametricFilters[0].type)
    }

    // --- 6. Generic EQ CSV (comma, semicolon, tab; graphic & parametric) ---

    @Test
    fun parseGenericCsvSupportsMultipleDelimitersAndParametricColumns() {
        val commaGraphic = """
            # Name: Acoustic CSV
            # Preamp: -1.5 dB
            Frequency,Gain
            31.25,2.0
            62.5,1.5
            125,0.0
            1000,-1.0
            4000,2.5
            16000,1.5
        """.trimIndent()
        val rComma = UniversalEqImporter.importText(commaGraphic, "acoustic.csv")
        assertTrue(rComma is EqImportResult.Success)
        assertEquals("Acoustic CSV", (rComma as EqImportResult.Success).preview.preset.name)
        assertEquals(-1.5f, rComma.preview.preampDb, 0.05f)

        val semiParametric = """
            Frequency;Gain;Q;Type
            80;4.0;0.71;LS
            1200;-2.0;1.50;PK
            9000;3.0;0.70;HS
        """.trimIndent()
        val rSemi = UniversalEqImporter.importText(semiParametric, "semi.csv")
        assertTrue(rSemi is EqImportResult.Success)
        val semiPreview = (rSemi as EqImportResult.Success).preview
        assertEquals(EqMode.PARAMETRIC, semiPreview.detectedMode)
        assertEquals(3, semiPreview.originalFilters.size)

        val tabGraphic = "Frequency\tGain\n60\t3.0\n250\t-1.0\n1000\t0.5\n8000\t2.0"
        val rTab = UniversalEqImporter.importText(tabGraphic, "tab.tsv")
        assertTrue(rTab is EqImportResult.Success)
        assertEquals(4, (rTab as EqImportResult.Success).preview.detectedBandCount)
    }

    // --- 7. Generic GraphicEQ TXT & Export Consistency ---

    @Test
    fun parseGenericGraphicTxtAndRoundTripExports() {
        val txt = """
            Preamp: -2.0 dB
            32Hz +3.0dB
            64Hz: +2.0
            250Hz -1.5dB
            1kHz: +0.5 dB
            4kHz +2.5dB
            16kHz +1.0dB
        """.trimIndent()
        val parsed = UniversalEqImporter.importText(txt, "custom_curve.txt")
        assertTrue(parsed is EqImportResult.Success)
        val preset = (parsed as EqImportResult.Success).preview.preset
        assertEquals(EqSourceFormat.GENERIC_GRAPHIC_TXT, parsed.preview.sourceFormat)
        assertEquals(-2.0f, preset.preampDb, 0.05f)

        // Export to Generic CSV and re-import
        val csvExport = UniversalEqExporter.export(preset, EqExportFormat.GENERIC_CSV)
        val csvReimport = UniversalEqImporter.importText(csvExport, "roundtrip.csv")
        assertTrue(csvReimport is EqImportResult.Success)
        assertEquals(EqSourceFormat.GENERIC_CSV, (csvReimport as EqImportResult.Success).preview.sourceFormat)
        assertEquals(preset.preampDb, csvReimport.preview.preampDb, 0.05f)

        // Export to Equalizer APO GraphicEQ TXT and re-import
        val apoExport = UniversalEqExporter.export(preset, EqExportFormat.EQUALIZER_APO_GRAPHIC_EQ)
        val apoReimport = UniversalEqImporter.importText(apoExport, "roundtrip_apo.txt")
        assertTrue(apoReimport is EqImportResult.Success)
        assertEquals(EqSourceFormat.EQUALIZER_APO_GRAPHIC_EQ, (apoReimport as EqImportResult.Success).preview.sourceFormat)
        assertEquals(preset.preampDb, apoReimport.preview.preampDb, 0.05f)
    }

    // --- 8. Frequency Interpolation Sanity ---

    @Test
    fun logarithmicFrequencyInterpolationProducesAccurateMidpoints() {
        val mapped = FrequencyMapper.mapToAzureus10Band(
            listOf(
                com.example.domain.model.EqBandPoint(1000f, 0f),
                com.example.domain.model.EqBandPoint(4000f, 6f),
            )
        )
        // Geometric midpoint of 1000 Hz and 4000 Hz is 2000 Hz -> gain should be ~3.0 dB
        assertEquals(3.0f, mapped[6], 0.1f)
        // Beyond boundaries clamps safely
        assertEquals(0.0f, mapped[0], 0.01f)
        assertEquals(6.0f, mapped[9], 0.01f)
    }

    // --- 9. Error Handling & Encodings ---

    @Test
    fun errorHandlingRejectsInvalidInputsGracefully() {
        assertTrue(UniversalEqImporter.importText("", "empty.txt") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importText("{bad json", "broken.json") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importText("""{"foo":"bar"}""", "unknown.json") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importText("GraphicEQ: 999999 3.0; 250000 1.0", "range.txt") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importText("Frequency,Gain\n100,abc\n200,def", "bad_gain.csv") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importText("random prose without eq data", "notes.txt") is EqImportResult.Error)
        assertTrue(UniversalEqImporter.importBytes(ByteArray(0), "empty.bin") is EqImportResult.Error)
    }

    @Test
    fun decodingHandlesUtf8BomUtf16LeBomAndIsoFallback() {
        val payload = "GraphicEQ: 62.5 2.0; 1000 -1.0; 8000 3.0"
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + payload.toByteArray(Charsets.UTF_8)
        assertTrue(UniversalEqImporter.importBytes(utf8Bom, "bom8.txt") is EqImportResult.Success)

        val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + payload.toByteArray(Charsets.UTF_16LE)
        assertTrue(UniversalEqImporter.importBytes(utf16LeBom, "bom16.txt") is EqImportResult.Success)

        val isoText = "# Café EQ\n$payload"
        val isoBytes = isoText.toByteArray(Charsets.ISO_8859_1)
        val isoResult = UniversalEqImporter.importBytes(isoBytes, "latin.txt")
        assertTrue(isoResult is EqImportResult.Success)
    }

    // --- 10. Duplicate Preset Names & Room v4 Persistence ---

    @Test
    fun eqPresetRepositorySeedsPersistsAndManagesPresets() = runBlocking {
        repository.ensureBuiltInPresetsSeeded()
        val seeded = repository.allPresets.first()
        assertEquals(BuiltInEqPresets.all.size, seeded.size)

        // Built-in preset cannot be deleted or renamed
        val flatId = seeded.first().id
        repository.deletePreset(flatId)
        assertEquals(BuiltInEqPresets.all.size, repository.allPresets.first().size)

        // Save custom & duplicate name disambiguation
        val firstSave = repository.savePreset(
            EqPreset(
                id = "",
                name = "My Reference",
                category = EqPresetCategory.IMPORTED,
                mode = EqMode.PARAMETRIC,
                preampDb = -3.0f,
                parametricFilters = listOf(
                    ParametricFilter("p1", 120f, 3.5f, 0.71f, EqFilterType.LOW_SHELF, true),
                    ParametricFilter("p2", 3200f, -2.0f, 1.8f, EqFilterType.PEAKING, true),
                ),
                sourceFormat = EqSourceFormat.PEACE_APO,
                sourceApp = "Peace Equalizer",
            )
        )
        val secondSave = repository.savePreset(
            firstSave.copy(id = "", name = "My Reference")
        )
        assertEquals("My Reference", firstSave.name)
        assertEquals("My Reference (2)", secondSave.name)

        // Verify parametric filters persisted intact
        val loaded = repository.allPresets.first().find { it.id == firstSave.id }
        assertNotNull(loaded)
        assertEquals(EqMode.PARAMETRIC, loaded?.mode)
        assertEquals(2, loaded?.parametricFilters?.size)
        assertEquals("Peace Equalizer", loaded?.sourceApp)

        // Rename (conflicts with built-in "Late Night", so auto-disambiguates), duplicate, and delete
        val renamed = repository.renamePreset(secondSave.id, "Late Night")
        assertEquals("Late Night (2)", renamed)
        val copy = repository.duplicatePreset(firstSave)
        assertTrue(copy.name.startsWith("My Reference Copy"))
        repository.deletePreset(copy.id)
        repository.deletePreset(firstSave.id)
        repository.deletePreset(secondSave.id)
        assertEquals(BuiltInEqPresets.all.size, repository.allPresets.first().size)
    }

    @Test
    fun uniqueNameResolverDisambiguatesCaseInsensitively() {
        val existing = setOf("Harman", "harman (2)")
        assertEquals("Harman (3)", EqParsingUtils.resolveUniquePresetName("Harman", existing))
    }

    // --- 11. AzureusEqualizerProcessor Bypass & Active Filtering ---

    @OptIn(UnstableApi::class)
    @Test
    fun equalizerProcessorPassesThroughWhenDisabledAndProcessesWhenEnabled() {
        val processor = AzureusEqualizerProcessor()
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        val outFormat = processor.configure(format)
        assertEquals(format, outFormat)
        processor.flush()

        val inputSamples = ShortArray(256) { i ->
            (sin(2.0 * Math.PI * 1000.0 * (i / 2) / 48_000.0) * 12000.0).toInt().toShort()
        }
        val inputBytes = ByteBuffer.allocateDirect(inputSamples.size * 2).order(ByteOrder.nativeOrder())
        inputSamples.forEach { inputBytes.putShort(it) }
        inputBytes.flip()

        // Disabled -> exact bit-for-bit passthrough
        processor.updateState(EqualizerState(isEnabled = false, preampDb = -6f))
        processor.queueInput(inputBytes)
        val bypassOut = processor.output
        assertEquals(inputSamples.size * 2, bypassOut.remaining())
        for (i in inputSamples.indices) {
            assertEquals(inputSamples[i], bypassOut.short)
        }

        // Enabled Graphic EQ -> alters amplitude safely without overflow
        processor.flush()
        processor.updateState(
            EqualizerState(
                isEnabled = true,
                mode = EqMode.GRAPHIC,
                preampDb = -2f,
                graphicBands10 = listOf(4f, 3f, 1f, 0f, -1f, 3f, 2f, 1f, 0f, 0f),
            )
        )
        inputBytes.rewind()
        processor.queueInput(inputBytes)
        val activeOut = processor.output
        var differenceCount = 0
        for (i in inputSamples.indices) {
            val s = activeOut.short
            if (abs(s.toInt() - inputSamples[i].toInt()) > 5) differenceCount++
        }
        assertTrue("Active EQ should modify PCM samples", differenceCount > 100)

        // Enabled Parametric EQ -> processes cleanly
        processor.flush()
        processor.updateState(
            EqualizerState(
                isEnabled = true,
                mode = EqMode.PARAMETRIC,
                preampDb = -3f,
                parametricFilters = listOf(
                    ParametricFilter("f1", 1000f, 6f, 1.41f, EqFilterType.PEAKING, true),
                ),
            )
        )
        inputBytes.rewind()
        processor.queueInput(inputBytes)
        val paramOut = processor.output
        assertEquals(inputSamples.size * 2, paramOut.remaining())
    }
}
